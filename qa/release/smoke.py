"""Read-only application assertions for the disposable fixtures. Only OAuth and login create sessions."""
import io
import json
import os
import secrets
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from migrations import require

class Stack:
    def __init__(self, main, ai):
        self.main,self.ai=main,ai
        self.http=urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def request(self,path,user=None,body=None,port=None,method=None,raw=False,stream=False,project=None):
        headers={'Content-Type':'application/json','Accept-Language':'zh-CN'}
        if user: headers['Authorization']='Bearer '+user
        if stream: headers.update({'X-QData-Project':'1','Accept':'text/event-stream'})
        if project is not None: headers['X-QData-Project']=str(project)
        if isinstance(body,bytes): headers['Content-Type']='application/x-www-form-urlencoded'
        elif body is not None: body=json.dumps(body).encode()
        req=urllib.request.Request(f'http://127.0.0.1:{port or self.main}'+path,
                                   headers=headers,data=body,method=method)
        try: response=self.http.open(req,timeout=35)
        except urllib.error.HTTPError as exc: response=exc
        with response: data=response.read()
        if raw: return data
        return json.loads(data)

    def login(self,name):
        return self.request('/login',body=dict(username=name,password=os.environ['QA_LOGIN'],code='',uuid=''))['token']

    def client(self):
        params=dict(grant_type='client_credentials',client_id='7801',client_secret=os.environ['QA_CLIENT_SECRET'])
        result=self.request('/oauth2/client_token',body=urllib.parse.urlencode(params).encode())
        return urllib.parse.quote(result['client_token'],safe='')

    def roles(self):
        admin,guest=self.login('admin'),self.login('qData')
        for token,role,code,state in [(admin,'admin',200,'ok'),(guest,'guest',403,'denied')]:
            require(role in self.request('/getInfo',token)['roles'],'Role mismatch')
            totals=self.request('/system/dashboard/overview?projectId=1&projectCode=152317790975712',token)['data']['totals']
            require(len(totals)==5 and all(v['state']==state for v in totals.values()),'Dashboard scope')
            for path in ('mc/table','dpp/qualityTask','ds/api','da/asset'):
                require(self.request('/'+path+'/list?pageNum=1&pageSize=2',token)['code']==code,path+' role mismatch')
        print('D1 and role switching OK, five metric states and four list permissions')
        return admin,guest

    def metadata(self,token,table,first,second):
        path=f'/mc/mcTableLog/compare?tableId={table}&baseLogId={first}&targetLogId={second}'
        changes=self.request(path,token)['data']['changes']
        require(any(x['field']=='duty_contact' and x['kind']=='ADD' for x in changes),'Column diff missing')
        print('D2 snapshot comparison OK')

    def quality(self,token):
        card=self.request('/dpp/qualityTask/getQualityTaskAsset?assetId=17',token)['data']
        log=self.request('/dpp/qualityLog/'+str(card['logId']),token)['data']
        require(card['score']==log['score']==90 and card['problemData']==1,'Quality result mismatch')
        details=self.request('/dpp/evaluateLog/list?taskLogId='+str(card['logId'])+'&pageNum=1&pageSize=10',token)['data']['rows']
        require(len(details)==4,'Unexpected rule count')
        count=0
        for detail in details:
            page=self.request('/dpp/evaluateLog/pageErrorData?reportId='+str(detail['id'])+'&pageNum=1&pageSize=10',token)
            count+=len(page['data']['content'])
        require(count==1,'MongoDB report mismatch')
        print('D3 asset and report 90, four checks, one MongoDB exception OK')

    def legacy(self,client):
        def post(key,**params):
            paths={9:'v1.0.0/api/water/stations',10:'2.0.0/api/water/level/station/daily/list',
                   11:'v3.0.0/api/water/level/latestMonth/agv/detail'}
            reply=self.request('/services/'+paths[key]+'?client_token='+client,body=params)
            require(reply['code']==200,'Legacy request failed '+str(key))
            return reply['data']
        require(post(9)['total']==100 and post(9,STATION_CODE='ST0060')['total']==1 and
                post(9,STATION_CODE='ST0999')['data']==[],'Station lookup')
        pages=[post(10,pageNum=i,pageSize=20) for i in (1,2,25,26)]
        require(all(p['total']==500 for p in pages) and [len(p['data']) for p in pages]==[20,20,20,0],
                'Daily report pagination')
        require(len({(r['STATION_CODE'],r['STAT_DATE']) for p in pages for r in p['data']})==60,'Duplicate page')
        require(post(10,STATION_CODE='ST0060',STAT_DATE='2026-11-16')['total']==1,'Daily filters')
        require([r['avg_water_level'] for r in post(11,station_code='ST0060')]==[3,3.25],'30-day boundaries')
        levels=self.request('/services/v1/api/water/daily?obs_date=2026-12-01&client_token='+client)
        require(levels.get('data')==[{'water_level_m':v} for v in (2,8,4)],'Water levels')
        print('D4 OAuth 9/10/11/13 OK, pages 20/20/20/0, 30-day averages 3 and 3.25')

    def contact(self,token,client):
        body=dict(id=76,pageNum=1,pageSize=10,filter='',orderBy=[])
        preview=self.request('/da/asset/preview',token,body)['data']['tableData']
        api=self.request('/services/v1/api/water/duty?obs_date=2026-12-01&client_token='+client)['data']
        for rows in (preview,api):
            require(len(rows)==3 and all(row.get('duty_contact')=='025-****0126' for row in rows),'Contact mask')
        export=self.request('/da/asset/preview/export',token,body,raw=True)
        with zipfile.ZipFile(io.BytesIO(export)) as book:
            data=b''.join(book.read(name) for name in book.namelist())
            require(b'duty_contact' in data and b'55580126' not in data and b'****' not in data,'Export mask')
        print('D6 preview and API masked, export withheld')

    def question(self,admin,guest):
        def send(token):
            body=dict(conversationId=76,modelId=76,projectId=1,requestId=secrets.token_hex(16),replyType='1',
                      content=json.dumps(dict(msg='2026-12-01 各站平均水位是多少？'),ensure_ascii=False))
            return self.request('/chat/message/send-stream',token,body,self.ai,raw=True,stream=True).decode()
        answer=send(admin)
        require('duty_contact' not in answer and '55580126' not in answer and 'A 站 3 米' in answer
                and 'B 站 8 米' in answer,'Question result')
        denied=send(guest)
        require('查询未完成' in denied and 'level_m' not in denied,'Guest question')
        print('D5 scoped SSE, station A 3 m, B 8 m, guest denied')

if __name__=='__main__':
    stack=Stack(int(os.environ['QA_MAIN_PORT']),int(os.environ['QA_AI_PORT']))
    admin,guest=stack.roles()
    stack.metadata(admin,*map(int,os.environ['QA_VERSIONS'].split(',')))
    stack.quality(admin)
    client=stack.client()
    stack.legacy(client)
    stack.contact(admin,client)
    stack.question(admin,guest)
