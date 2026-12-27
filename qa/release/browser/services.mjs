import assert from 'node:assert/strict'
const category='青溪汛情监测'
const app='青溪防汛值班台'
const wizard={name:'青溪闸门状态查询',path:'/api/water/gates'}
const script={name:'青溪闸门分区查询',path:'/api/water/districts',script:true}

const rowOf=(page,name)=>page.locator('tr.el-table__row:visible').filter({hasText:name}).first()
const text=(page,name)=>page.getByText(name,{exact:true}).last()
async function request(page,route,action,method) {
  const [response]=await Promise.all([
    page.waitForResponse(r=>r.url().includes(route)&&(!method||r.request().method()===method)),
    action.click()
  ])
  const json=await response.json()
  assert.equal(json.code,200,route+' '+json.msg)
  return json.data
}

export async function createCategory({page,goto,dialog,button}) {
  await goto('/ds/apiCat')
  await page.getByRole('button',{name:'新增',exact:true}).first().click()
  await dialog.getByPlaceholder('请输入数据服务类目').fill(category)
  await request(page,'/att/apiCat',button('确定',dialog),'POST')
  await dialog.waitFor({state:'hidden'})
}

export async function draft({page,goto,dialog,button,field,choose},spec=script) {
  await goto('/ds/api/add')
  for(const [label,value] of [['API名称',spec.name],['API版本','v1'],['API地址',spec.path],['描述','青溪防汛会商用闸门运行情况']]){
    await page.getByPlaceholder('请输入'+label).fill(value)
  }
  const select=(label,value)=>choose(field(label).locator('.el-select'),value)
  await field('API类目').locator('.el-select').click()
  for(const name of ['API服务类目','业务数据']){
    await page.locator('.el-tree-node__content:visible').filter({hasText:name}).first().locator('i').first().click()
  }
  await text(page,category).click()
  await select('请求方式','GET')
  await select('返回格式','列表')
  await button('下一步').click()
  await select('配置方式',spec.script?'SQL脚本式':'单表向导式')
  await select('数据源','水文监测管理系统（第三方库）')
  if (spec.script) {
    await page.locator('.CodeMirror').click()
    await page.keyboard.insertText('SELECT district FROM gates ORDER BY id')
    await request(page,'/ds/api/sqlParse',text(page,'SQL解析'))
  } else {
    await select('数据库表','gates')
    await text(page,'新增参数').click()
    await dialog.locator('.el-checkbox').first().click()
    await button('确定',dialog).click()
    await dialog.waitFor({state:'hidden'})
  }
  const fields=spec.script?['行政分区']:['闸门编号','行政分区','启停状态']
  for(const [i,label] of fields.entries()){
    const row=page.locator('tr.el-table__row:visible').nth(i)
    await row.getByPlaceholder('请输入描述').fill(label)
    await choose(row.locator('.el-select'),label==='行政分区'?'字符串':'整数')
    await page.locator('.el-select-dropdown:visible').first().waitFor({state:'hidden'})
  }
  await button('下一步').click()
  await request(page,'/ds/api/validateDraft',text(page,'接口调用'))
  const id=await request(page,'/ds/api',text(page,'保存草稿并退出'),'POST')
  await rowOf(page,spec.name).waitFor()
  return id
}

async function publish(driver,spec) {
  const {page,dialog,choose}=driver
  const id=Number(await draft(driver,spec))
  assert.ok(id>0)
  const row=rowOf(page,spec.name)
  const info=await request(page,'/ds/api/'+id+'/review',text(row,'字段审核'))
  const sources=dialog.locator('tr.el-table__row').first().locator('input')
  assert.equal(await sources.nth(0).inputValue(),'basin')
  assert.equal(await sources.nth(1).inputValue(),'gates')
  assert.ok(await sources.nth(0).isDisabled())
  if (spec.script) {
    assert.equal(await sources.nth(2).inputValue(),'district')
  } else {
    const mapping=info.fields.map(({fieldName:alias})=>({
      ...info.origins[alias],alias,schema:'reservoir',decision:'PUBLIC'
    }))
    await assert.rejects(driver.api('/ds/api/'+id+'/mapping',{mapping,revision:info.revision,submit:true}),/实际字段来源/)
    console.log('P1-FIX-46 UI wizard rejects unrelated schema')
  }
  for(const item of await dialog.locator('.el-select').all()) {
    await choose(item,'公开')
    await page.locator('.el-select-dropdown:visible').first().waitFor({state:'hidden'})
  }
  const confirm=page.locator('.el-message-box:visible .el-button--primary')
  await request(page,'/mapping',text(dialog,'提交审核'))
  await text(dialog,'审核生效').click()
  await request(page,'/decision',confirm)
  await page.keyboard.press('Escape')
  await dialog.waitFor({state:'hidden'})
  await row.locator('.el-switch').click()
  await request(page,'/ds/api/release/'+id,confirm)
  console.log('FIX-21 published',spec.name,id)
  return {...spec,id,path:'v1'+spec.path}
}

