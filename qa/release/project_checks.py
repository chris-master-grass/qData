"""Run only on the newly restored disposable copy managed by live.py."""
import json
import os
import secrets
import subprocess
import threading
import time
from http.server import HTTPServer

from acceptance import Endpoint
from final_checks import check_grades
from fixtures import seed_asset_tables
from migrations import require
import project_data


class Plan(Endpoint):
    def do_POST(self):
        messages=json.loads(self.rfile.read(int(self.headers['Content-Length'])))['messages']
        require('hyd_water_level.water_level_m' in messages[0]['content'],'Missing scoped fields')
        self.respond(json.dumps(dict(metrics=[dict(field='hyd_water_level.water_level_m',op='AVG')],
            window=dict(field='hyd_water_level.obs_date',start='2025-06-01',end='2025-06-01'))))


def seed(sql,encrypt,port,dm_env,reader):
    # All accounts, memberships, decisions and calls in this module are scoped to the disposable copy.
    require(sql('SELECT @@global.log_bin')=='0' and int(port)>13306,'Not the disposable copy')
    secret=os.environ['QA_CLIENT_SECRET']
    sql(f"""DELETE FROM att_project_user_rel WHERE user_id=2;
        DELETE FROM system_role_menu WHERE role_id=7;
        INSERT INTO att_project_user_rel(project_id,user_id,valid_flag,del_flag) VALUES (1,1,1,0);
        INSERT INTO att_client(id,name,secret,valid_flag,del_flag) VALUES (7801,'水文业务联合对账','{secret}',1,0);
        INSERT INTO att_client_api_rel(client_id,api_id,pv_flag,status,valid_flag,del_flag)
          SELECT 7801,id,1,1,1,0 FROM ds_api WHERE id IN (9,10,11);
        UPDATE da_datasource SET ip='127.0.0.1',port={int(port)},
            datasource_config=JSON_OBJECT('dbname','hydrology','username','qdata_hydro_read','password','{encrypt(reader)}')
            WHERE id=7;
        UPDATE da_datasource SET port={int(dm_env['PEER_DM_PORT'])} WHERE id IN (1,2,4);
        UPDATE da_datasource SET ip='127.0.0.1',port={int(dm_env['PEER_DM_PORT'])},
            datasource_config=JSON_OBJECT('dbname',IF(id=3,'DWS','WATER_TP'),'username',IF(id=3,'DWS','WATER_TP'),
                'password','{encrypt(dm_env['REPORT_PASSWORD'])}') WHERE id IN (3,8)""")
    project_data.references(sql)
    project_data.catalog(sql,reader)
    project_data.catalog(sql,reader)
    sql("INSERT INTO system_user_role(user_id,role_id) VALUES(1,3901)")


def start_ai(sql,start,encrypt,port,reader):
    server=HTTPServer(('127.0.0.1',0),Plan)
    threading.Thread(target=server.serve_forever,daemon=True).start()
    url=f'http://127.0.0.1:{server.server_port}'
    sql(f"""INSERT INTO ai_model(id,name,platform,api_url,api_key,sort_order,valid_flag,del_flag)
        VALUES(76,'水文分析验收','OpenAI','{url}','{encrypt(secrets.token_hex(18))}',1,1,0)""")
    start('ai',QDATA_AI_APPROVED_URL=url,QDATA_AI_MODEL_ID='76',**project_data.ai_env(port,reader))
    return server


FIELDS={
    9:('WATER_TP','STATION','STATION_ID STATION_CODE STATION_NAME BASIN_CODE RIVER_NAME'),
    10:('DWS','DWS_WATER_LEVEL_DAILY_AGG','STAT_DATE STATION_CODE AVG_LEVEL P95_LEVEL MAX_LEVEL MIN_LEVEL'),
    11:('hydrology','hyd_water_level','station_code stat_date avg_water_level')
}


