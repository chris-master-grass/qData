"""End-to-end checks using the release stack's disposable database and loopback SSE endpoint."""
import json
import secrets
from pathlib import Path
from acceptance import Endpoint
from migrations import require


def table(name,label,*fields):
    return dict(name=name,label=label,fields=[dict(name=n,label=l,type=t) for n,l,t in fields])


FACT=table('river_day','河道日测',('site','站码','text'),('network','测网','text'),
           ('day','监测日期','date'),('level','水位（米）','number'),('rain','降雨量（毫米）','number'))
SITES=table('river_site','测站',('site','站码','text'),('network','测网','text'),
            ('area','分区编码','text'),('warning','警戒水位','number'))
AREA=table('river_area','分区',('area','分区编码','text'),('name','行政区','region'))
DEF=dict(tables=[FACT,SITES,AREA],edges=[
    {'id':'site','from':'river_day','to':'river_site','keys':[dict(left=k,right=k) for k in ('site','network')]},
    {'id':'area','from':'river_site','to':'river_area','keys':[dict(left='area',right='area')]}])
FIELDS=['river_day.site','river_day.day','river_day.level','river_day.rain','river_site.warning','river_area.name']
WINDOW=dict(field='river_day.day',start='2026-01-01',end='2026-01-05')
AVG=dict(field='river_day.level',op='AVG')
TOTAL=dict(field='river_day.rain',op='SUM')
PLANS={
    '最大出库流量':dict(metrics=[dict(field='gate_flow.discharge',op='MAX')]),
    '各站平均水位前三名':dict(metrics=[AVG],groups=['river_day.site'],window=WINDOW,order='DESC',limit=3),
    '排除南桥站':dict(filters=[dict(field='river_day.site',op='NOT_IN',value=['南桥'])]),
    '与去年同期对比':dict(compare='YEAR'),
    '改为环比':dict(compare='PREVIOUS'),
    '每天的平均水位和总降雨趋势':dict(reset=True,metrics=[AVG,TOTAL],window=WINDOW,grain='DAY'),
    '分区降雨占比':dict(reset=True,metrics=[TOTAL],groups=['river_area.name'],share=True,window=WINDOW),
    '按区统计站数':dict(reset=True,metrics=[dict(field='river_day.site',op='DISTINCT')],groups=['river_area.name']),
    '超警戒天数':dict(reset=True,metrics=[dict(field='river_day.day',op='DISTINCT')],window=WINDOW,
                     filters=[dict(field='river_day.level',op='GT_FIELD',value='river_site.warning')]),
    '高于历史平均水位的记录数':dict(reset=True,metrics=[dict(field='river_day.level',op='COUNT')],
                     filters=[dict(field='river_day.level',op='ABOVE_AVG')]),
    '月平均水位':dict(reset=True,metrics=[AVG],window=WINDOW,grain='MONTH'),
    '最近30天水位':dict(reset=True,metrics=[AVG],window=dict(field='river_day.day',days=30),grain='DAY'),
    '越权':dict(metrics=[dict(field='river_day.network',op='COUNT')]),
    '任意SQL':dict(sql='SELECT 1'),'超限':dict(limit=501),'错误类型':dict(limit='1'),
    '错误排序':dict(order='DESC; DROP TABLE river_area'),'空计划':{}
}


class PlanEndpoint(Endpoint):
    def do_POST(self):
        messages=json.loads(self.rfile.read(int(self.headers['Content-Length'])))['messages']
        question=messages[-1]['content']
        system=messages[0]['content']
        if question=='最大出库流量':
            require('gate_flow.discharge' in system and 'river_day' not in system,'Separate source')
        else:
            require('river_day.network' not in system and 'river_day.level' in system,'Field projection')
        if question=='与去年同期对比':
            require('NOT_IN' in system and 'DESC' in system and '最大值' not in system,'Context projection')
        self.respond(json.dumps(PLANS[question],ensure_ascii=False))