export const legacy=[
  {id:9,name:'站点元数据服务',path:'v1.0.0/api/water/stations',params:{STATION_CODE:'ST0060'}},
  {id:10,name:'水文监测水位日报查询服务',path:'2.0.0/api/water/level/station/daily/list',
    params:{STATION_CODE:'ST0060',STAT_DATE:'2026-11-16'}},
  {id:11,name:'水资源最近一月平均水位数据服务',path:'v3.0.0/api/water/level/latestMonth/agv/detail',
    params:{station_code:'ST0060'}}
]

export async function createApp({page,goto,dialog,button,choose}) {
  await goto('/ds/client')
  await text(page,'新增').click()
  await dialog.getByPlaceholder('请输入应用名称').fill(app)
  await choose(dialog.locator('.el-select'),'Web')
  await dialog.getByPlaceholder('请输入描述').fill('核对雨水情和沿河闸门运行状态')
  await request(page,'/att/client',button('确定',dialog),'POST')
  const grants=page.waitForResponse(r=>r.url().includes('/att/clientApiRel/list?'))
  await text(rowOf(page,app),'详情').click()
  await page.waitForURL('**/clientDetail?id=*')
  await page.getByText('API授权',{exact:true}).first().waitFor()
  await page.locator('.el-loading-mask:visible').first().waitFor({state:'hidden'})
  const id=Number(new URL(page.url()).searchParams.get('id'))
  assert.ok(id>0)
  const loaded=await grants
  assert.equal(new URL(loaded.url()).searchParams.get('clientId'),String(id))
  assert.equal((await loaded.json()).code,200)
  return id
}

export async function grant({page,dialog,button},services=legacy) {
  for(const spec of services) {
    await text(page,'新增').click()
    await dialog.getByPlaceholder('请输入API服务名称').click()
    await dialog.getByPlaceholder('请输入API服务名称').fill(spec.name)
    await page.locator('.el-autocomplete-suggestion:visible li').filter({hasText:spec.name}).first().click()
    await dialog.locator('.el-radio').first().click()
    await request(page,'/att/clientApiRel',button('确定',dialog),'POST')
    await dialog.waitFor({state:'hidden'})
    await rowOf(page,spec.name).waitFor()
  }
}

export async function debug({page,goto},spec=legacy[1]) {
  await goto('/ds/api/detail?id='+spec.id)
  await text(page,'调用文档').click()
  await page.getByText(/client_token/).first().waitFor()
  const doc=await page.locator('body').innerText()
  assert.ok(doc.includes('/services/'+spec.path))
  await text(page,'测试信息').click()
  for (const [key,value] of Object.entries(spec.params||{})) {
    assert.ok(doc.includes('"'+key+'":'),key+' missing from documentation')
    await rowOf(page,key).getByPlaceholder('请输入参数值').fill(value)
  }
  return request(page,'/ds/api/serviceTesting',text(page,'接口调用'))
}

async function oauth(page,id,secret) {
  const form={grant_type:'client_credentials',client_id:String(id),client_secret:secret}
  const response=await page.request.post(new URL('/prod-api/oauth2/client_token',page.url()).href,{form})
  const result=await response.json()
  assert.ok(!JSON.stringify(result).includes(secret),'OAuth reflected a credential')
  return result
}

