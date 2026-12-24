"""Run from qData. Creates only disposable, network-disabled Docker containers."""
import json
import os
import secrets
import subprocess
from contextlib import ExitStack
from pathlib import Path
from time import sleep
from xml.etree import ElementTree

sample = json.loads(Path(__file__).with_name('simulation.json').read_text())
actors = {role[key] for role in sample['roles'] for key in ('owner','backup','accept')}
assert len(actors) == 21 and sample['reviewer'] in actors
assert sample['simulationOnly'] and not sample['whitelist'] and sample['officialApproval'] is None
assert len(sample['categories']) == 12 and len(sample['originalLevels']) == 5
assert [b['id'] for b in sample['bindings'] if b['category']==16] == [2,3,4,5,7,8,11]
assert len(sample['bindings']) == 13 and all(b['decision']=='受限待复核' and
    b['proposal'] in sample['levels'] for b in sample['bindings'])

assert actors < set(sample['displayNames']) and sample['previewUser'] not in actors
for binding in sample['bindings']:
    review = binding['simulationReview']
    assert review['reviewer'] == sample['reviewer']
    assert review['outcome'] == ('模拟接受提案' if binding['category']==16 else '模拟退回重分类')

def docker(*args, sql=None):
    return subprocess.run(['docker', *args], check=True, text=True, input=sql,
                          capture_output=True, timeout=60, env=env).stdout.strip()

def start(*args):
    cid = docker('run','--rm','-d','--network','none',*args)
    cleanup.callback(docker,'stop','-t','3',cid)
    return cid

def sql(db, statement):
    return docker('exec','-i',db,'sh','-c',
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N --default-character-set=utf8mb4 p1',
        sql=statement)

def cache(redis,*args):
    return docker('exec',redis,'redis-cli','--raw',*args)

def dashboard(db, project, code):
    # Execute the actual total fragments, then compare with independently selected list IDs.
    xml = next(Path('qdata-module-system').glob('*/src/main/resources/**/DashboardMapper.xml'))
    query = ElementTree.parse(xml).find("./select[@id='total']")
    totals = []
    for kind in ['1','3','4','asset','api']:
        branch = next((b for b in query.find('choose') if '"'+kind+'"' in b.get('test','')),query.find('choose/otherwise'))
        statement = query.text + branch.text
        for k,v in dict(kind=kind,projectId=project,projectCode=code,previous='2026-12-10',recent='2026-12-17',until='2026-12-25').items():
            statement = statement.replace('#{'+k+'}',"'"+str(v)+"'")
        count = int(sql(db,statement).split()[0])
        listing = {'api':'DS_API','asset':'DA_ASSET'}.get(kind,
            f"DPP_ETL_TASK WHERE PROJECT_CODE='{code}' AND PROJECT_ID={project} AND TYPE={kind} AND STATUS <> -2 AND STATUS <> -3")
        ids = sql(db, 'SELECT ID FROM '+listing+(' AND ' if 'WHERE' in listing else ' WHERE ')+'DEL_FLAG=0')
        assert count == len(ids.splitlines())
        totals.append(count)
    print('Dashboard/list', project, totals)
    return totals

