"""D0-04 checks on the temporary stack. No connection to the deployment database."""
import ipaddress
import json
import os
import re
import secrets
from pathlib import Path
from urllib.parse import urlsplit
from migrations import require


def approved_model():
    """Called only by an operator opting into the approved endpoint test."""
    url=os.environ.get('QDATA_AI_APPROVED_URL','')
    name=os.environ.get('QA_APPROVED_MODEL_NAME','')
    key_file=os.environ.get('QA_APPROVED_KEY_FILE','')
    addr=urlsplit(url)
    try: port=addr.port
    except ValueError: raise RuntimeError('Invalid approved model port') from None
    require(port!=0 and not addr.netloc.endswith(':') and addr.scheme=='https' and addr.hostname and not addr.username and not addr.password
            and not addr.query and not addr.fragment and addr.hostname.rstrip('.').lower()!='localhost'
            and re.fullmatch(r'https://[A-Za-z0-9.:-]+(?:/[A-Za-z0-9._/-]*)?',url)
            and all(part not in ('.','..') for part in addr.path.split('/')),
            'Provide the approved HTTPS base URL without credentials or query parameters')
    try: ip=ipaddress.ip_address(addr.hostname)
    except ValueError: ip=None
    require(ip is None or not (ip.is_loopback or ip.is_unspecified),'Loopback is not a deployment endpoint')
    require(re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._:/-]{0,126}',name),'Missing or invalid approved model name')
    require(Path(key_file).is_file() and Path(key_file).is_absolute(),'Missing approved model secret file')
    key=Path(key_file).read_text().strip()
    require(key and not any(c.isspace() for c in key),'Empty or invalid model secret')
    return url,name,key


def check_model(stack,sql,admin,guest,url):
    def listing(token,project,code,visible=False):
        response=stack.request('/model/list',token,port=stack.ai,project=project)
        require(response['code']==code,'Model list permission mismatch')
        rows=response.get('data') or []
        require([row['id'] for row in rows]==([76] if visible else []),'Unexpected model identity')
        require(all(not row.get('apiUrl') and not row.get('apiKey') for row in rows),'Endpoint configuration exposed')

    def deny(project=1,model=76):
        body=dict(conversationId=76,modelId=model,projectId=project,requestId=secrets.token_hex(16),
                  replyType='1',content=json.dumps(dict(msg='2026-12-01 各站平均水位是多少？')))
        answer=stack.request('/chat/message/send-stream',admin,body,stack.ai,raw=True,
                             stream=True,project=project).decode()
        require('查询未完成' in answer and 'level_m' not in answer,'Unexpected answer on rejected request')

    listing(admin,1,200,True)
    listing(guest,1,403)
    listing(admin,2,403)
    listing(admin,None,403)
    listing(admin,'x',403)
    deny(project=2)
    deny(model=77)
    field="UPDATE da_asset_column SET sensitive_level_id={} WHERE asset_id=76 AND column_name='water_level_m'"
    sql(field.format(3))
    try:
        listing(admin,1,403)
        deny()
    finally: sql(field.format('NULL'))
    print('P1-FIX-26 OK fixed water dataset blocked by unbound level')
    # No prompt is sent to the mismatched address, as the assertion below checks first.
    for change,restore,code in [
        ("UPDATE ai_model SET valid_flag=0 WHERE id=76","UPDATE ai_model SET valid_flag=1 WHERE id=76",200),
        ("UPDATE ai_model SET api_url=CONCAT(api_url,'/changed') WHERE id=76",
         "UPDATE ai_model SET api_url=LEFT(api_url,LENGTH(api_url)-8) WHERE id=76",200),
        ("UPDATE att_project_user_rel SET valid_flag=0 WHERE project_id=1 AND user_id=1",
         "UPDATE att_project_user_rel SET valid_flag=1 WHERE project_id=1 AND user_id=1",403)]:
        sql(change)
        try:
            listing(admin,1,code)
            deny()
        finally: sql(restore)
    require(sql("SELECT COUNT(*) FROM ai_chat_message WHERE conversation_id=76")=='0','Denials persisted')
    require(sql('SELECT api_url FROM ai_model WHERE id=76')==url,'Model address was not restored')
    listing(admin,1,200,True)
    stack.question(admin,guest)
    require(sql("""SELECT COUNT(*) FROM ai_chat_message WHERE conversation_id=76 AND user_id=1
            AND content NOT LIKE '%duty_contact%' AND content NOT LIKE '%55580126%'""")=='2',
            'Expected exactly one authorized question and answer')
    print('D5 model list, project switch, disabled model, changed URL, revoked grant and restoration OK')


def check_grades(stack,sql,admin,guest,client):
    catalog=json.loads(Path('qa/p4/catalog.json').read_text())
    baseline=sorted((r['id'],r['assetId'],r['assetcolumnId'],r['assetcolumnName'],r['dataCategoryId'],
                     int(r['validFlag'])) for r in catalog['bindings'])
    def current():
        rows=sql("""SELECT b.id,b.asset_id,b.assetcolumn_id,c.column_name,b.data_category_id,b.valid_flag
            FROM dg_desensitize_assetcolumn b JOIN da_asset_column c ON c.id=b.assetcolumn_id AND c.asset_id=b.asset_id
            WHERE b.del_flag=0 AND b.asset_id<>76 ORDER BY b.id""")
        return [tuple(col if i==3 else int(col) for i,col in enumerate(row.split('\t'))) for row in rows.splitlines()]

    def restricted(asset,token,code):
        body=dict(id=asset,pageNum=1,pageSize=10,filter='',orderBy=[])
        for suffix in ('','/export'):
            response=stack.request('/da/asset/preview'+suffix,token,body)
            require(response['code']==code and not response.get('data'),f'Asset {asset}{suffix} expected {code}, got {response.get("code")}')

    require(current()==baseline and len(baseline)==13,'Binding drift')
    require(sql('SELECT COUNT(*) FROM dg_desensitize_whitelist WHERE del_flag=0')=='0','Unexpected exemption')
    for asset in sorted({r[1] for r in baseline}): restricted(asset,admin,601)
    if client is None:
        # The restored project contains no additional duty-contact fixture.
        restricted(baseline[0][1],guest,403)
        print('D6 original 13 bindings and four protected assets, preview and export denied')
        return
    restricted(76,guest,403)
    for table,key in [('dg_data_level',3),('dg_data_category',76),('dg_desensitize_rule',96)]:
        # 96 covers preview and API only. Export has its own NULL rule.
        statement=f'UPDATE {table} SET valid_flag={{}} WHERE id={key}'
        sql(statement.format(0))
        try:
            if key==96:
                result=stack.request('/da/asset/preview',admin,dict(id=76,pageNum=1,pageSize=10,filter='',orderBy=[]))
                require(result['code']==601 and not result.get('data'),'Preview rule not revoked')
            else: restricted(76,admin,601)
            response=stack.request('/services/v1/api/water/duty?obs_date=2026-12-01&client_token='+client)
            require(response['code']==403 and not response.get('data'),'API grant not revoked')
        finally: sql(statement.format(1))
    stack.contact(admin,client)
    require(current()==baseline,'Unexpected binding change')
    print('D6 13 bindings preserved, four restricted assets, guest, level/category/rule revocation and recovery OK')