async function formal(page,spec,token) {
  const url=new URL('/prod-api/services/'+spec.path,page.url())
  const params={client_token:token}
  const response=await page.request.fetch(url.href,spec.params?
    {method:'POST',params,data:spec.params}:{params})
  return response.json()
}

export async function rotation({page,api,goto},id) {
  await goto('/ds/client')
  const secret=(await api('/att/client/'+id)).secret
  const old=(await oauth(page,id,secret)).client_token
  assert.ok(old)
  assert.equal((await formal(page,legacy[0],old)).code,200)
  await text(rowOf(page,app),'更多').click()
  await text(page.locator('.el-popover:visible'),'重置秘钥').click()
  const next=await request(page,'/att/client/reset/secret',page.locator('.el-message-box:visible .el-button--primary'))
  assert.ok(next && secret!==next)
  const retired=await oauth(page,id,secret)
  assert.ok(retired.code===401 && !retired.client_token)
  const denied=await formal(page,legacy[0],old)
  assert.ok([401,403].includes(denied.code),'Old token status '+denied.code)
  const token=(await oauth(page,id,next)).client_token
  assert.ok(token && token!==old)
  console.log('FIX-21 old credential and token rejected, new credential accepted')
  return token
}

async function audit({page,goto,field},sql,id,spec,after) {
  const query=`SELECT l.request_id,l.policy_version FROM ds_api_log l
    JOIN ds_output_review r ON r.api_id=l.api_id AND BINARY r.policy_version=BINARY l.policy_version
    WHERE l.id>${after} AND l.api_id=${spec.id} AND l.caller_id='${id}' AND l.status='1'
    AND l.caller_url NOT LIKE '%client_token%' AND COALESCE(l.caller_params,'') NOT LIKE '%ST0060%'
    ORDER BY l.id DESC LIMIT 1`
  let record
  for (let i=0;i<30 && !record;i++) {
    record=sql(query)
    if(!record)await page.waitForTimeout(200)
  }
  assert.ok(record,'Missing redacted log for '+spec.id)
  const [requestId,version]=record.split('\t')
  await goto('/ds/apiLog')
  const input=field('请求标识').locator('input')
  await input.fill(requestId)
  await field('策略版本').locator('input').fill(version)
  await input.press('Enter')
  const row=rowOf(page,requestId)
  await row.waitFor()
  const content=await row.innerText()
  assert.ok(content.includes(version) && content.includes(spec.name),content)
  console.log('FIX-21',spec.id,'docs, debug, OAuth and log verified')
}

export async function compare(driver,sql,id,services) {
  const {page,goto}=driver
  const token=await rotation(driver,id)
  for(const spec of services) {
    const data=await debug(driver,spec)
    const after=Number(sql('SELECT MAX(id) FROM ds_api_log'))
    const result=await formal(page,spec,token)
    assert.equal(result.code,200,spec.name+' '+result.msg)
    assert.deepEqual(result.data,data)
    if(spec.id===9 || spec.id===10) {
      assert.equal(data.total,1)
      assert.equal(data.data[0].STATION_CODE,'ST0060')
      if(spec.id===10)assert.equal(data.data[0].STAT_DATE,'2026-11-16')
    } else if(spec.id===11)assert.deepEqual(data.map(r=>r.avg_water_level),[3,3.25])
    else assert.deepEqual(data.map(r=>r.district),['甲区','乙区'])
    await audit(driver,sql,id,spec,after)
  }
  await goto('/ds/client/clientDetail?id='+id)
  const spec=services.at(-1)
  await rowOf(page,spec.name).locator('.el-switch').click()
  await request(page,'/att/clientApiRel',page.locator('.el-message-box:visible .el-button--primary'),'PUT')
  assert.equal((await formal(page,spec,token)).code,403)
  assert.equal((await formal(page,services[0],token)).code,200)
  console.log('FIX-21 revoked service rejected; other grants unaffected')
}

export async function verify(driver,sql) {
  await createCategory(driver)
  const services=[...legacy,await publish(driver,wizard),await publish(driver,script)]
  const id=await createApp(driver)
  await grant(driver,services)
  await compare(driver,sql,id,services)
}