with ExitStack() as cleanup:
    env = dict(os.environ, MYSQL_ROOT_PASSWORD=secrets.token_hex(24))
    pairs = []
    for tag in ('SIM-A','SIM-B'):
        db = start('--tmpfs','/var/lib/mysql','-e','MYSQL_ROOT_PASSWORD','-e','MYSQL_DATABASE=p1',
                   'mysql:8.0','--skip-log-bin','--innodb-buffer-pool-size=64M')
        redis = start('redis:7.4.8','--save','','--appendonly','no')
        pairs.append((tag,db,redis))
    for tag,db,redis in pairs:
        for attempt in range(90):
            try:
                docker('exec',db,'sh','-c','MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot p1 -e "SELECT 1"')
                break
            except subprocess.CalledProcessError:
                sleep(1)
        sql(db,f"CREATE TABLE marker(tag varchar(20));INSERT INTO marker VALUES ('{tag}');")
        cache(redis,'SET','marker',tag)
        cache(redis,'LPUSH','tasks',tag)
    for tag,db,redis in pairs:
        job = cache(redis,'RPOP','tasks')
        assert job == tag == cache(redis,'GET','marker') == sql(db,'SELECT tag FROM marker')
        cache(redis,'LPUSH','callbacks',job)
    for tag,db,redis in pairs:
        assert cache(redis,'RPOP','callbacks') == tag and not cache(redis,'RPOP','callbacks')
    print('Isolated DB/cache and simulated job/callback queues OK')
    db = pairs[0][1]
    sql(db,"""CREATE TABLE att_audit_rule(code VARCHAR(20), name VARCHAR(60), valid_flag CHAR(1),
      del_flag CHAR(1),strategy_key VARCHAR(80));
      INSERT INTO att_audit_rule VALUES ('109','日期时间格式校验',0,0,NULL),('203','必填字段非空校验',0,0,NULL),
      ('204','非法占位值识别',0,0,NULL),('310','单字段唯一性校验',0,0,NULL),('107','原策略',1,0,'CHARACTER_VALIDATION');""")
    migration = Path('sql/changes/data-quality/mysql/20261224_P1_D3_01.sql')
    rollback = migration.parent/'rollback'/migration.name
    before = sql(db,'SELECT * FROM att_audit_rule ORDER BY code')
    for path, expected in [(migration,4),(migration,0),(rollback,4),(rollback,0)]:
        assert int(sql(db,path.read_text()).split()[0])==expected
    assert sql(db,'SELECT * FROM att_audit_rule ORDER BY code') == before
    sql(db,"UPDATE att_audit_rule SET name='不匹配' WHERE code='109'")
    assert sql(db,migration.read_text()).split()[0]=='0'
    print('Migration and rollback OK')
    sql(db,"""CREATE TABLE DA_ASSET(ID INT,CREATE_TIME DATETIME DEFAULT NOW(),DEL_FLAG CHAR(1) DEFAULT '0');
      CREATE TABLE DS_API LIKE DA_ASSET;
      CREATE TABLE DPP_ETL_TASK LIKE DA_ASSET;
      ALTER TABLE DPP_ETL_TASK ADD TYPE INT, ADD STATUS INT DEFAULT 1, ADD PROJECT_ID INT DEFAULT 1,
        ADD PROJECT_CODE VARCHAR(32) DEFAULT '152317790975712';
      INSERT INTO DA_ASSET(ID) WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<14) SELECT i FROM n;
      INSERT INTO DS_API(ID) VALUES (9),(10),(11);
      INSERT INTO DPP_ETL_TASK(ID,TYPE) SELECT ID,1 FROM DA_ASSET;
      INSERT INTO DPP_ETL_TASK(ID,TYPE) VALUES (15,3),(16,3),(17,4),(18,4);
      INSERT INTO DPP_ETL_TASK(ID,TYPE,STATUS,DEL_FLAG) VALUES(19,1,-2,0),(20,1,-3,0),(21,1,1,1);
      INSERT INTO DPP_ETL_TASK(ID,TYPE,PROJECT_ID,PROJECT_CODE) VALUES(22,1,2,'P2'),(23,3,1,'MISMATCH');""")
    for change,count in [('',14),('INSERT INTO DPP_ETL_TASK(ID,TYPE) VALUES(24,1)',15),
                         ('UPDATE DPP_ETL_TASK SET DEL_FLAG=1 WHERE ID=24',14)]:
        if change: sql(db,change)
        assert dashboard(db,1,'152317790975712') == [count,2,2,14,3]
    assert dashboard(db,2,'P2') == [1,0,0,14,3]