class Api:
    def __init__(self,stack,admin,guest,key):
        self.stack,self.admin,self.guest=stack,admin,guest
        self.key=key
        self.prefix='/ds/api/'+str(key)
        self.data=self.call(self.prefix)
        self.path='/services/'+self.data['apiVersion']+self.data['apiUrl']

    def call(self,path,body=None,user=None,ok=True):
        response=self.stack.request(path,user or self.admin,body)
        require((response.get('code')==200)==ok,path+' '+str(response.get('code'))+' '+str(response.get('msg',''))[:100])
        return response.get('data')

    def review(self):
        info=self.call(self.prefix+'/review')
        schema,table,fields=FIELDS[self.key]
        expected={field:dict(schema=schema,table=table,column={'stat_date':'obs_date',
                  'avg_water_level':'water_level_m'}.get(field,field)) for field in fields.split()}
        require(info['origins']==expected,'Unexpected field lineage')
        if info['status']=='1':
            self.call('/ds/api/cancel/'+str(self.key))
            info=self.call(self.prefix+'/review')
        release='/ds/api/release/'+str(self.key)
        self.call(release,ok=False)
        mapping=[dict(alias=k,decision='PUBLIC',**v) for k,v in expected.items()]
        self.call(self.prefix+'/mapping',dict(revision=info['revision'],mapping=mapping,submit=True))
        info=self.call(self.prefix+'/review')
        body=dict(revision=info['revision'],approve=True)
        self.call(self.prefix+'/decision',body,self.guest,False)
        self.call(self.prefix+'/decision',body)
        self.call(release)
        history=self.call(self.prefix+'/review')['history']
        require([x['action'] for x in history[:2]]==['APPROVED','SUBMITTED'],'Approval event missing')
        self.data=self.call(self.prefix)
        print('FIX-47 approved and published in copy',self.key,len(expected),'fields')

    def formal(self,client,params,ok=True):
        reply=self.stack.request(self.path+'?client_token='+client,body=params)
        require((reply.get('code')==200)==ok,'OAuth call '+str(self.key)+' '+str(reply.get('code')))
        return reply.get('data')

    def compare(self,client,**params):
        draft=dict({k:self.data[k] for k in ('id','name','apiVersion','apiUrl','reqMethod','apiServiceType','resDataType')},
                   executeConfig=json.loads(self.data['configJson']),
                   reqParamsList=json.loads(self.data['reqParams']),resParamsList=json.loads(self.data['resParams']),
                   params=params)
        debug=self.call('/ds/api/serviceTesting',draft)
        result=self.formal(client,params)
        require(result==debug,'Debug and OAuth differ for '+str(self.key))
        return result


def expected_rows(folder):
    # Same length-prefixed strings as ProjectWater.capture. No station data in the test report.
    expected={}
    with (folder/'water.bin').open('rb') as source:
        def cell():
            marker=source.read(1)
            require(marker in (b'\0',b'\1'),'Truncated source')
            if marker==b'\0': return None
            size=int.from_bytes(source.read(2),'big')
            return source.read(size).decode()
        for key,total in [(9,504),(10,500)]:
            columns=FIELDS[key][2].split()
            columns.insert(1 if key==10 else len(columns),'_excluded')
            rows=[]
            for _ in range(total):
                row={k:cell() for k in columns}
                row.pop('_excluded')
                if key==9: row['STATION_ID']=int(row['STATION_ID'])
                rows.append(row)
            expected[key]=rows
        require(not source.read(1),'Trailing source data')
    return expected