def run(sql,stack,admin,guest,server,start,port,password,url):
    require(sql("SELECT COUNT(*) FROM ai_analysis_dataset")=='0','Expected initialized catalog')
    sql("""CREATE TABLE basin.river_day(site VARCHAR(12), network CHAR(2), day DATE, level DECIMAL(6,2), rain DECIMAL(6,2));
        CREATE TABLE basin.river_site(site VARCHAR(12), network CHAR(2), area CHAR(2), warning DECIMAL(6,2));
        CREATE TABLE basin.river_area(area CHAR(2), name VARCHAR(12));
        INSERT INTO basin.river_site VALUES ('南桥','01','01',8),('清港','01','02',7),('西山','01','01',6),('南桥','02','02',9);
        INSERT INTO basin.river_area VALUES ('01','江南区'),('02','北湖区');
        GRANT SELECT ON basin.river_day TO 'basin_scope'@'%';
        GRANT SELECT ON basin.river_area TO 'basin_scope'@'%';
        GRANT SELECT ON basin.river_site TO 'basin_scope'@'%';""")
    values=[]
    for site,base in [('南桥',6),('清港',5),('西山',4)]:
        for day,rain in enumerate([1,2,0,2,48],1):
            for year,offset in [(2025,-1),(2026,0)]:
                values.append(f"('{site}','01','{year}-01-0{day}',{base+offset+rain/16},{rain})")
    sql("INSERT INTO basin.river_day VALUES "+','.join(values))
    role=8740
    sql(f"""INSERT INTO system_role(role_id,role_name,role_key,role_sort,status,project_id)
        VALUES ({role},'河道监测分析员','river_analyst',10,'0',1);
        INSERT INTO system_user_role(user_id,role_id) VALUES(1,{role});""")
    for key,name,definition in [(87,'河道监测',DEF),(88,'测站名录',dict(tables=[SITES],edges=[]))]:
        sql(f"""INSERT INTO ai_analysis_dataset VALUES({key},1,7,'{name}','{json.dumps(definition,ensure_ascii=False)}',1);
            INSERT INTO ai_analysis_role VALUES({key},{role})""")
    restricted=dict(tables=[table('water_observation','值守观测',('duty_contact','值守联系方式','text'))],edges=[])
    sql(f"""INSERT INTO ai_analysis_dataset VALUES(89,1,7,'值守联络','{json.dumps(restricted,ensure_ascii=False)}',1);
        INSERT INTO ai_analysis_role VALUES(89,{role})""")
    gates=dict(tables=[table('gate_flow','出库流量',('discharge','出库流量（立方米每秒）','number'))],edges=[])
    sql(f"""CREATE DATABASE gate_ops;
        CREATE TABLE gate_ops.gate_flow(observed_at DATETIME PRIMARY KEY,discharge DECIMAL(8,2));
        INSERT INTO gate_ops.gate_flow VALUES ('2026-01-05 08:00:00',18.2),('2026-01-05 10:00:00',21.6);
        GRANT SELECT(discharge) ON gate_ops.gate_flow TO 'basin_scope'@'%';
        UPDATE da_datasource SET valid_flag=1,del_flag=0,datasource_name='枢纽调度' WHERE id=8;
        INSERT INTO da_datasource_project_rel(project_id,project_code,datasource_id,valid_flag)
          SELECT id,code,8,1 FROM att_project WHERE id=1 AND NOT EXISTS (
             SELECT 1 FROM da_datasource_project_rel WHERE project_id=1 AND datasource_id=8);
        UPDATE da_datasource_project_rel SET valid_flag=1 WHERE project_id=1 AND datasource_id=8;
        INSERT INTO ai_analysis_dataset VALUES(90,1,8,'枢纽调度','{json.dumps(gates,ensure_ascii=False)}',1);
        INSERT INTO ai_analysis_role VALUES(90,{role})""")
    server.RequestHandlerClass=PlanEndpoint
    start('ai',QDATA_AI_APPROVED_URL=url,QDATA_AI_MODEL_ID='76',QDATA_AI_CATALOG_ENABLED='true',
          QDATA_AI_SOURCE_8_USER='basin_scope',QDATA_AI_SOURCE_8_PASSWORD=password,
          QDATA_AI_SOURCE_8_URL=f'jdbc:mysql://127.0.0.1:{port}/gate_ops?useSSL=false&allowPublicKeyRetrieval=true',
          QDATA_AI_SOURCE_7_USER='basin_scope',QDATA_AI_SOURCE_7_PASSWORD=password,
          QDATA_AI_SOURCE_7_URL=f'jdbc:mysql://127.0.0.1:{port}/basin?useSSL=false&allowPublicKeyRetrieval=true')

    def call(path,body=None,user=admin,project=1,**opts):
        return stack.request('/chat/'+path,user,body,stack.ai,project=project,**opts)

    def create(fields=FIELDS,joins=('site','area'),dataset='87'):
        return call('conversation',dict(datasourceId=7,factTableName='river_day',
            associations=json.dumps(dict(datasetId=dataset,fields=fields,joins=joins))))

    require([d['id'] for d in call('conversation/catalog')['data']]==['87','88','90'],'Dataset list')
    require(not call('conversation/catalog',user=guest).get('data') and not call('conversation/catalog',project=2).get('data'),'Isolation')
    for bad in [create(fields=['river_day.secret']),create(dataset='88'),create(joins=['area']),create(joins=['site','site'])]:
        require(bad.get('code')!=200,'Bad scope accepted')
    cid=create()['data']['id']

    def ask(question,ok=True,context=True):
        req=dict(conversationId=cid,modelId=76,projectId=1,requestId=secrets.token_hex(16),contextFlag=context,
                 replyType='2',content=json.dumps(dict(msg=question),ensure_ascii=False))
        raw=call('message/send-stream',req,raw=True,stream=True).decode()
        if not ok:
            require('查询未完成' in raw and 'detailData' not in raw,'Rejection '+question)
            return
        events=[json.loads(line[5:]) for line in raw.splitlines() if line.startswith('data:')]
        require(len(events)>2 and events[-1]['code']==200,'Answer '+question+' '+raw[-160:])
        require(sum(bool(e['data'].get('stage')) for e in events)==2,'Progress')
        answer=events[-1]['data']['receive']
        return json.loads(answer['content']),answer['id']

    def overview():
        return call('conversation/manage')['data']
    def manage(edit,ok=True):
        reply=call('conversation/manage',edit)
        require((reply['code']==200)==ok,'Unexpected catalog update '+str(reply['code']))
        return reply.get('data')
    require(not call('conversation/manage',user=guest).get('data')
            and not call('conversation/manage',project=2).get('data'),'Management authorization')
    options=overview()
    require(any(str(o['id'])==str(role) for o in options['roles']),'Missing project role')
    visible=call('conversation/manage/7/columns')['data']
    require(visible['river_day']['level']=='number' and 'duty_contact' not in visible.get('water_observation',{}),
            'Reader field discovery or classification')
    draft=dict(name='青溪水位预警分析',source='7',enabled=False,roles=[str(role)],definition=DEF)
    manage(dict(draft,roles=['888888']),False)
    manage(dict(draft,definition=restricted),False)
    manage(dict(draft,definition=dict(DEF,edges=[dict(DEF['edges'][0],keys=[dict(left='site',right='absent')])])),False)
    key=manage(draft)
    def record():
        return next(r for r in overview()['datasets'] if str(r['id'])==str(key))
    require(create(dataset=key)['code']!=200,'Draft available')
    original=record()
    manage(dict(original,enabled=True))
    manage(original,False)
    test_id=create(dataset=key)['data']['id']
    require(any(str(t['id'])==str(test_id) for t in call('conversation/myList')['data']),'New grant')
    item=record()
    item['definition']['tables'][0]['fields'].pop()
    manage(item)
    require(create(dataset=key)['code']!=200 and not any(str(t['id'])==str(test_id)
            for t in call('conversation/myList')['data']),'Revoked field or stale history')
    require(call('conversation/manage/'+str(key)+'/disable',{},method='POST')['code']==200 and not record()['enabled'],'Disable')
    print('P1-FIX-33 OK project admin, field discovery, roles, composite joins, draft, edit, conflict, revocation and disable')

    river=cid
    cid=call('conversation',dict(datasourceId=8,factTableName='gate_flow',
            associations=json.dumps(dict(datasetId='90',fields=['gate_flow.discharge'],joins=[]))))['data']['id']
    require(ask('最大出库流量')[0]['detailData']['list'][0]['m0']==21.6,'Source routing')
    sql("UPDATE da_datasource_project_rel SET valid_flag=0 WHERE project_id=1 AND datasource_id=8")
    ask('最大出库流量',False)
    cid=river
    print("P1-FIX-13 OK project, role, two database sources, dataset, D6 and field selection")
    first,mid=ask('各站平均水位前三名')
    require(first['detailData']['list'][0]['g0']=='南桥' and 'LIMIT 4' in first['sql'],'Ranking')
    for question in ['越权','任意SQL','超限','错误类型','错误排序','空计划']: ask(question,False)
    require(ask('月平均水位')[0]['chatData']['xAxisData']==['2026-01'],'Month')
    require('days' not in ask('最近30天水位')[0]['plan'],'Fixed rolling window')
    require(ask('高于历史平均水位的记录数')[0]['detailData']['list'][0]['m0']>0,'Historic mean')
    print('P1-FIX-14 OK date windows, aggregation, typed rejection and SQL')
    require(first['sql'].count('LEFT JOIN')==2 and 'network' in first['sql'],'Composite join')
    sql("INSERT INTO basin.river_area VALUES ('01','重复登记')")
    ask('按区统计站数',False)
    sql("DELETE FROM basin.river_area WHERE name='重复登记'")
    print('P1-FIX-15 OK composite and chained joins, duplicate dimension denied')
    trend=ask('每天的平均水位和总降雨趋势')[0]
    require(trend['dataType']==2 and all(k in trend['msg'] for k in ('最大值','最小值','异常点','相关系数','上升')),'Insights')
    for text,chart in [('分区降雨占比',3),('按区统计站数',5),('超警戒天数',4)]:
        result=ask(text)[0]
        require(result['dataType']==chart,text)
    require(result['detailData']['list']==[{'m0':1}],'Warning days')
    print('P1-FIX-16 OK line, pie, region, KPI and numerical insights')
    ask('各站平均水位前三名',context=False)
    ask('排除南桥站')
    comparison=ask('与去年同期对比')[0]
    require([x['g0'] for x in comparison['detailData']['list']]==['清港','西山'] and
            '去年同期' in comparison['msg'] and '?' in comparison['sql'],'Follow-up')
    require('没有可比基期' in ask('改为环比')[0]['msg'],'No baseline')
    ask('改为环比',False,False)
    print('P1-FIX-17 OK context, exclusions, previous period, prior year and reset')
    sql('''INSERT INTO basin.river_day VALUES
        ('南桥','01','2023-02-28',4.30,7),('南桥','01','2024-02-28',4.42,5),
        ('南桥','01','2024-02-29',4.48,9),('南桥','01','2025-01-28',4.30,1),
        ('南桥','01','2025-01-29',4.40,2),('南桥','01','2025-01-30',4.52,4),
        ('南桥','01','2025-01-31',4.65,8),('南桥','01','2025-02-28',4.54,3),
        ('南桥','01','2025-03-28',4.43,6),('南桥','01','2025-03-31',4.31,0)''')
    for question,start_day,end_day,compare,expected in [
        ('二月逐日降雨环比','2025-02-01','2025-02-28','PREVIOUS',{'2025-02-28':1}),
        ('三月逐日降雨环比','2025-03-01','2025-03-31','PREVIOUS',{'2025-03-28':3,'2025-03-31':None}),
        ('二月逐日降雨同比','2025-02-01','2025-02-28','YEAR',{'2025-02-28':5}),
        ('闰年逐日降雨同比','2024-02-28','2024-02-29','YEAR',{'2024-02-28':7,'2024-02-29':None}),
        ('近两日降雨环比','2025-01-30','2025-01-31','PREVIOUS',{'2025-01-30':1,'2025-01-31':2})]:
        PLANS[question]=dict(reset=True,metrics=[TOTAL],window=dict(WINDOW,start=start_day,end=end_day),
                             grain='DAY',compare=compare)
        result=ask(question,context=False)[0]['detailData']['list']
        require({r['g0']:r.get('p0') for r in result}==expected,question+' '+str(result))
    print('P1-FIX-24 OK 28/31-day months, leap day in both directions, rolling period')
    def search(term,**kwargs):
        from urllib.parse import quote
        return call('conversation/search?keyword='+quote(term),**kwargs).get('data') or []
    warning=dict(field='river_day.level',op='GT_FIELD',value='river_site.warning')
    PLANS['超警戒原始记录']=dict(reset=True,detail=['river_day.day','river_day.site','river_day.level'],
                         filters=[warning],window=WINDOW,order='DESC',by=0,limit=2)
    details,raw_id=ask('超警戒原始记录')
    require(details['rawDetail'] and details['truncated'] and len(details['detailData']['list'])==2,'Raw details')
    require(call(f'message/exportDetailData?conversationId={cid}&messageId={raw_id}',raw=True).startswith(b'PK'),'Raw export')
    counter=dict(op='COUNT',field='river_day.level')
    PLANS['超警戒比例']=dict(reset=True,window=WINDOW,metrics=[
        dict(op='RATIO',left=dict(counter,when=warning),right=counter,percent=True)])
    require(float(ask('超警戒比例')[0]['detailData']['list'][0]['m0'])==20,'Conditional percentage')
    PLANS['每日各站平均水位']=dict(reset=True,window=dict(WINDOW,end='2026-01-06'),metrics=[AVG],
                                  grain='DAY',groups=['river_day.site'])
    series,series_id=ask('每日各站平均水位')
    chart=series['chatData']
    require(series['dataType']==2 and len(chart['titles'])==3 and len(chart['xAxisData'])==6
            and all(line[-1] is None for line in chart['yAxisDataArr']),'Pivot or missing-day gap')
    require(search('超警戒原始')[0]['kind']=='问题' and str(search('时段留空')[0]['messageId'])==str(series_id)
            and not search('时段留空',user=guest) and not search('时段留空',project=2) and not search('DATE_FORMAT'),
            'Question, summary, message target or search isolation')
    print('P1-FIX-34/35 OK detail export, conditional 20%, station series, missing dates and scoped search')
    query=f'?conversationId={cid}&messageId={mid}'
    def allowed(): return call('message/verify'+query).get('data') is True
    def export(): return call('message/exportDetailData'+query,raw=True).startswith(b'PK')
    require(allowed() and export(),'Authorized download')
    require(not call('message/verify'+query,user=guest).get('data'),'Guest download')
    sql("""INSERT INTO da_asset(id,name,cat_code,datasource_id,table_name,table_comment,data_count,field_count,
         status,valid_flag,del_flag,source,type,create_type,table_type,table_id)
         VALUES(87,'青溪河道日测','A04A03',7,'river_day','河道日测',40,5,2,1,0,3,1,2,1,NULL);
         INSERT INTO da_asset_column(asset_id,column_name,column_type,sensitive_level_id,valid_flag,del_flag)
         VALUES(87,'RAIN','DECIMAL',3,1,0)""")
    require(not allowed() and not export(),'Level-only classification ignored')
    sql("""INSERT INTO mc_table(task_id,datasource_id,table_name,db_name,schema_name)
           VALUES(75,7,'river_day','reservoir','reservoir');
           UPDATE da_asset SET table_id=LAST_INSERT_ID() WHERE id=87""")
    linked=sql("SELECT table_id FROM da_asset WHERE id=87")
    try:
        require(allowed() and export(),'Unrelated database blocked approved query')
        sql("UPDATE mc_table SET db_name='basin',schema_name='basin' WHERE id="+linked)
        require(not allowed() and not export(),'Reader database restrictions ignored')
    finally:
        sql("UPDATE da_asset SET table_id=NULL WHERE id=87; DELETE FROM mc_table WHERE id="+linked)
    print('P1-FIX-46 OK analysis and export follow the reader database and current field scope')
    require(not call(f'message/list-by-conversation-id?conversationId={cid}').get('data'),'Classified history')
    require([d['id'] for d in call('conversation/catalog')['data']]==['88'],'Classified dataset listed')
    ask('各站平均水位前三名',False)
    sql("UPDATE da_asset_column SET sensitive_level_id=NULL WHERE asset_id=87")
    require(allowed() and export(),'Classification not restored')
    print('P1-FIX-26 OK dynamic list, history, question, download and recovery')
    sql("DELETE FROM ai_analysis_role WHERE dataset_id=87")
    require(not search('时段留空') and not search('超警戒原始'),'Revoked search results')
    require(not allowed() and not export() and not call('conversation/myList').get('data'),'Revoked role')
    require(not call(f'message/list-by-conversation-id?conversationId={cid}').get('data'),'History denied')
    ask('各站平均水位前三名',False)
    sql(f'INSERT INTO ai_analysis_role VALUES(87,{role})')
    require(allowed(),'Restored grant')
    sql(f"UPDATE system_role SET status='1' WHERE role_id={role}")
    require(not allowed(),'Platform role disabled')
    sql(f"UPDATE system_role SET status='0' WHERE role_id={role}")
    require(allowed(),'Restored platform role')
    sql("UPDATE ai_analysis_dataset SET definition=JSON_REMOVE(definition,'$.tables[0].fields[4]') WHERE id=87")
    require(not allowed() and not export(),'Column revoked')
    require(not search('时段留空'),'Stale summary after dataset edit')
    sql(f"UPDATE ai_analysis_dataset SET definition='{json.dumps(DEF,ensure_ascii=False)}' WHERE id=87")
    require(allowed() and search('时段留空'),'Restore original history grant')
    print('P1-FIX-18 OK history, result verification and Excel after revocation')
