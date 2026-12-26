"""Business API tests on the isolated stack created by live.py."""
import json
import time
from pathlib import Path
from migrations import require


def reviews(sql, stack, admin, guest):
    def call(path, body=None, method=None, ok=True, token=admin):
        reply = stack.request('/ds/'+path,token,body,method=method)
        require((reply.get('code')==200)==ok, path+' '+str(reply.get('code'))+' '+str(reply.get('msg',''))[:120])
        return reply.get('data')

    doc = json.loads(Path('qa/p4/level.json').read_text())
    config = dict(doc['config'],sourceId='7')
    draft = dict(catId=4,catCode='A01A02',name='青溪断面逐时水位查询',apiVersion='v1',
                 apiUrl='/api/water/hourly',reqMethod='1',apiServiceType='2',resDataType='2',
                 executeConfig=config,limitJson='{"enable":"1","times":60,"seconds":60}',
                 reqParamsList=doc['request'],resParamsList=doc['response'],status='1',validFlag=True,
                 params=dict(obs_date='2026-12-01'))
    call('api/validateDraft',dict(draft,params={}),ok=False)
    require(call('api/validateDraft',draft)==['water_level_m'],'Draft contains business values')
    key = int(call('api',draft))
    draft['id'] = key
    require(sql(f'SELECT status FROM ds_api WHERE id={key}')=='0','Draft published')
    prefix = f'api/{key}/'
    release = f'api/release/{key}'
    call(release,ok=False)
    call('api/serviceTesting',draft,ok=False)
    info = call(prefix+'review')
    body = dict(revision=info['revision'],mapping=doc['review'],submit=False)
    call(prefix+'mapping',dict(body,mapping=[]),ok=False)
    require(info['origins']['water_level_m']==dict(schema='basin',table='water_observation',column='water_level_m'),
            'Wrong SQL source')
    for field in ('database','schema','table','column'):
        wrong=dict(doc['review'][0])
        wrong[field]='unrelated'
        call(prefix+'mapping',dict(body,mapping=[wrong],submit=True),ok=False)
    print('P1-FIX-32 OK SQL source and mismatched schema, table and field rejected')
    call(prefix+'mapping',body)
    info = call(prefix+'review')
    body.update(submit=True,revision=info['revision'])
    call(prefix+'mapping',body)
    call(prefix+'mapping',body,ok=False)
    info = call(prefix+'review')
    decision = dict(revision=info['revision'],approve=True)
    call(prefix+'decision',decision,ok=False,token=guest)
    level="UPDATE da_asset_column SET sensitive_level_id={} WHERE asset_id=76 AND column_name='water_level_m'"
    sql(level.format(3))
    try: call(prefix+'decision',decision,ok=False)
    finally: sql(level.format('NULL'))
    require(call(prefix+'review')['history'][0]['action']=='SUBMITTED','Approval was not rolled back')
    call(prefix+'decision',decision)
    info = call(prefix+'review')
    version = info['history'][0]['policyVersion']
    require([r['action'] for r in info['history']]==['APPROVED','SUBMITTED','DRAFT'],'Review events')
    require(len(call('api/serviceTesting',draft))==3,'Approved preview')
    print('FIX-07 mapping, missing field, permission and history OK')
    sql(f"INSERT INTO att_client_api_rel(client_id,api_id,pv_flag,status,valid_flag,del_flag) VALUES(7801,{key},1,1,1,0)")
    sql(level.format(3))
    try: call(release,ok=False)
    finally: sql(level.format('NULL'))
    call(release)
    url='/services/v1/api/water/hourly?obs_date=2026-12-01&client_token='+stack.client()
    for _ in range(15):
        time.sleep(.35)
        reply=stack.request(url)
        if reply.get('code')==200: break
    require(len(reply.get('data') or [])==3,'New published API '+str(reply.get('msg')))
    for _ in range(25):
        stamp=sql(f"SELECT request_id FROM ds_api_log WHERE api_id={key} AND status=1 AND policy_version='{version}'")
        if stamp: break
        time.sleep(.3)
    require(len(stamp)==36,'Request ID not persisted')
    page=call('apiLog/list?pageNum=1&pageSize=10&requestId='+stamp+'&policyVersion='+version)
    require(len(page['rows'])==1 and page['rows'][0]['requestId']==stamp and page['rows'][0]['policyVersion']==version,'Audit linkage')
    print('FIX-09 actual request, policy version and filtered log OK')
    def blocked():
        require(not call('api/serviceTesting',draft,ok=False),'Debug disclosed reclassified values')
        denied=stack.request(url)
        require(denied['code']==403 and not denied.get('data'),'Previously public API still returned values')
    # Same source and field, independent approved database. Broken links deny access conservatively.
    sql("""INSERT INTO mc_table(task_id,datasource_id,table_name,db_name,schema_name)
             VALUES(89,7,'water_observation','reservoir','reservoir');
           SET @other=LAST_INSERT_ID();
           INSERT INTO da_asset(id,name,cat_code,datasource_id,table_name,table_comment,data_count,field_count,
             status,valid_flag,del_flag,source,type,create_type,table_type,table_id)
             VALUES(94,'水库断面观测','A04A03',7,'water_observation','库区观测水位',72,1,2,1,0,3,1,2,1,@other);
           INSERT INTO da_asset_column(asset_id,column_name,column_type,sensitive_level_id,valid_flag,del_flag)
             VALUES(94,'water_level_m','DECIMAL',3,1,0)""")
    other=sql("SELECT table_id FROM da_asset WHERE id=94")
    try:
        require(sql("SELECT policy_category FROM dg_scoped_field_policy WHERE asset_id=94")=='-1','Wrong classification')
        require(len(call('api/serviceTesting',draft))==3 and stack.request(url)['code']==200,'Cross-database policy collision')
        sql("UPDATE mc_table SET schema_name='basin' WHERE id="+other)
        require(stack.request(url)['code']==200,'Database was ignored')
        sql("UPDATE mc_table SET db_name='basin' WHERE id="+other)
        blocked()
        sql("UPDATE mc_table SET del_flag=1 WHERE id="+other)
        blocked()
    finally:
        sql("DELETE FROM da_asset_column WHERE asset_id=94; DELETE FROM da_asset WHERE id=94; DELETE FROM mc_table WHERE id="+other)
    print('P1-FIX-46 OK distinct databases, duplicate classification and stale metadata links')
    sql(level.format(3))
    try:
        blocked()
        for suffix in ('','/export'):
            denied=stack.request('/da/asset/preview'+suffix,admin,dict(id=76,pageNum=1,pageSize=10,filter='',orderBy=[]))
            require(denied['code']==601 and not denied.get('data'),'Unbound asset level disclosed')
    finally: sql(level.format('NULL'))
    col=sql("SELECT id FROM da_asset_column WHERE asset_id=76 AND column_name='water_level_m'")
    sql(f"""INSERT INTO dg_desensitize_assetcolumn(asset_id,assetcolumn_id,data_category_id,valid_flag,del_flag)
            VALUES(76,{col},76,1,0)""")
    try:
        blocked()
        sql(f"UPDATE dg_desensitize_assetcolumn SET valid_flag=0 WHERE assetcolumn_id={col}")
        blocked()
    finally: sql(f"DELETE FROM dg_desensitize_assetcolumn WHERE assetcolumn_id={col}")
    require(len(call('api/serviceTesting',draft))==3 and stack.request(url)['code']==200,'Restored public policy')
    print('P1-FIX-25 OK approval, publication, level, active and disabled binding, debug, live, asset and recovery')
    call(f'api/cancel/{key}')
    call(prefix+'decision',dict(approve=False,revision=call(prefix+'review')['revision']))
    call(release,ok=False)
    call('api',dict(draft,apiVersion='v2'),method='PUT')
    call(release,ok=False)
    require(call(prefix+'review')['history'][0]['action']=='INVALIDATED','Definition change')
    # A second version changes the projection and requires fresh review.
    masked = dict(draft,apiVersion='v2',
        executeConfig=dict(config,sqlText=config['sqlText'].replace('SELECT water_level_m','SELECT duty_contact')),
        resParamsList=[dict(fieldName='duty_contact',fieldComment='值守电话')])
    call('api',masked,method='PUT')
    mapping = [dict(doc['review'][0],column='duty_contact',alias='duty_contact',decision='MASK',categoryId=76)]
    call(prefix+'mapping',dict(revision=call(prefix+'review')['revision'],mapping=mapping,submit=True))
    info=call(prefix+'review')
    require(info['history'][0]['policyVersion']!=version,'Policy version reused')
    call(prefix+'decision',dict(revision=info['revision'],approve=True))
    values=call('api/serviceTesting',masked)
    require(len(values)==3 and all(row['duty_contact']=='025-****0126' for row in values),'Mask mapping ignored')
    sql("UPDATE dg_desensitize_assetcolumn SET valid_flag=0 WHERE asset_id=76")
    try: call('api/serviceTesting',masked,ok=False)
    finally: sql("UPDATE dg_desensitize_assetcolumn SET valid_flag=1 WHERE asset_id=76")
    print('FIX-08 draft, validation, review, release, call, cancel, revoke, new masked version OK')


