"""End-to-end checks against the disposable release stack only."""
import json
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor
from migrations import require


def graph(compose,work,env,port,stack,admin,guest,table,sql):
    # A chain, a disconnected namesake and a task with an unrelated input.
    query=f"""CREATE
    (o:Table {{name:'ODS 水位观测',tableName:'`basin`.`ods_level`'}}),
    (a:Task {{name:'观测值清洗',taskId:981}}),
    (d:Table {{name:'DWD 水位清洗',tableName:'`basin`.`water_observation`'}}),
    (b:Task {{name:'断面日汇总',taskId:982}}),
    (s:Table {{name:'DWS 水位日报',tableName:'`basin`.`daily_level`'}}),
    (c:Task {{name:'趋势分析',taskId:983}}),
    (r:Table {{name:'ADS 水位分析',tableName:'`basin`.`level_trend`'}}),
    (x:Table {{name:'外部观测',tableName:d.tableName,datasourceHostPort:'127.0.0.1:1'}}),
    (y:Table {{name:'同名记录',tableName:d.tableName,datasourceHostPort:'127.0.0.1:2'}}),
    (o)-[:TABLE_TO_TASK]->(a)-[:TASK_TO_TABLE]->(d)-[:TABLE_TO_TASK]->(b)
       -[:TASK_TO_TABLE]->(s)-[:TABLE_TO_TASK]->(c)-[:TASK_TO_TABLE]->(r),
    (x)-[:TABLE_TO_TASK]->(a)
    FOREACH(n IN [o,d,s,r] | SET n.datasourceHostPort='127.0.0.1:{port}',n.dbName='basin');"""
    subprocess.run(compose+['exec','-T','graph','sh','-ec','cypher-shell -u neo4j -p "${NEO4J_AUTH#*/}"'],
                   cwd=work,env=env,input=query,text=True,check=True)
    check_graph(stack,admin,guest,table,sql)


def check_graph(stack,admin,guest,table,sql):
    sql("""INSERT INTO dpp_etl_task_instance
        (id,cat_id,cat_code,name,task_id,task_code,task_version,person_charge,project_id,project_code,ds_id,start_time,status)
        VALUES(98101,1,'A01','观测值清洗',981,'QX981',1,'周明',1,'QX',98101,'2026-12-01 06:10:00','6'),
              (98102,1,'A01','观测值清洗',981,'QX981',1,'周明',1,'QX',98102,'2026-12-02 06:10:00','7')""")
    chain=['ODS 水位观测','观测值清洗','DWD 水位清洗','断面日汇总','DWS 水位日报','趋势分析','ADS 水位分析']
    for path in [f'/mc/table/{table}/lineage','/da/asset/dataLineage/76']:
        require(stack.request(path,guest)['code']!=200,'Unrelated project could read lineage')
        result=stack.request(path,admin)
        require(result['code']==200,'Graph lookup '+path)
        data=result['data']
        nodes={str(n['id']):n['name'] for n in data['tables']+data['tasks']}
        require(len(nodes)==7 and len(data['rels'])==6 and data['currentTable']['name']==chain[2],'Lineage root or scope')
        edges={(nodes[str(r['startNodeId'])],nodes[str(r['endNodeId'])],r['type']) for r in data['rels']}
        require(edges=={(a,b,'TASK_TO_TABLE' if i%2 else 'TABLE_TO_TASK')
                        for i,(a,b) in enumerate(zip(chain,chain[1:]))},'Graph direction')
        if path.startswith('/da/'):
            latest=next(t for t in data['tasks'] if t['name']==chain[1])
            require(latest['taskStatus']=='7' and latest.get('taskTime'),'Missing latest ETL status')
        require('127.0.0.1' not in json.dumps(data),'Endpoint leaked')
    print('P1-FIX-43/48 both roots, seven nodes, six directed edges, source and project isolation OK')


def publication_permissions(stack,guest):
    path='/da/asset/76/publication'
    for suffix,body in [('',None),('',dict(revision=0)),('/withdraw',dict(revision=0))]:
        require(stack.request(path+suffix,guest,body)['code']==403,'Guest publication access')
    print('P1-FIX-49 guest configuration, publication and withdrawal denied')


def batch(sql,stack,admin,port):
    def api(path,body=None):
        response=stack.request('/dpp/evaluateLog/'+path,admin,body)
        require(response['code']==200,'Quality operation')
        return response['data']

    prior=int(sql('SELECT MAX(id) FROM dpp_quality_log WHERE quality_id=74'))
    values=','.join(f"({i},NULL,'{site}')" for i,site in enumerate(['A','B']*15,101))
    sql('INSERT INTO basin.readings VALUES '+values)
    try:
        result=stack.request('/quality/qualityTaskExecutor/runExecuteTask/74',port=port,method='PUT')
        require(result['code']==200,'Batch execution')
        for _ in range(60):
            run=sql(f"SELECT id FROM dpp_quality_log WHERE quality_id=74 AND id>{prior} AND success_flag IN ('0','1') AND end_time IS NOT NULL ORDER BY id DESC LIMIT 1")
            if run: break
            time.sleep(.5)
        else: raise TimeoutError('Batch report')
    finally:
        sql('DELETE FROM basin.readings WHERE id BETWEEN 101 AND 130')
    def report(rule):
        return sql(f'SELECT id FROM dpp_evaluate_log WHERE task_log_id={run} AND evaluate_id={rule}')
    def docs(key):
        return api('pageErrorData?reportId='+key+'&pageNum=1&pageSize=100')['content']
    key=report(7401)
    ids=[d['id'] for d in docs(key)]
    require(len(ids)==30,'Expected 30 missing readings')
    ids=ids[:18]  # Reserve the remaining twelve for the browser
    other=docs(report(7404))[0]['id']
    def ignore(group):
        return api('updateErrorData',dict(reportId=key,errorDataId=group,updateType='3'))
    def ignored():
        return {d['id'] for d in docs(key) if d.get('repair')==2}
    require(not ignore(ids[:3]+[other]) and not ignore(ids[:2]*2) and not ignored(),'Cross-report or duplicate')
    require(ignore(ids[:12]) and ignored()==set(ids[:12]),'Ignore 12 records')
    require(not ignore(ids[:12]) and not ignore(ids[10:16]) and ignored()==set(ids[:12]),'Replay or partial update')
    groups=[ids[12:16],ids[14:]]
    with ThreadPoolExecutor(2) as pool:
        results=list(pool.map(ignore,groups))
    require(results.count(True)==1 and ignored()==set(ids[:12]+groups[results.index(True)]),'Concurrent batches')
    require(ignore(list(set(ids)-ignored())) and ignored()==set(ids),'Reservations leaked')
    require(docs(report(7404))[0].get('repair')!=2,'Unrelated report modified')
    print('P1-FIX-45 ignore 12, duplicate, mixed reports, partial rollback, overlapping batches and retry 18/18 OK')
    return dict(log=run,report=key)


def dm_seed(sql,env,encrypt):
    subprocess.run(['java','-cp',env['QA_MAIN_CP'],'qa/release/QualitySchema.java'],env=env,check=True)
    password=encrypt(env['REPORT_PASSWORD'])
    port=int(env['PEER_DM_PORT'])
    sql(f"""INSERT INTO da_datasource(id,datasource_name,datasource_type,ip,port,datasource_config)
         VALUES(941,'青溪水情业务库','DM8','127.0.0.1',{port},
         JSON_OBJECT('dbname','QX_WATER','sid','QX_WATER','username','QX_WATER','password','{password}'))""")