def compare_water(sql,stack,apis,folder):
    client=stack.client()
    expected=expected_rows(folder)
    def ordered(rows):
        return sorted(rows,key=lambda r:(r['STATION_CODE'],r.get('STAT_DATE','')))
    for key,pages in [(9,6),(10,5)]:
        api=apis[key]
        received=[]
        for page in range(1,pages+2):
            data=api.compare(client,pageNum=page,pageSize=100)
            require(data['total']==len(expected[key]),'Water count '+str(key))
            require(len(data['data'])==min(100,max(0,data['total']-100*(page-1))),'Water page size')
            received.extend(data['data'])
        require(ordered(received)==ordered(expected[key]),'Value mismatch for API '+str(key))
        exact=dict(STATION_CODE='ST0060')
        if key==10: exact.update(STAT_DATE='2026-11-16')
        selected=api.compare(client,**exact)
        require(selected['total']==1 and selected['data']==[r for r in received if all(r[k]==v for k,v in exact.items())],
                'Exact water lookup')
        require(api.compare(client,STATION_CODE='QX-NOTFOUND')['total']==0,'Missing station')
        print('FIX-47 API',key,'matched',len(received),'rows across',pages,'pages plus empty, exact and missing')
    for page,size in [(1,20),(2,20),(25,20),(26,0)]:
        result=apis[10].compare(client,pageNum=page,pageSize=20)
        require(result['data']==expected[10][(page-1)*20:(page-1)*20+size],'Daily page order')
    require(sql("SELECT MAX(obs_date) FROM hydrology.hyd_water_level")=='2025-06-01','Unexpected observation date')
    require(apis[11].compare(client,station_code='ST0060')==[],'Expected empty current window')
    # Exercise both edges without changing the source, its dates or the API definition.
    require(sql("SELECT COUNT(*) FROM hydrology.hyd_water_level WHERE station_code='QX091'")=='0','Station collision')
    sql("""INSERT INTO hydrology.hyd_water_level(station_code,obs_date,water_level_m) VALUES
        ('QX091',CURDATE()-INTERVAL 30 DAY,5.9),('QX091',CURDATE()-INTERVAL 29 DAY,4.6),
        ('QX091',CURDATE()-INTERVAL 29 DAY,4.8),('QX091',CURDATE(),4.85),('QX091',CURDATE()+INTERVAL 1 DAY,5.2)""")
    try:
        result=apis[11].compare(client,station_code='QX091')
        require([row['avg_water_level'] for row in result]==[4.7,4.85] and
                [row['stat_date'] for row in result]==sql("SELECT CURDATE()-INTERVAL 29 DAY UNION ALL SELECT CURDATE()").splitlines(),
                '30-day boundary or average')
    finally:
        sql("DELETE FROM hydrology.hyd_water_level WHERE station_code='QX091'")
    require(apis[11].compare(client,station_code='QX091')==[],'Water copy cleanup')
    print('FIX-47 API 11 current window empty; dates -30/-29/0/+1 and averages 4.70/4.85 verified')


def analysis(sql,stack,admin,guest):
    def call(path,body=None,user=admin,project=1,**options):
        return stack.request('/chat/'+path,user,body,stack.ai,project=project,**options)
    require([d['id'] for d in call('conversation/catalog')['data']]==['3901'],'Water dataset')
    require(not call('conversation/catalog',user=guest).get('data') and
            not call('conversation/catalog',project=2).get('data'),'Dataset scope')
    selection=dict(datasetId='3901',fields=['hyd_water_level.water_level_m','hyd_water_level.obs_date',
                                          'hyd_station.river_name'],joins=['station'])
    conversation=call('conversation',dict(datasourceId=7,factTableName='hyd_water_level',
                                          associations=json.dumps(selection)))
    req=dict(conversationId=conversation['data']['id'],modelId=76,projectId=1,requestId=secrets.token_hex(16),
             contextFlag=False,replyType='2',content=json.dumps(dict(msg='2025年6月1日的平均水位是多少？'),ensure_ascii=False))
    raw=call('message/send-stream',req,raw=True,stream=True).decode()
    events=[json.loads(line[5:]) for line in raw.splitlines() if line.startswith('data:')]
    require(len(events)>2 and events[-1]['code']==200,'Scoped question')
    answer=json.loads(events[-1]['data']['receive']['content'])
    actual=answer['detailData']['list'][0]['m0']
    expected=sql("SELECT AVG(water_level_m) FROM hydrology.hyd_water_level WHERE obs_date='2025-06-01'")
    require(abs(float(actual)-float(expected))<0.0001,'Wrong water average')
    print('FIX-39 D5 project, role, deny guest, catalog join and source average OK',actual)


