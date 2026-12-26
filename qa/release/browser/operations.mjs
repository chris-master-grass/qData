import assert from 'node:assert/strict'
import {createRequire} from 'node:module'
import {fill,rules} from './quality.mjs'
const xlsx=createRequire(new URL('../../../qdata-ui/package.json',import.meta.url))('xlsx')

export async function assets({page,goto,button,api,dialog,choose},sql,{table}) {
  for(const path of ['/dg/meta/management/detail?id='+table,'/da/asset/detail?id=76']) {
    await goto(path)
    await page.getByText('表级血缘',{exact:true}).first().click()
    const summary=page.locator('.lineage-summary:visible')
    await summary.waitFor()
    assert.match(await summary.innerText(),/上游 1 张表.*DWD 水位清洗.*下游 2 张表/)
    await page.locator('.x6-node:visible').nth(6).waitFor()
    assert.equal(await page.locator('.x6-edge').count(),6)
    for(const label of ['ODS 水位观测','ADS 水位分析']) await page.getByText(label,{exact:true}).first().waitFor()
  }
  console.log('P1-FIX-43/48 metadata and asset graph rendered')
  await goto('/da/asset')
  const url='/da/asset/76/publication'
  const action=page.locator('[data-publication="76"]:visible').first()
  async function change(name) {
    const pending=page.waitForResponse(r=>r.url().includes('/da/asset/list'))
    await button(name,dialog).click()
    await pending
    await dialog.waitFor({state:'hidden'})
  }
  const initial=await api(url)
  if (initial.status==='2') {
    await action.click()
    await change('确认撤销')
  }
  const state=await api(url)
  assert.equal(state.status,'1')
  const valid={revision:state.revision,categoryId:state.categories[0].id,displayName:'青溪水位日表',
    description:'青溪断面每日水位，单位为米。',deliveryForm:'TABLE',deliveryStatus:'READY',updateFrequency:'DAILY'}
  for (const invalid of [{categoryId:-1},{displayName:' '},{description:''},{deliveryForm:'OTHER'},
                         {deliveryStatus:''},{updateFrequency:'INVALID'},{revision:-1}]) {
    await assert.rejects(api(url,{...valid,...invalid}),assert.AssertionError)
  }
  await assert.rejects(api('/da/asset',{id:76,status:'2'},'PUT'),assert.AssertionError)
  assert.equal((await api(url)).status,'1')
  await action.click()
  const selects=dialog.locator('.el-select')
  await selects.first().click()
  await page.locator('.el-select-dropdown__item:visible').first().click()
  await dialog.locator('.el-input input[maxlength="128"]').fill(valid.displayName)
  for (const [i,label] of ['每日','可直接交付','数据表'].entries()) await choose(selects.nth(i+1),label)
  await dialog.locator('textarea').fill(valid.description)
  await change('确认发布')
  const saved=await api(url)
  assert.equal(saved.status,'2')
  for(const key of Object.keys(valid)) if(key!=='revision') assert.equal(saved[key],valid[key],key)
  assert.equal(Number(saved.revision),Number(state.revision)+1)
  await assert.rejects(api(url+'/withdraw',{revision:state.revision}),assert.AssertionError)
  await action.click()
  await dialog.getByText(valid.description).waitFor()
  await change('确认撤销')
  const draft=await api(url)
  assert.equal(draft.status,'1')
  assert.equal(draft.displayName,valid.displayName)
  const results=await Promise.allSettled([0,1].map(()=>api(url,{...valid,revision:draft.revision})))
  assert.equal(results.filter(r=>r.status==='fulfilled').length,1)
  assert.equal((await api(url)).status,'2')
  console.log('P1-FIX-49 validation, publication, withdrawal, reuse and concurrent changes OK')
}

const registry=rules.filter(([code])=>[203,310].includes(code)).map(([code,title])=>[code,title,'station_code'])

