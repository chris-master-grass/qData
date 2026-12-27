"""Mutating checks. Only call with the isolated MySQL adapter used to create fixtures."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from time import monotonic, sleep
from migrations import require

def collect(sql, stack, admin):
    sql("""INSERT INTO mc_task(id,source_system_id,source_system_name,name,datasource_id,db_type,
        collection_mode,collection_scope,status,valid_flag,del_flag,collect_type)
        VALUES(75,3,'山洪灾害监测预警系统','青溪水文观测采集',7,'MySql',1,2,1,1,0,1)""")

    url='/mc/taskExecutor/runExecuteTask/75'
    def deliver(instance):
        return stack.request(url+'?instanceId='+str(instance),admin,method='PUT')['code']

    def snapshot():
        return sql("""SELECT id,snapshot_size FROM mc_table_log
          WHERE task_id=75 AND table_name='water_observation' ORDER BY id DESC LIMIT 1""").split()

    for bad in ('','0','-1','001','invalid'):
        require(deliver(bad)==400,'Invalid workflow id accepted')
    require(stack.request(url,admin,method='PUT')['code']==400,'Missing workflow id accepted')
    require(sql('SELECT COUNT(*) FROM mc_task_instance WHERE task_id=75')=='0','Unexpected unkeyed run')
    sql("""ALTER TABLE mc_table_log ADD CONSTRAINT qa_snapshot_fault
            CHECK (task_id<>75 OR table_name<>'water_observation')""")
    try:
        require(deliver(881)!=200,'Acknowledged incomplete collection')
        failed=sql("SELECT id,status FROM mc_task_instance WHERE task_id=75 AND workflow_instance_id=881").split()
        require(len(failed)==2 and failed[1]=='2','Failure not persisted')
        prior=sql("SELECT id FROM mc_table_log WHERE task_id=75 ORDER BY id").split()
        require(prior,'Expected other committed tables')
    finally: sql('ALTER TABLE mc_table_log DROP CHECK qa_snapshot_fault')
    with ThreadPoolExecutor(max_workers=2) as pool:
        replies=list(pool.map(deliver,[881,881]))
    require(200 in replies and deliver(881)==200,'Retry or replay rejected')
    require(sql("SELECT id,status FROM mc_task_instance WHERE task_id=75").split()==[failed[0],'9'],
            'Retry created another instance')
    require(set(prior)<=set(sql('SELECT id FROM mc_table_log WHERE task_id=75').split()),'Lost committed tables')
    first,size=snapshot()
    table=int(sql("SELECT id FROM mc_table WHERE task_id=75 AND table_name='water_observation'"))
    require(size=='4' and stack.request('/mc/table/toggle',admin,dict(id=table,status='1'))['code']==200,
            'Initial release failed')
    sql(f"UPDATE mc_column SET business_definition='站点测报' WHERE table_id={table}")
    identities=f"SELECT id,column_name,business_definition FROM mc_column WHERE table_id={table} AND column_name<>'duty_contact' AND del_flag=0 ORDER BY id"
    original=sql(identities)
    sql("""ALTER TABLE basin.water_observation ADD COLUMN duty_contact VARCHAR(32) COMMENT '值守电话';
        UPDATE basin.water_observation SET duty_contact='025-55580126'""")
    require(deliver(881)==200 and snapshot()==[first,'4'],'Replay collected later schema')
    require(deliver(882)==200,'Next workflow failed')
    second,size=snapshot()
    require(len(original.splitlines())==4 and sql(identities)==original,'Field identity or annotations lost')
    require(second!=first and deliver(882)==200 and sql(
        'SELECT COUNT(*) FROM mc_task_instance WHERE task_id=75')=='2','Duplicate workflow')
    print('P1-FIX-28 OK invalid keys, partial failure, concurrent retry, replay and next workflow')
    require(size=='5' and sql(f"SELECT version,released_log_id,released_version FROM mc_table WHERE id={table}").split()
            ==['2',first,'1'],'Released version drift')
    stack.metadata(admin,table,first,second)
    result=stack.request(f'/mc/mcTableLog/compare?tableId={table}&baseLogId={first}&targetLogId={second}',admin)['data']
    for key,size in [('base',4),('target',5)]:
        row=result[key]
        require(row['snapshotSize']==size and row['completedAt'] and row['collectionMode']=='1'
                and row['executionMode']=='CALLBACK' and row['dataType']=='2','Snapshot summary missing')
        query=f"/mc/mcTableLog/list?tableId={table}&pageNum=1&pageSize=1&version="+row['version']
        matches=stack.request(query,admin)['data']
        require(matches['total']==1 and matches['rows'][0]['id']==row['id'],'Version lookup failed')
    print('FIX-11 both headers, instance times, execution and old version search OK')
    return table,first,second

def calls(sql,stack,admin):
    """Start on an unused quota after midnight traffic has settled. No concurrent traffic."""
    def metric():
        overview=stack.request('/system/dashboard/overview?projectId=1&projectCode=152317790975712',admin)['data']
        rows=overview['calls']['data']
        day=int(overview['dates'][-1][-2:])
        today=next((r for r in rows if r['dayNumber']==day),{})
        return [today.get(k,0) for k in ('calls','successes','failures','sharedRows')]

    start=int(sql('SELECT COALESCE(MAX(id),0) FROM ds_api_log'))
    initial=metric()
    url='/services/v1/api/water/daily?obs_date=2026-12-01&client_token='+stack.client()
    states=[]
    begin=monotonic()
    for i in range(62):
        update="UPDATE att_client_api_rel SET status={} WHERE client_id=7801 AND api_id=13"
        if i==1: sql(update.format(0))
        try: response=stack.request(url)
        finally:
            if i==1: sql(update.format(1))
        if response['code']==200:
            require(response['data']==[{'water_level_m':v} for v in (2,8,4)],'Unexpected output')
        states.append(response['code'])
    require(monotonic()-begin<60 and states[1]==403 and states[-1]==429 and
            Counter(states)=={200:60,403:1,429:1},'Quota window failed')
    for _ in range(60):
        rows=sql(f"""SELECT status,caller_size FROM ds_api_log WHERE id>{start} AND caller_id='7801'
                 AND api_id='13' ORDER BY id""").splitlines()
        if len(rows)>=62: break
        sleep(.25)
    require(Counter(tuple(r.split()) for r in rows)=={('1','3'):60,('0','0'):2},'Unexpected async rows')
    require(sql(f"""SELECT COUNT(*) FROM ds_api_log WHERE id>{start} AND
        (caller_url LIKE '%client_token%' OR caller_params LIKE '%token%' OR caller_params LIKE '%2026-12-01%')""")=='0',
        'Call log disclosure')
    require([a-b for a,b in zip(metric(),initial)]==[62,60,2,180],'Dashboard reconciliation failed')
    print('A4 OAuth and async dashboard OK, 60 successes, 403 and 429, 180 rows')