def quality(sql,stack,admin,encrypt):
    # The quality reader needs reference views and the inspected columns, separate from the AI reader.
    secret=secrets.token_hex(20)
    sql(f"""CREATE USER 'water_check'@'%' IDENTIFIED BY '{secret}';
        GRANT SELECT ON hydrology.hyd_water_level TO 'water_check'@'%';
        GRANT SELECT(station_code,status) ON hydrology.hyd_station TO 'water_check'@'%';
        GRANT SELECT ON hydrology.dq_water_daily TO 'water_check'@'%';
        GRANT SELECT ON hydrology.dq_station_registry TO 'water_check'@'%';
        INSERT INTO da_datasource(id,datasource_name,datasource_type,ip,port,datasource_config)
          SELECT 3901,'水文稽查只读连接',datasource_type,ip,port,
            JSON_OBJECT('dbname','hydrology','username','water_check','password','{encrypt(secret)}')
          FROM da_datasource WHERE id=7;
        INSERT INTO dpp_quality_task(id,task_name,cat_code,status,priority,worker_group)
          VALUES(3901,'测站启用状态和观测水位复核','A01',1,'medium','default');
        INSERT INTO dpp_quality_task_obj(id,task_id,name,datasource_id,table_name)
          VALUES(3901,3901,'水资源测站',8,'STATION'),(3902,3901,'水文水位观测',3901,'hyd_water_level')""")
    for key,table,code,column,config in [
            (3901,'STATION',112,'STATION_CODE',{}),
            (3902,'hyd_water_level',403,'station_code,obs_date,water_level_m',dict(threshold='0.01'))]:
        sql(f"""INSERT INTO dpp_quality_task_evaluate(id,task_id,name,rule_code,rule_name,warning_level,dimension_type,
                status,obj_id,obj_name,table_name,eva_column,rule,rule_type,valid_flag,del_flag)
            SELECT {key},3901,name,code,name,1,quality_dim,1,{key},'{table}','{table}','{column}',
               '{json.dumps(config)}',strategy_key,1,0 FROM att_audit_rule WHERE code='{code}' AND del_flag=0""")
    report_quality(sql,stack,admin)


def report_quality(sql,stack,admin):
    before=int(sql("SELECT COALESCE(MAX(id),0) FROM dpp_quality_log WHERE quality_id=3901"))
    response=stack.request('/quality/qualityTaskExecutor/runExecuteTask/3901',port=stack.main+3,method='PUT')
    require(response['code']==200,'Quality run failed')
    for _ in range(120):
        report=sql(f"""SELECT id FROM dpp_quality_log WHERE quality_id=3901 AND id>{before}
            AND success_flag IN ('0','1') AND end_time IS NOT NULL ORDER BY id DESC LIMIT 1""")
        if report: break
        time.sleep(.5)
    else: raise TimeoutError('Quality report')
    require(sql('SELECT success_flag FROM dpp_quality_log WHERE id='+report)=='0','Quality executor failed')
    records=stack.request('/dpp/evaluateLog/statisticsEvaluateTable/'+report,admin)['data']
    totals={str(row['ruleCode']):(int(row['total']),int(row['problemTotal'])) for row in records}
    require(totals=={'112':(504,251),'403':(999,0)},'Dual quality totals '+str(totals))
    key=next(str(row['id']) for row in records if str(row['ruleCode'])=='112')
    issues=stack.request('/dpp/evaluateLog/pageErrorData?reportId='+key+'&pageNum=1&pageSize=10',admin)['data']
    require(int(issues['totalElements'])==251 and all(r['reasonCode']=='INVALID_REFERENCE' for r in issues['content']),
            'DM8 master diagnostics')
    print('FIX-39 D3 DM8 251/504 inactive, MySQL 999/999 daily matches, Mongo reasons OK')


