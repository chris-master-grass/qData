"""Ephemeral stack. No shared configuration, accounts, ports or external database targets."""
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time
from contextlib import ExitStack
from http.server import HTTPServer
import final_checks
import fixtures
import integration
import quality
from migrations import BASELINE, ROOT, preflight, require, upgrade
from smoke import Stack
sys.path.insert(0,str(Path('qa/p2').resolve()))
from acceptance import Endpoint

APPS={
    'main':('QA_MAIN_CP','tech.qiantong.qdata.server.QDataApplication',8080),
    'quality':('QA_QUALITY_CP','tech.qiantong.qdata.quality.QualityApplication',8083),
    'ai':('QA_AI_CP','tech.qiantong.qdata.ai.server.QDataAiApplication',8087)
}

def restore(cid,sql):
    """Only the throwaway MySQL container created by this run. No persistent backup."""
    import schema
    def fingerprint():
        return sql("""SELECT (SELECT COUNT(*) FROM mc_task_instance),
            (SELECT COUNT(*) FROM da_asset),(SELECT COUNT(*) FROM ds_api),
            (SELECT COUNT(*) FROM dpp_quality_task),(SELECT COUNT(*) FROM att_audit_rule),
            (SELECT COUNT(*) FROM qa_release_ledger)""")
    before=fingerprint()
    command=['docker','exec','-i',cid,'sh','-ec']
    backup=subprocess.check_output(command+[
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --hex-blob '
        '--set-gtid-purged=OFF --no-tablespaces --add-drop-database --databases qdata'])
    subprocess.run(command+['MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --binary-mode --default-character-set=utf8mb4'],
                   input=backup,check=True,stdout=subprocess.DEVNULL)
    require(before==fingerprint() and schema.inspect(sql),'Restore or migration check failed')
    print('FIX-23 qdata restored before restart, counts and migrations verified')


