"""Additional tests for the disposable basin catalog and the same server as the UI."""
from pathlib import Path
from migrations import require


def run(sql,stack,admin,guest):
    sql("""CREATE TABLE basin.gauge_register(gauge_id INT PRIMARY KEY,site_code VARCHAR(16));
        INSERT INTO basin.gauge_register VALUES(1,'QX-01'),(2,'QX-02');
        CREATE VIEW basin.gauge_sites AS SELECT gauge_id,site_code FROM basin.gauge_register;
        INSERT INTO mc_task(id,source_system_id,source_system_name,name,datasource_id,db_type,
            collection_mode,collection_scope,status,valid_flag,del_flag,collect_type,object_types,sync_actions,missing_action)
        VALUES(89,3,'水情监测系统','青溪测站元数据巡检',7,'MySql',1,2,1,1,0,1,'TABLE','ADD','KEEP')""")

    def ask(path,method='GET',user=admin,code=200):
        result=stack.request(path,user,method=method)
        require(result['code']==code,path+' returned '+str(result['code']))
        return result.get('data')

    def scan(instance):
        ask('/mc/taskExecutor/runExecuteTask/89?instanceId='+str(instance),'PUT')
        require(sql(f"SELECT status FROM mc_task_instance WHERE task_id=89 AND workflow_instance_id={instance}")=='9',
                'Collection failed '+str(instance))

    def count(name):
        return int(sql(f"SELECT COUNT(*) FROM mc_table WHERE task_id=89 AND del_flag=0 AND table_name='{name}'"))

    def snapshots():
        return int(sql("SELECT COUNT(*) FROM mc_table_log WHERE task_id=89 AND table_name='gauge_register'"))

    require(ask('/mc/task/89')['objectTypes']=='TABLE','Missing saved object selection')
    scan(8901)
    require(count('gauge_register')==1 and count('gauge_sites')==0 and snapshots()==0,'Header-only scope')
    sql("UPDATE mc_task SET object_types='TABLE,VIEW,COLUMN' WHERE id=89")
    scan(8902)
    require(count('gauge_sites')==1 and snapshots()==0,'Add-only changed existing fields')
    sql("UPDATE mc_task SET sync_actions='UPDATE' WHERE id=89")
    scan(8903)
    require(snapshots()==1,'Missing initial field snapshot')
    scan(8904)
    require(snapshots()==1,'Incremental duplicate')
    sql("UPDATE mc_task SET collection_mode='2' WHERE id=89")
    scan(8905)
    require(snapshots()==2,'Full snapshot missing')
    sql("DROP VIEW basin.gauge_sites;UPDATE mc_task SET collection_mode='1' WHERE id=89")
    scan(8906)
    require(count('gauge_sites')==1,'Retention policy ignored')
    sql("UPDATE mc_task SET missing_action='CONFIRM' WHERE id=89")
    scan(8907)
    view=sql("SELECT id FROM mc_table WHERE task_id=89 AND table_name='gauge_sites' AND missing_status=1 AND del_flag=0")
    require(view.isdigit(),'Missing confirmation')
    path=f'/mc/table/{view}/approveMissing'
    ask(path,'POST',guest,403)
    ask(path,'POST')
    sql('CREATE VIEW basin.gauge_sites AS SELECT gauge_id,site_code FROM basin.gauge_register')
    scan(8908)
    require(sql('SELECT missing_status FROM mc_table WHERE id='+view)=='0' and count('gauge_sites')==1,
            'Restored view was removed')
    sql('DROP VIEW basin.gauge_sites')
    scan(8909)
    ask(path,'POST')
    scan(8910)
    require(count('gauge_sites')==0,'Confirmed removal not applied')
    target=sql("SELECT id FROM mc_table WHERE task_id=89 AND table_name='gauge_register' AND del_flag=0")
    history='/mc/table/'+target+'/headerEvents'
    ask(history,user=guest,code=403)
    sql("""ALTER TABLE basin.gauge_register COMMENT='青溪水位测站登记表';
        UPDATE mc_task SET object_types='TABLE',sync_actions='UPDATE' WHERE id=89""")
    scan(8931)
    scan(8932)
    events=ask(history)
    require(len(events)==2 and events[0]['newComment']=='青溪水位测站登记表'
            and events[0].get('oldComment')!=events[0]['newComment'],'Header change missing or duplicated')
    require(sql("SELECT header_pending,column_count FROM mc_table WHERE id="+target)=='1\t2'
            and snapshots()==2,'Header scan overwrote fields or snapshot')
    rejected=stack.request('/mc/table/toggle',admin,dict(id=int(target),status='1'))
    require(rejected['code']!=200 and sql("SELECT status FROM mc_table WHERE id="+target)=='0','Stale release')
    sql("UPDATE mc_task SET object_types='TABLE,COLUMN' WHERE id=89")
    scan(8933)
    require(sql("SELECT header_pending FROM mc_table WHERE id="+target)=='0' and snapshots()==3,
            'No field reconciliation')
    require(stack.request('/mc/table/toggle',admin,dict(id=int(target),status='1'))['code']==200,'Fresh release failed')
    require(stack.request('/mc/table/toggle',admin,dict(id=int(target),status='0'))['code']==200,'Withdraw failed')
    print('P1-FIX-42 OK header history, permissions, no duplicate, stale release blocked, reconciliation and release')
    sql("""CREATE VIEW basin.gauge_sites AS SELECT gauge_id,site_code FROM basin.gauge_register;
        CREATE VIEW basin.gauge_public AS SELECT gauge_id FROM basin.gauge_register;
        UPDATE mc_task SET object_types='VIEW',sync_actions='ADD,UPDATE',missing_action='DELETE' WHERE id=89""")
    scan(8911)
    require(count('gauge_sites')==1 and count('gauge_public')==1,'View scope lost')
    sql("""UPDATE mc_table SET status='1' WHERE task_id=89 AND table_name='gauge_public' AND del_flag=0;
        DROP VIEW basin.gauge_sites,basin.gauge_public""")
    # Only the two reference views from this isolated test installation remain.
    views=sql("SELECT table_name FROM information_schema.views WHERE table_schema='basin' ORDER BY table_name")
    require(views.splitlines()==['dq_station_registry','dq_water_daily'],'Unexpected fixture views')
    restore=Path('sql/changes/data-quality/reference/20261225_P1_FIX_04.sql').read_text()
    sql("DROP VIEW basin.dq_station_registry,basin.dq_water_daily")
    try:
        scan(8912)
        require(count('gauge_sites')==1,'Empty catalog triggered removal')
    finally:
        sql("USE basin;\n"+restore)
    sql("CREATE VIEW basin.gauge_current AS SELECT site_code FROM basin.gauge_register")
    scan(8913)
    require(count('gauge_sites')==0 and count('gauge_public')==1 and count('gauge_register')==1,
            'Automatic removal violated publication or collection scope')
    print('P1-FIX-29 OK automatic removal, empty catalog, published and out-of-scope protection')
    print('P1-FIX-29 OK tables, views, columns, add/update, incremental/full, retention and confirmed removal')

    path='/mc/table/list?tableName=water_observation&datasourceId=7&pageNum=1&pageSize=1'
    raw=ask(path)
    sql("""UPDATE mc_table SET last_collected_at=IF(task_id=89,'2026-12-01 10:00:00','2026-12-02 10:00:00')
           WHERE datasource_id=7 AND table_name='water_observation';
           INSERT INTO mc_task_scheduler(task_id,scheduler,cron_expression,status) VALUES(89,'QUARTZ','0 15 6 * * ?',0)""")
    merged=ask(path+'&physical=true')
    require(raw['total']>=2 and merged['total']==1,'Wrong physical count')
    row=merged['rows'][0]
    require(row['sourceCount']==raw['total'] and '89' in row['sourceTasks'] and
            'physicalEndpoint' not in row,'Provenance or endpoint disclosure')
    require(ask(path+'&taskId=89&physical=true')['rows'][0]['sourceCount']==1,'Task filter dropped')
    sources=row['sourceRecords']
    chosen=next(r for r in sources if str(r['taskId'])=='89')
    require(str(row['taskId'])!='89' and str(sources[0]['id'])==str(row['id']) and len(sources)==raw['total']
            and chosen['taskName']=='青溪测站元数据巡检' and chosen['cronExpression']=='0 15 6 * * ?'
            and 'physicalEndpoint' not in str(sources),'Wrong latest source or provenance')
    sql("UPDATE mc_table SET last_collected_at=NOW(6) WHERE task_id=89 AND table_name='water_observation'")
    require(str(ask(path+'&physical=true')['rows'][0]['taskId'])=='89','Latest source did not switch')
    print('P1-FIX-41 OK latest collection, task and schedule, distinct sources and endpoint privacy')
    path='/mc/table/'+str(row['id'])+'/lineage'
    ask(path,user=guest,code=403)
    ask(path)
    print('P1-FIX-30 OK physical total, task filters, provenance, graph root and denied guest')
