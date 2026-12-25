"""Acceptance for fixture 74 on a private, disposable service stack."""
import json
from pathlib import Path
import time
from migrations import require

def check(sql, request, token, port):
    def get(path, body=None):
        result=request('/dpp/'+path,token,body)
        require(result['code']==200,'HTTP error for '+path)
        return result['data']

    def execute(failed,score):
        previous=int(sql('SELECT COALESCE(MAX(id),0) FROM dpp_quality_log WHERE quality_id=74'))
        r=request('/quality/qualityTaskExecutor/runExecuteTask/74',port=port,method='PUT')
        require(r['code']==200,'Executor rejected task')
        for _ in range(60):
            current=sql(f"SELECT id FROM dpp_quality_log WHERE quality_id=74 AND id>{previous} AND success_flag IN ('0','1') AND end_time IS NOT NULL ORDER BY id DESC LIMIT 1")
            if current: break
            time.sleep(.5)
        else: raise TimeoutError('Quality run did not finish')
        card=get('qualityTask/getQualityTaskAsset?assetId=17')
        report=get('qualityLog/'+current)
        print('quality report',current,report.get('successFlag'),report.get('score'),card.get('logId'),card.get('score'))
        require(str(card['logId'])==current,'Asset linked to wrong run')
        for row in (card,report):
            require(str(row['successFlag'])==str(int(failed)) and row.get('score')==score,'Result mismatch')
        return current

    def detail(run,rule):
        report=sql(f"SELECT id FROM dpp_evaluate_log WHERE task_log_id={run} AND evaluate_id={rule}")
        return get('evaluateLog/pageErrorData?reportId='+report+'&pageNum=1&pageSize=10')['content'][0]

    def change(doc,kind,**params):
        return get('evaluateLog/updateErrorData',dict(id=doc['id'],reportId=doc['reportId'],updateType=kind,**params))

    # Exercise the same-connection views through the real quality executor and the DPP proxy.
    reference = Path('sql/changes/data-quality/reference')
    sql("USE basin;\n"+(reference/'20261225_P1_FIX_04.sql').read_text())
    require(sql("USE basin;\n"+(reference/'check.sql').read_text()).split()==['0']*4, 'Reference integrity')
    sql("""ALTER TABLE basin.readings ADD COLUMN stat_date DATE DEFAULT '2026-12-01';
        UPDATE basin.readings SET stat_date='2026-12-02' WHERE id=3;
        UPDATE dpp_quality_task_evaluate SET rule_type='DAILY_RECONCILE',rule_code='403',
        eva_column='site,stat_date,depth_m',rule='{"threshold":"0.05"}' WHERE id=7402""")
    try:
        run=execute(False,50)
        report=sql(f"SELECT id FROM dpp_evaluate_log WHERE task_log_id={run} AND evaluate_id=7402")
        errors=get('evaluateLog/pageErrorData?reportId='+report+'&pageNum=1&pageSize=10')['content']
        require(sorted(doc['reasonCode'] for doc in errors)==['MISMATCH','MISMATCH','NO_COUNTERPART'],
                'Missing diagnostic codes')
        require(all('DQ_REASON' not in doc['dataJsonStr'].upper() for doc in errors), 'Diagnostic in physical image')
        print('FIX-04/05 reference views, quality executor, Mongo and DPP diagnostics OK')
        sql("""UPDATE basin.readings SET site='B' WHERE id=2;
          CREATE TABLE basin.sensor_checkpoints(station VARCHAR(8),day_key DATE,approved_depth DECIMAL(6,2),state_code VARCHAR(10));
          INSERT INTO basin.sensor_checkpoints VALUES ('A','2026-12-01',2.10,'VALID'),('A','2026-12-01',2,'RETIRED'),
             ('B','2026-12-01',4,'VALID'),('B','2026-12-01',4.2,'VALID')""")
        config=dict(referenceTable='sensor_checkpoints',referenceKeys='station,day_key',referenceValue='approved_depth',
                    activeColumn='state_code',activeValue='VALID',threshold='0.05')
        for expected,options,codes in [
            (50,{},['DUPLICATE_COUNTERPART','MISMATCH','NO_COUNTERPART']),
            (70,dict(onDuplicate='ANY',onMissing='IGNORE'),['MISMATCH'])]:
            rule=json.dumps(dict(config,**options))
            sql(f"UPDATE dpp_quality_task_evaluate SET rule='{rule}' WHERE id=7402")
            run=execute(False,expected)
            report=sql(f"SELECT id FROM dpp_evaluate_log WHERE task_log_id={run} AND evaluate_id=7402")
            errors=get('evaluateLog/pageErrorData?reportId='+report+'&pageNum=1&pageSize=10')['content']
            require(sorted(doc['reasonCode'] for doc in errors)==codes,'Reference mapping mismatch')
        print('P1-FIX-31 OK composite keys, status, duplicate policy, missing policy, numeric tolerance and Mongo details')
    finally:
        sql("""UPDATE dpp_quality_task_evaluate SET rule_type='REQUIRED_VALIDATION',rule_code='203',
            eva_column='site',rule='{}' WHERE id=7402;
            UPDATE basin.readings SET site='A' WHERE id=2;
            ALTER TABLE basin.readings DROP COLUMN stat_date""")
    run=execute(False,80)
    pages=[get(f'evaluateLog/list?taskLogId={run}&pageNum={p}&pageSize=2') for p in (1,2)]
    require(len({r['id'] for p in pages for r in p['rows']})==4,'Detail pagination')
    doc=detail(run,7401)
    require(json.loads(doc['dataJsonStr'])['depth_m'] is None,'Missing null column')
    require(change(doc,'2',remark='已核验断面水尺记录') and detail(run,7401)['remark']=='已核验断面水尺记录','Remark')
    other=detail(run,7404)
    require(change(other,'3',errorDataId=[other['id']]) and detail(run,7404)['repair']==2,'Ignore')
    sql("UPDATE dpp_quality_task_evaluate SET rule_type='UNAVAILABLE' WHERE id=7404")
    try: execute(True,None)
    finally:
        sql("""UPDATE dpp_quality_task_evaluate SET rule_type=(SELECT strategy_key FROM att_audit_rule
            WHERE code='306' AND del_flag=0) WHERE id=7404""")
    args=dict(tableName='readings',datasourceId=7,oldData=doc,keyWordData={'depth_m':8.0})
    sql("GRANT UPDATE(depth_m) ON basin.readings TO 'basin_read'@'%'")
    try:
        require(change(doc,'1',**args),'Correction rejected')
        require(not change(doc,'1',**args),'Stale edit accepted')
    finally:
        sql("REVOKE UPDATE(depth_m) ON basin.readings FROM 'basin_read'@'%'")
    repaired=detail(run,7401)
    require(repaired['repair']==1 and repaired['repairState']=='APPLIED' and json.loads(repaired['dataJsonStr'])['depth_m']==8 and
            sql('SELECT depth_m FROM basin.readings WHERE id=3')=='8.00','Repair mismatch')
    current=execute(False,90)
    def dimensions(key):
        return get('evaluateLog/statisticsEvaluateOne/'+key)
    def unavailable(rows):
        return rows and all(r.get('proportion') is None and str(r['trendType'])=='-1' for r in rows)
    def details():
        return get('evaluateLog/statisticsEvaluateTable/'+current)
    rows=dimensions(current)
    require(any(str(r['trendType'])=='2' and r['proportion']==0 for r in rows),
            'Last successful run not used after failure')
    sql(f"""CREATE TABLE qa_before_stats AS SELECT id,total,problem_total FROM dpp_evaluate_log
            WHERE task_log_id IN ({current},{run});
        CREATE TABLE qa_before_runs AS SELECT id,start_time,success_flag FROM dpp_quality_log WHERE quality_id=74;
        UPDATE dpp_quality_log SET start_time='2026-12-02 08:30:00' WHERE quality_id=74""")
    try:
        require(dimensions(current)==rows,'Tied run sequence')
        sql(f"UPDATE dpp_quality_log SET success_flag='1' WHERE id={current}")
        require(unavailable(dimensions(current)) and all(r.get('proportion') is None for r in details()),
                'Failed run has comparable results')
        sql(f"""UPDATE dpp_quality_log SET success_flag='0' WHERE id={current};
            UPDATE dpp_evaluate_log SET total=0,problem_total=0 WHERE task_log_id={run}""")
        require(unavailable(dimensions(run)) and all(str(r['trendType'])=='-1' for r in dimensions(current)),
                'Empty baseline treated as zero')
        sql(f"UPDATE dpp_evaluate_log SET total=0,problem_total=0 WHERE task_log_id={current}")
        require(unavailable(dimensions(current)) and all(r.get('proportion') is None for r in details()),
                'Empty run treated as zero')
        sql(f"UPDATE dpp_evaluate_log SET total=1,problem_total=2 WHERE task_log_id={current}")
        require(unavailable(dimensions(current)),'Invalid denominator')
    finally:
        sql("""UPDATE dpp_quality_log q JOIN qa_before_runs b USING(id)
               SET q.start_time=b.start_time,q.success_flag=b.success_flag;
            UPDATE dpp_evaluate_log e JOIN qa_before_stats b USING(id)
               SET e.total=b.total,e.problem_total=b.problem_total;
            DROP TABLE qa_before_runs,qa_before_stats""")
    print('P1-FIX-27 OK failed runs, real zero, empty and invalid checks, same-time ordering')