def prepare_schedules(sql, stack, token):
    cron='0/15 * * * * ?'
    def post(path,body):
        r=stack.request(path,token,body)
        require(r['code']==200,path+' '+str(r.get('msg'))[:100])

    post('/mc/task',dict(sourceSystemId=3,sourceSystemName='水情监测预警系统',name='水情观测库结构巡检',
                         datasourceId=8,dbType='MySql',collectionMode='1',collectionScope='2',status='0',
                         collectType='1',scheduler='QUARTZ',cronExpression=cron))
    key=int(sql("SELECT id FROM mc_task WHERE name='水情观测库结构巡检'"))
    post('/mc/task/updateReleaseJobTask',dict(id=key,status='1'))
    post('/dpp/qualityTask/updateDaDiscoveryTaskCronExpression',dict(id=74,cycle=cron))
    jobs=sql("""SELECT job_name FROM qrtz_triggers WHERE sched_name='QDataMain' AND job_group IN ('quality','metadata')
                AND trigger_state='PAUSED' ORDER BY job_name""").splitlines()
    require(len(jobs)==2,'Expected two paused JDBC jobs '+str(jobs))
    print('FIX-10 JDBC jobs saved',jobs)
    return key,jobs


def schedules(sql, stack, token, key, jobs):
    def status(path, task, value):
        r=stack.request(path,token,dict(id=task,status=value))
        require(r['code']==200,path+' '+str(r.get('msg'))[:100])

    mc='/mc/task/updateReleaseSchedule'
    dq='/dpp/qualityTask/updateDppQualityTaskStatus'
    paused="""SELECT job_name FROM qrtz_triggers WHERE sched_name='QDataMain' AND job_group IN ('quality','metadata')
                AND trigger_state='PAUSED' ORDER BY job_name"""
    require(sql(paused).splitlines()==jobs,'Restart lost the schedules')
    prior=int(sql('SELECT COALESCE(MAX(id),0) FROM dpp_quality_log WHERE quality_id=74'))
    status(mc,key,'1')
    status(dq,74,'0')
    for _ in range(50):
        time.sleep(1)
        meta=sql(f"SELECT id FROM mc_task_instance WHERE task_id={key} AND status='9' AND total_count>0 AND success_count=total_count")
        report=sql(f"SELECT id FROM dpp_quality_log WHERE quality_id=74 AND id>{prior} AND success_flag='0' AND end_time IS NOT NULL ORDER BY id DESC LIMIT 1")
        if meta and report: break
    else: raise AssertionError('Missing scheduled collection or quality score '+str((meta,report)))
    detail=stack.request('/dpp/qualityLog/'+report,token)['data']
    require(detail['score']==90 and detail['problemData']==1,'Scheduled report score')
    status(mc,key,'0')
    status(dq,74,'1')
    require(sql(paused).splitlines()==jobs,'Triggers not paused')
    require(int(sql(f"SELECT COUNT(*) FROM mc_table_log WHERE task_id={key} AND snapshot_size>0"))>0,'Missing snapshots')
    print('FIX-10 restored JDBC schedules, automatic collection, 90-point report and pause OK',meta,report)