def run(work,cleanup,approved=None,browser=False,project=None,delivered=False):
    if project:
        import project_data, project_checks
        require(not approved and browser and (delivered or os.environ.get('QDATA_DM_IMAGE')),'Project copy requires local DM8 and browser')
        project_data.check(project)
    for key,_,_ in APPS.values():
        require(os.environ.get(key) and all(Path(p).is_absolute() for p in os.environ[key].split(os.pathsep)),
                'Provide absolute classpath '+key)
    for _ in range(30):
        # Keep service ports below Linux's ephemeral client range throughout startup.
        offset=10000+secrets.randbelow(13000)
        try:
            for base in (8080,8083,8087,13306,16379,15673,17687,27018):
                with socket.socket() as probe: probe.bind(('127.0.0.1',base+offset))
            break
        except OSError:
            continue
    else:
        raise RuntimeError('No available test ports')
    dev=work/'dev'
    dev.mkdir()
    for name in ['compose.yaml','init.mjs','java.args','package.json','package-lock.json']:
        shutil.copyfile(Path('dev',name),dev/name)
    subprocess.run(['npm','ci','--ignore-scripts','--prefer-offline','--no-audit','--no-fund'],cwd=dev,check=True)
    subprocess.run(['node','init.mjs',str(offset)],cwd=dev,env=dict(os.environ,QDATA_DEV_QUARTZ='0' if project else '1'),check=True,stdout=subprocess.DEVNULL)
    local=dev/'.local'
    identity=json.loads((local/'identity.json').read_text())
    compose=['docker','compose','-p','qdata-dev-'+identity['instance'],'--env-file','dev/.local/compose.env',
             '-f','dev/compose.yaml','--profile','quality']
    env={k:v for k,v in os.environ.items() if not k.startswith(('QD_','COMPOSE_'))}
    cleanup.callback(subprocess.run,compose+['down','-v'],cwd=work,env=env,check=True)
    services=['--no-deps','redis','rabbit','graph','mongo']
    subprocess.run(compose+['up','-d',*services],cwd=work,env=env,check=True)
    dm=None
    if browser and not delivered and os.environ.get('QDATA_DM_IMAGE'):
        import reference_live
        dm_env=dict(env,SYSDBA_PWD='Qd7'+secrets.token_hex(12),SYSAUDITOR_PWD='Qt9'+secrets.token_hex(12),
                    REPORT_PASSWORD='Qx8'+secrets.token_hex(12))
        dm,dm_env['PEER_DM_PORT']=reference_live.start(cleanup,dm_env,env['QDATA_DM_IMAGE'],5236,
            ['--shm-size=512m','-e','SYSDBA_PWD','-e','SYSAUDITOR_PWD','-e','BUFFER=128',
             '-e','CHARSET=1','-e','CASE_SENSITIVE=1'])
    port=13306+offset
    cid=subprocess.check_output(['docker','run','-d','--rm','--tmpfs','/var/lib/mysql',
        '-e','MYSQL_ROOT_PASSWORD','-e','MYSQL_PASSWORD','-e','MYSQL_USER=qdev','-e','MYSQL_DATABASE=qdata',
        '-e','TZ=Asia/Shanghai','-p',f'127.0.0.1:{port}:3306','mysql:8.0','--skip-log-bin',
        '--event-scheduler=OFF','--lower-case-table-names=1','--character-set-server=utf8mb4',
        '--collation-server=utf8mb4_general_ci'],text=True,
        env=dict(env,MYSQL_ROOT_PASSWORD=secrets.token_hex(20),MYSQL_PASSWORD=identity['db'])).strip()
    cleanup.callback(subprocess.run,['docker','stop',cid],check=True,stdout=subprocess.DEVNULL)

    def sql(statement):
        result=subprocess.run(['docker','exec','-i',cid,'sh','-ec',
            'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot --default-character-set=utf8mb4 -N qdata'],
            text=True,input=statement,capture_output=True,check=True)
        return result.stdout.strip()

    for _ in range(90):
        try:
            if sql('SELECT 1')=='1': break
        except subprocess.CalledProcessError: pass
        time.sleep(1)
    else: raise TimeoutError('MySQL unavailable')
    if project:
        project_data.restore_mysql(cid,project)
        if delivered:
            import handover
            handover.verify(sql)
            before=project_data.checksums(sql)
            sql(Path('qa/release/handover.sql').read_text())
            require(before==project_data.checksums(sql),'Handover replay changed data')
        else:
            project_data.migrate(sql,project)
        sql((local/'02-local.sql').read_text())
    else:
        sql(Path('sql/mysql/initialization/latest初始化.sql').read_text())
        sql((local/'02-local.sql').read_text())
        for path in BASELINE: sql((ROOT/path).read_text())
        preflight(sql)
        upgrade(sql)
    sql("""UPDATE system_config SET config_value='false' WHERE config_key='sys.account.captchaEnabled';
        UPDATE quartz_job SET status='1';
        UPDATE da_datasource SET ip='127.0.0.1',port=1,datasource_config='{}';
        UPDATE system_user u JOIN system_user a ON a.user_id=1 SET u.password=a.password,u.status='0' WHERE u.user_id=2;
        DELETE FROM system_user_role WHERE user_id=2;
        INSERT INTO system_user_role(user_id,role_id) VALUES(2,7)""")
    def encrypt(value):
        return subprocess.check_output(['java','-cp',env['QA_MAIN_CP'],'qa/release/ReaderConfig.java'],
            text=True,env=dict(env,QA_READER_PASSWORD=value)).strip().splitlines()[-1]

    reader=secrets.token_hex(20)
    os.environ.update(QA_LOGIN=identity['login'],QA_CLIENT_SECRET=secrets.token_hex(20))
    if not project:
        fixtures.seed(sql,port,reader,encrypt(reader),os.environ['QA_CLIENT_SECRET'])
        fixtures.legacy(sql)
    props=local/'application.properties'
    with props.open('a') as f:
        for key in ('spring.redis.host','spring.data.redis.host','spring.rabbitmq.host','ds.redis.host'):
            print(key+'=127.0.0.1',file=f)
        print('qdata.profile='+str(work/'files'),file=f)
        print('logging.file.path='+str(work/'logs'),file=f)
    def stop(proc):
        if proc.poll() is None:
            proc.terminate()
            try: proc.wait(timeout=25)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()

    def start(name,**config):
        key,app,base=APPS[name]
        path=work/(name+'-'+secrets.token_hex(4)+'.log')
        log=cleanup.enter_context(path.open('xb'))
        proc=subprocess.Popen(['java','-Xmx1024m','-XX:ActiveProcessorCount=4','@dev/.local/'+name+'.args',
            '-Djava.io.tmpdir='+str(work),'-Duser.home='+str(work),'-cp',env[key],app],
            cwd=work,env=dict(env,**config),stdout=log,stderr=subprocess.STDOUT)
        cleanup.callback(stop,proc)
        for _ in range(120):
            require(proc.poll() is None,name+' exited during startup')
            if ('Started '+app.split('.')[-1]+' in ').encode() in path.read_bytes(): return proc
            time.sleep(1)
        raise TimeoutError(name+' did not start')

    stack=Stack(8080+offset,8087+offset)
    subprocess.run(compose+['up','-d','--wait',*services],cwd=work,env=env,check=True)
    if project:
        mongo=subprocess.check_output(compose+['ps','-q','mongo'],cwd=work,env=env,text=True).strip()
        project_data.restore_mongo(mongo,project)
        if delivered:
            sql('DELETE FROM system_role_menu WHERE role_id=7; DELETE FROM att_project_user_rel WHERE user_id=2;')
            start('main')
            handover.check_copy(stack)
            return
        for _ in range(120):
            if b'SYSTEM IS READY' in subprocess.check_output(['docker','logs',dm],stderr=subprocess.STDOUT): break
            time.sleep(2)
        else: raise TimeoutError('DM8 did not start')
        print(project_data.dm_command('restore',project,dm_env))
        project_checks.accept(sql,stack,start,encrypt,port,dm_env,reader,project)
        return
    main=start('main')
    admin,guest=stack.roles()
    # Execute both login suites before adding the extra scenario-specific asset.
    subprocess.run(['node','--test','qa/asset-security/phase1.test.mjs','qa/asset-security/phase2.test.mjs'],
                   env=dict(env,QDATA_TOKEN=admin,QDATA_URL=f'http://127.0.0.1:{stack.main}'),check=True)
    integration.calls(sql,stack,admin)
    quota_reset=time.monotonic()+61
    table,first,second=integration.collect(sql,stack,admin)
    import workflow
    schedule=workflow.prepare_schedules(sql,stack,admin)
    stop(main)
    fixtures.contact(sql,table)
    if browser: restore(cid,sql)
    start('main')
    start('quality')
    admin,guest=stack.roles()
    if browser: stack.metadata(admin,table,first,second)
    replay=stack.request('/mc/taskExecutor/runExecuteTask/75?instanceId=881',admin,method='PUT')
    require(replay['code']==200 and sql("SELECT COUNT(*) FROM mc_task_instance WHERE task_id=75")=='2',
            'Restart lost callback identity')
    print('P1-FIX-28 OK replay after main service restart')
    quality.check(sql,stack.request,admin,8083+offset)
    stack.quality(admin)
    client=stack.client()
    time.sleep(max(0,quota_reset-time.monotonic()))
    stack.legacy(client)
    stack.contact(admin,client)
    workflow.reviews(sql,stack,admin,guest)
    workflow.classification(stack,admin)
    workflow.schedules(sql,stack,admin,*schedule)
    final_checks.check_grades(stack,sql,admin,guest,client)
    if approved:
        url,model_name,key=approved
    else:
        model_name,key='basin-analytics',secrets.token_hex(20)
        server=cleanup.enter_context(HTTPServer(('127.0.0.1',0),Endpoint))
        threading.Thread(target=server.serve_forever,daemon=True).start()
        cleanup.callback(server.shutdown)
        url=f'http://127.0.0.1:{server.server_port}'
    password=secrets.token_hex(20)
    sql(f"""INSERT INTO att_project_user_rel(project_id,user_id,valid_flag,del_flag) VALUES (1,1,1,0);
        CREATE USER 'basin_scope'@'%' IDENTIFIED BY '{password}';
        GRANT SELECT(station_code,obs_date,water_level_m) ON basin.water_observation TO 'basin_scope'@'%';
        GRANT SELECT(station_code,district,active_flag) ON basin.station_registry TO 'basin_scope'@'%';
        INSERT INTO ai_model(id,name,platform,api_url,api_key,sort_order,valid_flag,del_flag)
        VALUES (76,'{model_name}','OpenAI','{url}','{encrypt(key)}',1,1,0);
        INSERT INTO ai_chat_conversation(id,user_id,title,datasource_id,fact_table_name,dimension_table,datasource_type)
        VALUES (76,1,'青溪断面水位查询',7,'water_observation','[{{"tableName":"station_registry"}}]','MySql')""")
    ai=start('ai',QDATA_AI_APPROVED_URL=url,QDATA_AI_MODEL_ID='76',QDATA_AI_USERS='1',
          QDATA_AI_DISTRICT_USERS='1',QDATA_AI_PROJECT_ID='1',QDATA_AI_SOURCE_ID='7',
          QDATA_AI_READER='basin_scope',QDATA_AI_READ_PASSWORD=password,
          QDATA_AI_READ_URL=f'jdbc:mysql://127.0.0.1:{port}/basin?useSSL=false&allowPublicKeyRetrieval=true')
    final_checks.check_model(stack,sql,admin,guest,url)
    if not approved:
        import analysis_checks
        stop(ai)
        analysis_checks.run(sql,stack,admin,guest,server,start,port,password,url)
    import policy_checks
    policy_checks.run(sql,stack,admin,guest)
    if browser:
        import operations
        operations.graph(compose,work,env,port,stack,admin,guest,table,sql)
        operations.publication_permissions(stack,guest)
        batch=operations.batch(sql,stack,admin,8083+offset)
        if dm: operations.dm_seed(sql,dm_env,encrypt)
        else: print('P1-FIX-44 DM8 browser checks skipped (QDATA_DM_IMAGE unset)')
        subprocess.run(['node','qa/release/browser/run.mjs'],check=True,text=True,
            input=json.dumps(dict(main=stack.main,ai=stack.ai,admin=admin,cid=cid,dm=bool(dm),table=table,batch=batch)))
    for path in work.glob('*.log'):
        require(b'55580126' not in path.read_bytes() and key.encode() not in path.read_bytes(),'Restricted data in '+path.name)
    print('Model route:', 'external HTTPS' if approved else 'local SSE')
    print('All six service checks passed')

if __name__=='__main__':
    import argparse
    parser=argparse.ArgumentParser()
    parser.add_argument('--approved-model',action='store_true',help='Send a fixed water-level question to the approved HTTPS model')
    parser.add_argument('--browser',action='store_true',help='Restore and exercise the production UI on this same stack')
    backups=parser.add_mutually_exclusive_group()
    backups.add_argument('--handover-backup',type=Path,help='Verify the sealed post-handover copy and UI')
    backups.add_argument('--project-backup',type=Path,help='Verify a sealed project backup on disposable databases only')
    args=parser.parse_args()
    approved=final_checks.approved_model() if args.approved_model else None
    from build import compile_apps
    compile_apps()
    with tempfile.TemporaryDirectory(prefix='qdata-rc-') as work, ExitStack() as cleanup:
        run(Path(work),cleanup,approved,args.browser,args.project_backup or args.handover_backup,bool(args.handover_backup))
