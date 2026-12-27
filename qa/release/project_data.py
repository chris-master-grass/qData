"""Local project backup, rehearsal and upgrade. No production endpoints or credentials in arguments."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile
import time

from migrations import require, STEPS
from schema import ensure

MYSQL='docker-mysql-1'
MONGO='docker-mongodb-1'
DM='docker-dm8-demo-1'
ROOT=Path.home()/'.local/share/qdata/backups'
REPO=Path(__file__).resolve().parents[2]


def run(args,data=None,**kw):
    result=subprocess.run(args,input=data,capture_output=True,**kw)
    if result.returncode:
        # SQL and driver diagnostics may echo data and credentials.
        reason=re.search(rb'ERROR [0-9]+[^:]*',result.stderr)
        raise RuntimeError('Command failed: '+args[0]+' '+(reason.group().decode() if reason else str(result.returncode)))
    return result.stdout


def inside(cid,command,data=None):
    return run(['docker','exec','-i',cid,'sh','-ec',command],data)


def local():
    for cid in (MYSQL,MONGO,DM):
        d=json.loads(run(['docker','inspect',cid]))[0]
        root=d['Config']['Labels']['com.docker.compose.project.working_dir']
        require(d['State']['Running'] and Path(root).resolve()==REPO/'docker','Unexpected project container: '+cid)


def client(cid):
    def sql(statement):
        return inside(cid,'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot -N --default-character-set=utf8mb4 qdata',
                      statement.encode()).decode().strip()
    return sql


def counts(sql):
    tables=['mc_table','da_asset','da_asset_column','dg_desensitize_assetcolumn','ds_api',
            'dpp_quality_task','hydrology.hyd_station','hydrology.hyd_water_level']
    return {t:int(sql('SELECT COUNT(*) FROM '+t)) for t in tables}


def checksums(sql):
    tables=sql("""SELECT CONCAT(table_schema,'.',table_name) FROM information_schema.tables
        WHERE table_schema IN ('qdata','hydrology') AND table_type='BASE TABLE' ORDER BY 1""").splitlines()
    require(len(tables)>=190 and all(re.fullmatch(r'\w+\.\w+',t) for t in tables),'Unexpected project tables')
    result=dict(line.split('\t') for line in sql('CHECKSUM TABLE '+','.join(tables)+' EXTENDED').splitlines())
    require(len(result)==len(tables) and 'NULL' not in result.values(),'Missing table checksums')
    return result


def mongo_counts(cid):
    return json.loads(inside(cid,'''mongo --quiet -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" \
        --authenticationDatabase admin data --eval 'var result={};db.getCollectionNames().sort().forEach(function(n){
        result[n]=[db.getCollection(n).countDocuments({}),db.getCollection(n).getIndexes().length]});print(JSON.stringify(result))' '''))


def dm_command(mode,folder,env=None):
    options=dict(os.environ) if env is None else env.copy()
    if mode!='restore':
        options['WATER_PASSWORD']=inside(DM,'printf %s "$QDATA_PWD"').decode()
    return run(['java','-cp',options['QA_MAIN_CP'],'qa/release/ProjectWater.java',mode,str(folder)],
               env=options).decode().strip()


FILES=['project.sql','data.archive','water.bin','state.json']


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def backup(folder):
    local()
    os.umask(0o077)
    folder.mkdir(mode=0o700,parents=True,exist_ok=False)
    sql=client(MYSQL)
    before=checksums(sql)
    mongo=mongo_counts(MONGO)
    require(bool(mongo),'No quality collections')
    (folder/'project.sql').write_bytes(inside(MYSQL,'''MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction
      --quick --hex-blob --no-tablespaces --set-gtid-purged=OFF --order-by-primary --routines --triggers --events
      --default-character-set=utf8mb4 --databases qdata hydrology'''.replace('\n',' ')))
    (folder/'data.archive').write_bytes(inside(MONGO,'''mongodump --quiet --archive --gzip --db data --authenticationDatabase admin \
        -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD"'''))
    print(dm_command('backup',folder))
    require(before==checksums(sql) and mongo==mongo_counts(MONGO),'Backup window changed')
    state=dict(mysql=before,mongo=mongo,counts=counts(sql))
    (folder/'state.json').write_text(json.dumps(state,sort_keys=True))
    for name in FILES: (folder/name).chmod(0o600)
    (folder/'manifest.json').write_text(json.dumps({name:sha(folder/name) for name in FILES},indent=2))
    print('Backup sealed',len(before),'MySQL tables,',len(mongo),'Mongo collections',folder)


def check(folder):
    require(folder.is_dir() and folder.stat().st_uid==os.getuid() and not folder.stat().st_mode & 0o077,
            'Expected private backup folder')
    for name in FILES+['manifest.json']:
        path=folder/name
        require(path.is_file() and not path.is_symlink() and path.stat().st_uid==os.getuid()
                and not path.stat().st_mode & 0o077,'Unsafe backup file: '+name)
    manifest=json.loads((folder/'manifest.json').read_text())
    require(all((folder/n).stat().st_size and sha(folder/n)==manifest[n] for n in FILES),'Backup integrity')
    return json.loads((folder/'state.json').read_text())


def restore_mysql(cid,folder):
    require(re.fullmatch('[0-9a-f]{64}',cid) and
            client(cid)("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema IN ('qdata','hydrology')")=='0',
            'Only an empty rehearsal server can be restored')
    state=check(folder)
    inside(cid,'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot --default-character-set=utf8mb4',
           (folder/'project.sql').read_bytes())
    sql=client(cid)
    actual=checksums(sql)
    different=[t for t,v in state['mysql'].items() if actual.get(t)!=v]
    require(actual==state['mysql'],'Restore failed on '+str(different[:12]))
    print('FIX-38 MySQL restored and checked',len(actual),'tables')


def restore_mongo(cid,folder):
    require(re.fullmatch('[0-9a-f]{64}',cid) and not mongo_counts(cid),'Expected empty rehearsal Mongo')
    state=check(folder)
    inside(cid,'''mongorestore --quiet --stopOnError --archive --gzip --nsInclude='data.*' --authenticationDatabase admin \
        -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD"''',(folder/'data.archive').read_bytes())
    require(state['mongo']==mongo_counts(cid),'Mongo counts or indexes differ')
    print('FIX-38 MongoDB restored and checked',len(state['mongo']),'collections')


def mongo_digest(cid):
    # Stable order even when mongorestore inserts batches in parallel. No documents leave Docker.
    result=run(['docker','exec',cid,'bash','-euo','pipefail','-c','''mongo --quiet \
        -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin data \
        --eval 'db.getCollectionNames().sort().forEach(function(n){
            print(n);db.getCollection(n).find().sort({_id:1}).forEach(function(doc){print(tojsononeline(doc))})
        })' | sha256sum'''])
    require(re.fullmatch(rb'[a-f0-9]{64}  -\n',result),'Missing Mongo digest')
    return result


def verify_mongo(folder):
    local()
    image=json.loads(run(['docker','inspect',MONGO]))[0]['Image']
    env=dict(os.environ,MONGO_INITDB_ROOT_USERNAME='check',MONGO_INITDB_ROOT_PASSWORD=secrets.token_hex(24))
    cid=run(['docker','run','-d','--rm','--network=none','--tmpfs','/data/db',
             '-e','MONGO_INITDB_ROOT_USERNAME','-e','MONGO_INITDB_ROOT_PASSWORD',image],env=env).decode().strip()
    try:
        for _ in range(90):
            logs=run(['docker','logs',cid])
            if b'MongoDB init process complete' in logs:
                try:
                    mongo_counts(cid)
                    break
                except RuntimeError:
                    pass
            time.sleep(1)
        else: raise TimeoutError('Mongo startup')
        restore_mongo(cid,folder)
        require(mongo_digest(cid)==mongo_digest(MONGO),'Mongo document mismatch')
        print('FIX-38 MongoDB sorted document digests match')
    finally:
        run(['docker','stop',cid])


def migrate(sql,folder):
    state=check(folder)
    require(counts(sql)==state['counts'],'Unexpected source counts')
    require(ensure(sql,True) and ensure(sql,True),'Migration replay')
    require(sql("SELECT COUNT(*) FROM qa_release_ledger WHERE state='applied'")==str(len(STEPS)),'Ledger mismatch')
    result=checksums(sql)
    changed=sorted(t for t,v in state['mysql'].items() if result.get(t)!=v)
    allowed={'att_audit_rule','mc_table','mc_table_log','mc_task_instance','system_dict_data','system_menu'}
    require(set(changed)<={'qdata.'+t for t in allowed},'Unexpected data changes')
    require(counts(sql)==state['counts'],'Business totals changed')
    print('FIX-38 upgrade and replay',len(STEPS),'steps, eight totals unchanged; changed tables',changed)
    return changed


def references(sql,install=True):
    """Install the two quality views in the business database without replacing existing objects."""
    root=Path('sql/changes/data-quality/reference')
    present=sql("""SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='hydrology'
        AND table_name IN ('dq_station_registry','dq_water_daily')""")
    if install and present=='0':
        sql('USE hydrology;\n'+(root/'hydrology-mysql.sql').read_text())
    require(sql("""SELECT COUNT(*) FROM information_schema.views WHERE table_schema='hydrology'
        AND table_name IN ('dq_station_registry','dq_water_daily') AND security_type='INVOKER'""")=='2',
        'Missing or incompatible MySQL quality views')
    require(sql('USE hydrology;\n'+(root/'check.sql').read_text()).split()==['0']*4,'Quality reference integrity')
    require(sql("""SELECT (SELECT COUNT(*) FROM hydrology.dq_station_registry),
        (SELECT COUNT(*) FROM hydrology.dq_water_daily),
        (SELECT COUNT(*) FROM hydrology.hyd_water_level w
          JOIN hydrology.dq_station_registry s USING(station_code)
          JOIN hydrology.dq_water_daily d ON d.station_code=w.station_code AND d.stat_date=w.obs_date
          WHERE d.avg_level=w.water_level_m)""").split()==['999']*3,'Missing station or daily match')
    print('FIX-39 MySQL validated station and daily reference views, 999 matches')


def catalog(sql,password,host='%',install=True):
    """Install one project-scoped catalog entry and a dedicated role with no user grants."""
    require(re.fullmatch('[a-zA-Z0-9]{32,64}',password),'Use a generated password')
    require(sql("""SELECT COUNT(*) FROM da_datasource_project_rel r JOIN att_project p
        ON p.id=r.project_id AND p.code=r.project_code JOIN da_datasource d ON d.id=r.datasource_id
        WHERE p.id=1 AND d.id=7 AND p.del_flag=0 AND p.valid_flag=1 AND r.valid_flag=1
        AND d.del_flag=0 AND d.valid_flag=1 AND d.datasource_config->>'$.dbname'='hydrology'""")=='1',
        'Project source mismatch')
    name='水文测站与水位观测'
    definition=json.loads(Path('qa/release/hydrology.json').read_text())
    data=json.dumps(definition,ensure_ascii=False)
    require(host=='%' or re.fullmatch(r'[0-9.]+',host),'Unexpected reader host')
    user=f"'qdata_hydro_read'@'{host}'"
    present=sql("SELECT COUNT(*) FROM mysql.user WHERE user='qdata_hydro_read'")
    if install and present=='0':
        sql(f"""CREATE USER {user} IDENTIFIED BY '{password}';
            GRANT SELECT(station_code,obs_date,water_level_m) ON hydrology.hyd_water_level TO {user};
            GRANT SELECT(station_code,station_name,basin_code,river_name) ON hydrology.hyd_station TO {user}""")
    require(sql("SELECT COUNT(*) FROM mysql.user WHERE user='qdata_hydro_read'")=='1','Unexpected reader hosts')
    grantee=f"CONCAT(QUOTE('qdata_hydro_read'),'@',QUOTE('{host}'))"
    require(sql(f"SELECT COUNT(*) FROM information_schema.column_privileges WHERE grantee={grantee}")=='7' and
            len(sql('SHOW GRANTS FOR '+user).splitlines())==3 and
            sql(f"""SELECT COUNT(*) FROM information_schema.column_privileges WHERE table_schema='hydrology'
                   AND grantee=CONCAT(QUOTE('qdata_hydro_read'),'@',QUOTE('{host}')) AND privilege_type='SELECT'
                   AND ((table_name='hyd_water_level' AND column_name IN ('station_code','obs_date','water_level_m'))
                   OR (table_name='hyd_station' AND column_name IN ('station_code','station_name','basin_code','river_name')))""")=='7',
            'Review existing reader grants')
    exists=sql("SELECT COUNT(*) FROM ai_analysis_dataset WHERE id=3901")
    if install and exists=='0':
        require(sql("SELECT COUNT(*) FROM system_role WHERE role_id=3901 OR role_key='hydrology_analysis'")=='0'
                and sql("SELECT COUNT(*) FROM system_user_role WHERE role_id=3901")=='0','Role already assigned')
        sql(f"""START TRANSACTION;
            INSERT INTO system_role(role_id,role_name,role_key,role_sort,status,project_id)
              VALUES(3901,'水文观测分析员','hydrology_analysis',39,'0',1);
            INSERT INTO ai_analysis_dataset(id,project_id,datasource_id,name,definition,valid_flag)
              VALUES(3901,1,7,'{name}',CONVERT(0x{data.encode().hex()} USING utf8mb4),1);
            INSERT INTO ai_analysis_role VALUES(3901,3901);
            COMMIT""")
    saved=sql("""SELECT a.definition FROM ai_analysis_dataset a JOIN ai_analysis_role g ON g.dataset_id=a.id
        JOIN system_role r ON r.role_id=g.role_id AND r.role_key='hydrology_analysis' AND r.project_id=1
        WHERE a.id=3901 AND a.project_id=1 AND a.datasource_id=7 AND a.valid_flag=1 AND g.role_id=3901""")
    require(saved and json.loads(saved)==definition and
            sql("SELECT COUNT(*) FROM ai_analysis_role WHERE dataset_id=3901")=='1','Catalog drift')
    print('FIX-39 project 1, source 7, dataset 3901 and seven read-only fields verified')


def ai_env(port,password):
    return dict(QDATA_AI_CATALOG_ENABLED='true',QDATA_AI_SOURCE_7_USER='qdata_hydro_read',
                QDATA_AI_SOURCE_7_PASSWORD=password,
                QDATA_AI_SOURCE_7_URL=f'jdbc:mysql://127.0.0.1:{port}/hydrology?useSSL=false&allowPublicKeyRetrieval=true')


def connections(sql):
    rows=sql("""SELECT id,datasource_config FROM da_datasource WHERE id IN (1,2,3,4,7,8)
        AND valid_flag='1' AND del_flag='0' AND ip='127.0.0.1' AND port=IF(id=7,3306,15236) ORDER BY id""")
    report=run(['java','-cp',os.environ['QA_MAIN_CP'],'qa/release/ProjectConnections.java'],(rows+'\n').encode())
    for line in report.decode().splitlines():
        if line.startswith('Source '): print(line)


def stopped():
    for proc in Path('/proc').glob('[0-9]*/cmdline'):
        try:
            if (proc.parent/'cwd').resolve()!=REPO: continue
            args=proc.read_bytes().split(b'\0')
        except (OSError,PermissionError): continue
        require(not any(x.endswith((b'.QDataApplication',b'.QDataAiApplication',b'.QualityApplication'))
                        for x in args),'Stop the three local writers first')
    require(client(MYSQL)("SELECT COUNT(*) FROM information_schema.processlist WHERE id<>CONNECTION_ID() AND command<>'Daemon'")=='0',
            'Other MySQL sessions are active')


def apply_local(folder):
    local()
    stopped()
    state=check(folder)
    sql=client(MYSQL)
    require(sql("SELECT @@lower_case_table_names")=='1','Unexpected server')
    require(state['mysql']==checksums(sql) and state['mongo']==mongo_counts(MONGO),'Source changed since backup')
    with tempfile.TemporaryDirectory() as temp:
        print(dm_command('backup',Path(temp)))
        require(sha(Path(temp)/'water.bin')==sha(folder/'water.bin'),'DM8 changed since backup')
    connections(sql)
    stopped()
    migrate(sql,folder)
    references(sql)
    print(dm_command('apply',folder))
    initialize_reader(folder)


def initialize_reader(folder,install=True):
    # Keep the local reader secret outside git, usable by the AI process after restart.
    local()
    gateway=run(['docker','inspect',MYSQL,'--format','{{range .NetworkSettings.Networks}}{{.Gateway}}{{end}}']).decode().strip()
    require(re.fullmatch(r'[0-9.]+',gateway),'Expected one local gateway')
    settings=ROOT.parent/'hydrology.env'
    if install and not settings.exists():
        import shlex
        config=ai_env(3306,secrets.token_hex(24))
        with settings.open('x') as output:
            settings.chmod(0o600)
            for k,v in config.items(): output.write('export '+k+'='+shlex.quote(v)+'\n')
    require(not settings.is_symlink() and settings.stat().st_uid==os.getuid()
            and not settings.stat().st_mode & 0o077,'Reader file permissions')
    password=re.search(r'^export QDATA_AI_SOURCE_7_PASSWORD=([0-9a-f]{48})$',settings.read_text(),re.M).group(1)
    sql=client(MYSQL)
    if install: catalog(sql,password,gateway)
    catalog(sql,password,gateway,install=False)
    output=run(['java','-cp',os.environ['QA_MAIN_CP'],'qa/release/ProjectConnections.java','reader'],
               env=dict(os.environ,**ai_env(3306,password)))
    require(b'restricted column denied' in output,'Reader test missing')
    print('FIX-39 reader join matched and restricted column denied')
    require(counts(sql)==check(folder)['counts'] and mongo_counts(MONGO)==check(folder)['mongo'],'Final totals')
    print(dm_command('check',folder))
    print('FIX-38/39 local database ready, read-only profile',settings)


def verify_local(folder):
    local()
    check(folder)
    sql=client(MYSQL)
    require(ensure(sql) and sql("SELECT COUNT(*) FROM qa_release_ledger WHERE state='applied'")==str(len(STEPS)),
            'Incomplete migration')
    connections(sql)
    references(sql,install=False)
    initialize_reader(folder,install=False)
    verify_mongo(folder)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('operation',choices=['backup','verify','apply'])
    parser.add_argument('folder',type=Path)
    args=parser.parse_args()
    from build import compile_apps
    compile_apps()
    if args.operation=='backup':
        stopped()
        backup(args.folder)
    elif args.operation=='verify':
        verify_local(args.folder)
    else:
        local()
        stopped()
        check(args.folder)
        # Never upgrade a live schema unless this exact pre-upgrade snapshot passes independently.
        subprocess.run([sys.executable,'-Bu','qa/release/live.py','--browser',
                        '--project-backup',str(args.folder.resolve())],check=True)
        apply_local(args.folder)
        verify_local(args.folder)