def classification(stack,token):
    def read(path):
        res=stack.request('/dg/'+path,token)
        require(res['code']==200,'Classification '+path+' '+str(res.get('msg'))[:110])
        return res['data']

    from urllib.parse import urlencode
    def grades(**fields):
        return read("dataLevel/list?"+urlencode(dict(pageSize=1,**fields)))
    active=grades(shortName='L3')['rows'][0]
    query=dict(shortName='L3',name=active['name'][:2],description=active['description'][1:5],
               sensitiveLevel=active['sensitiveLevel'],validFlag='true')
    require(grades(**query)['total']==1 and grades(**dict(query,validFlag='false'))['total']==0,
            'Level combined search or disabled status')
    require(grades(**dict(query,description='防汛设备维护日志'))['total']==0,'Description ignored')
    require(grades(description='分级定义',pageNum=2)['total']>=2 and
            grades(description='分级定义',pageNum=2)['rows'][0]['id']!=grades(description='分级定义',pageNum=1)['rows'][0]['id'],
            'Description pagination')
    require(grades()['total']>1,'Unfiltered levels')
    print('P1-FIX-36 OK code, partial description, name, sensitivity, status, page and reset')
    rows=read('dataCategory/list?pageNum=1&pageSize=100')['rows']
    category=next(r for r in rows if r['id']==76)
    require(category['effectiveFieldCount']==1 and category['dataLevelShortName']=='L3','Effective field count')
    require(next(r for r in rows if r['id']==16)['effectiveFieldCount']==0,'Inactive classification counted')
    path='DgDesensitizeList/list?pageNum=1&pageSize=20&dataCategoryId=76&effectiveOnly=true'
    page=read(path+'&levelCode=L3')
    require(page['total']==1 and page['rows'][0]['assetcolumnName']=='duty_contact','Category jump or level filter')
    require(read(path+'&levelCode=L2')['total']==0,'Mismatched level')
    rules=read('desensitizeRules/list?pageNum=1&pageSize=10&dataCategoryId=76')
    require({r['id'] for r in rules['rows']}=={96,97},'Rules per category')
    require(read('desensitizeRules/matches/76')=={'1':96,'3':96,'4':97},'Scene winners')
    print('FIX-12 effective fields, L3, excluded L2 and 3 scene matches OK')
