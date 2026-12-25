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
    finally:
        sql("""UPDATE dpp_quality_task_evaluate SET rule_type='REQUIRED_VALIDATION',rule_code='203',
            eva_column='site',rule='{}' WHERE id=7402;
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
    execute(False,90)