export async function multi(driver,sql) {
  const {page,goto,api,button,choose,dialog}=driver
  const name='青溪断面日测与测站登记核查'
  const objects=[['青溪日测记录','QX_DAILY'],['测站名录','STATION_REGISTRY']]
  const find=()=>Number(sql("SELECT MAX(id) FROM dpp_quality_task WHERE task_name='"+name+"'"))
  const save=async method=>{
    const response=page.waitForResponse(r=>r.request().method()===method && r.url().endsWith('/dpp/qualityTask'))
    await button('确定并退出').click()
    const result=await (await response).json()
    assert.equal(result.code,200,result.msg)
  }
  await goto('/da/quality/qualityTask/add')
  await page.getByText('并行',{exact:true}).first().waitFor()
  const basic=page.locator('.el-form:visible').first()
  await basic.locator('input.el-input__inner').first().fill(name)
  for(const i of [0,2]) {
    await basic.locator('.el-select').nth(i).click()
    const tree=page.locator('.el-select-dropdown:visible .el-tree').first()
    await tree.waitFor()
    const leaf=tree.locator('.el-tree-node__content:visible').filter({has:page.locator('.is-leaf')}).first()
    for(let depth=0;depth<6 && !await leaf.count();depth++){
      await tree.locator('.el-tree-node__expand-icon:not(.is-leaf):not(.expanded):visible').first().click()
      await page.waitForTimeout(350)
    }
    await leaf.click()
    await tree.waitFor({state:'hidden'})
  }
  await basic.locator('.el-input-group input').first().fill('0/30 * * * * ?')
  await basic.locator('.el-select').nth(3).click()
  await page.locator('.el-select-dropdown__item:visible').nth(1).click()
  await button('下一步').click()
  for(const [title,table] of objects) {
    await button('新增').click()
    await dialog.locator('input').first().fill(title)
    await choose(dialog.locator('.el-select').first(),'青溪水情业务库')
    await choose(dialog.locator('.el-select').last(),table)
    await button('确定',dialog).click()
    await dialog.waitFor({state:'hidden'})
  }
  await button('下一步').click()
  await fill(driver,0,rules.length,{uppercase:true})
  console.log('P1-FIX-44 daily observation rules configured')
  await fill(driver,0,2,{uppercase:true,target:'测站名录',prefix:'测站',rules:registry})
  await save('POST')
  const id=find()
  assert.ok(id>0)
  console.log('P1-FIX-44 saved task',id)
  const url='/dpp/qualityTask/'+id
  const before=await api(url)
  assert.equal(before.dppQualityTaskObjSaveReqVO.length,2)
  assert.equal(before.dppQualityTaskEvaluateRespVOS.length,22)
  await goto('/da/quality/qualityTask/edit?id='+id)
  await page.getByText('并行',{exact:true}).first().waitFor()
  await button('下一步').click()
  await page.locator('tr.el-table__row').filter({hasText:'测站名录'}).locator('button').first().click()
  await dialog.locator('input').first().fill('青溪有效测站名录')
  await button('确定',dialog).click()
  await dialog.waitFor({state:'hidden'})
  await button('下一步').click()
  await save('PUT')
  const after=await api(url)
  assert.deepEqual(after.dppQualityTaskEvaluateRespVOS.map(r=>r.id).sort(),before.dppQualityTaskEvaluateRespVOS.map(r=>r.id).sort())
  assert.equal(after.dppQualityTaskEvaluateRespVOS.filter(r=>r.objName==='青溪有效测站名录').length,2)
  await goto('/da/quality/qualityTask')
  const row=page.locator('tr.el-table__row').filter({hasText:name}).first()
  const pending=page.waitForResponse(r=>r.url().includes('/updateDppQualityTaskStatus'))
  await row.locator('.el-switch').click()
  await page.locator('.el-message-box:visible .el-button--primary').click()
  const activated=await (await pending).json()
  assert.equal(activated.code,200,activated.msg)
  let log
  try {
    for(let i=0;i<60;i++){
      await page.waitForTimeout(1000)
      log=Number(sql("SELECT MAX(id) FROM dpp_quality_log WHERE success_flag IN ('0','1') AND end_time IS NOT NULL AND quality_id="+id))
      if(log)break
    }
    assert.ok(log>0,'Quartz timed out')
  } finally {
    await api('/dpp/qualityTask/updateDppQualityTaskStatus',{id,status:'1'})
  }
  await verifyDailyReport(driver,log)
}

async function verifyDailyReport({page,goto,api},log) {
  assert.equal((await api('/dpp/qualityLog/'+log)).successFlag,'0')
  await goto('/da/quality/qualityTaskLog/detail?id='+log)
  await page.locator('.quality-report button').waitFor()
  const download=page.waitForEvent('download')
  await page.locator('.quality-report button').click()
  const book=xlsx.readFile(await (await download).path())
  const sheet=xlsx.utils.sheet_to_json(book.Sheets[book.SheetNames[1]],{header:1})
  const results=await api('/dpp/evaluateLog/statisticsEvaluateTable/'+log)
  assert.equal(sheet.length,23)
  assert.equal(results.length,22)
  for(const [code,title] of rules) {
    const ids=[310,311].includes(code)?[3,4]:[4]
    const line=sheet.find(r=>r[0]==='日测'+code+title)
    assert.deepEqual([line[4],line[5]],[4,ids.length],String(code))
    const entry=results.find(r=>Number(r.ruleCode)===code && Number(r.total)===4)
    const detail=await api('/dpp/evaluateLog/pageErrorData?reportId='+entry.id+'&pageNum=1&pageSize=10')
    assert.deepEqual(detail.content.map(item=>JSON.parse(item.dataJsonStr).RID).sort(),ids,String(code))
  }
  for(const [code,title] of registry) {
    const line=sheet.find(r=>r[0]==='测站'+code+title)
    assert.deepEqual([line[4],line[5]],[2,0])
  }
  console.log('P1-FIX-44 DM8 two objects, 22 rules, edit, Quartz, anomalies and workbook OK',log)
}

export async function ignore({page,goto,button,dialog,api},sql,{batch}) {
  const path='/dpp/evaluateLog/pageErrorData?reportId='+batch.report+'&pageNum=1&pageSize=100'
  const before=(await api(path)).content
  const pending=before.filter(item=>Number(item.repair)===0).map(item=>item.id)
  assert.equal(pending.length,12)
  await goto('/da/quality/qualityTaskLog/detail?id='+batch.log)
  const row=page.locator('tr.el-table__row').filter({hasText:'水位必填'}).first()
  await button('查看问题数据',row).click()
  await dialog.locator('.el-pagination .el-select').click()
  await page.locator('.el-select-dropdown__item:visible').filter({hasText:'50'}).first().click()
  await dialog.locator('tr.el-table__row').nth(29).waitFor()
  await dialog.locator('thead .el-checkbox').first().click()
  await button('批量忽略问题',dialog).click()
  const confirm=page.locator('.el-message-box:visible')
  await confirm.getByText(/12 条问题数据/).first().waitFor()
  const update=page.waitForResponse(r=>r.url().includes('evaluateLog/updateErrorData'))
  await confirm.locator('.el-button--primary').click()
  const result=await update
  assert.deepEqual(result.request().postDataJSON().errorDataId.sort(),pending.sort())
  assert.equal((await result.json()).data,true)
  await page.getByText('已忽略 12 条异常记录',{exact:true}).first().waitFor()
  const after=(await api(path)).content
  assert.equal(after.filter(item=>Number(item.repair)===2).length,30)
  console.log('P1-FIX-45 UI selected only pending issues, confirmed 12 and verified 30/30')
}