def audit(sql,stack,apis,admin):
    token=stack.client()
    for key,api in apis.items():
        rid=int(sql(f"SELECT id FROM att_client_api_rel WHERE client_id=7801 AND api_id={key}"))
        for status in ('0','1'):
            reply=stack.request('/att/clientApiRel',admin,dict(id=rid,clientId=7801,apiId=key,pvFlag='1',
                                status=status),method='PUT')
            require(reply['code']==200,'Authorization change')
            params={'station_code' if key==11 else 'STATION_CODE':'ST0060'}
            response=stack.request(api.path+'?client_token='+token,body=params)
            require(response['code']==(403 if status=='0' else 200),'Revocation or restoration')
    for _ in range(40):
        if sql("""SELECT COUNT(DISTINCT l.api_id) FROM ds_api_log l JOIN ds_output_review r ON r.api_id=l.api_id
                AND BINARY r.policy_version=BINARY l.policy_version WHERE l.caller_id='7801' AND l.status='1'
                AND l.request_id IS NOT NULL AND COALESCE(l.caller_params,'') NOT LIKE '%ST0060%'""")=='3': break
        time.sleep(.25)
    else: raise TimeoutError('Audit missing')
    print('FIX-47 three application revocations, restorations, request IDs and policy versions OK')


def protected_assets(sql,stack,admin,guest,port,encrypt):
    # The DM8 snapshot only covers WATER_TP and DWS. Supply separate ODS and DWD tables
    # after the physical-inventory check so a dead connection cannot pass for a policy denial.
    secret=secrets.token_hex(20)
    sql(f"""CREATE DATABASE basin CHARACTER SET utf8mb4;
        CREATE USER 'asset_read'@'%' IDENTIFIED BY '{secret}';
        GRANT SELECT ON basin.* TO 'asset_read'@'%';
        UPDATE da_datasource SET datasource_type='MySql',ip='127.0.0.1',port={int(port)},
          datasource_config=JSON_OBJECT('dbname','basin','username','asset_read','password','{encrypt(secret)}')
          WHERE id IN (1,2)""")
    seed_asset_tables(sql,{1,3,4,15,16,18})
    for key in (15,18):
        body=dict(id=key,pageNum=1,pageSize=10,filter='',orderBy=[])
        reply=stack.request('/da/asset/preview',admin,body)
        require(reply['code']==200 and len(reply['data']['tableData'])==10,'Missing control asset '+str(key))
    check_grades(stack,sql,admin,guest,None)


def accept(sql,stack,start,encrypt,port,dm_env,reader,folder):
    seed(sql,encrypt,port,dm_env,reader)
    start('main')
    admin,guest=stack.roles()
    totals=stack.request('/system/dashboard/overview?projectId=1&projectCode=152317790975712',admin)['data']['totals']
    require([totals[k]['data']['total'] for k in ('integration','development','job','asset','api')]==[14,2,2,14,3],
            'Dashboard totals')
    require(sql("""SELECT COUNT(*),COUNT(DISTINCT UPPER(db_name),UPPER(COALESCE(NULLIF(schema_name,''),db_name)),
        UPPER(table_name)) FROM mc_table WHERE del_flag=0 AND task_id BETWEEN 1 AND 5""").split()==['41','30'],
        'Metadata scope')
    path='/mc/table/list?pageNum=1&pageSize=100'
    raw=stack.request(path,admin)['data']
    merged=stack.request(path+'&physical=true',admin)['data']
    require(raw['total']==41 and merged['total']==30 and sum(r['sourceCount'] for r in merged['rows'])==41,
            'Physical inventory API totals '+str((raw['total'],merged['total'])))
    protected_assets(sql,stack,admin,guest,port,encrypt)
    print('FIX-40 D1 five totals, D2 41 source entries and 30 physical tables, D6 13 bindings OK')
    start('quality')
    quality(sql,stack,admin,encrypt)
    server=start_ai(sql,start,encrypt,port,reader)
    try:
        analysis(sql,stack,admin,guest)
        apis={key:Api(stack,admin,guest,key) for key in FIELDS}
        for api in apis.values():
            api.review()
        compare_water(sql,stack,apis,folder)
        subprocess.run(['node','qa/release/browser/project.mjs'],check=True,text=True,
                       input=json.dumps(dict(main=stack.main,ai=stack.ai,admin=admin)))
        audit(sql,stack,apis,admin)
    finally:
        server.shutdown()
        server.server_close()
    print('FIX-40 project copy six-module acceptance passed')
