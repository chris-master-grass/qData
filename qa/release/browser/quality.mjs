import assert from 'node:assert/strict'
import {createRequire} from 'node:module'
import {readFileSync} from 'node:fs'
const xlsx=createRequire(new URL('../../../qdata-ui/package.json',import.meta.url))('xlsx')

export const rules = [
  [107,'字段字符类型校验','station_ref'],
  [108,'字段长度范围校验','zone_ref'],
  [109,'日期时间格式校验','obs_text'],
  [110,'数值字段精度校验','depth_text'],
  [111,'枚举值校验','gate_state'],
  [112,'主数据引用一致性校验','site'],
  [115,'时间字段顺序逻辑校验','start_at,end_at'],
  [118,'互斥字段冲突校验','radio_code,phone'],
  [203,'必填字段非空校验','observer'],
  [204,'非法占位值识别','note'],
  [205,'字段组完整性校验','east_m,north_m'],
  [206,'整记录缺失检查校验','observer,finished'],
  [207,'条件字段完整性校验','work_state,finished'],
  [306,'数值字段范围校验','depth_m'],
  [307,'数值字段逻辑值合法校验','min_m,avg_m,max_m'],
  [308,'数值字段异常值识别','flow_m3s'],
  [310,'单字段唯一性校验','batch_id'],
  [311,'多字段组合唯一性校验','station_day,slot_id'],
  [403,'跨表字段值一致性校验','site,station_day,measured_m'],
  [404,'外键有效性校验','parent_code']
]

export async function edit({page,goto,button}) {
  await goto('/da/quality/qualityTask/edit?id=85')
  await page.getByText('并行',{exact:true}).first().waitFor()
  await button('下一步').click()
  await page.getByText('青溪日测记录',{exact:true}).first().waitFor()
  await button('下一步').click()
  await button('确定并退出').waitFor()
}

export async function fill({page,button,dialog,field,choose},from=0,until=rules.length,options={}) {
  const column = name => options.uppercase ? name.toUpperCase() : name
  const select = label => field(label,dialog).locator('.el-select')
  for (const [code,name,cols] of options.rules || rules.slice(from,until)) {
    await button('新增').click()
    await dialog.getByText(name,{exact:true}).first().click()
    await dialog.getByPlaceholder('请输入评测名称').fill((options.prefix || '日测')+code+name)
    await choose(select('评测对象'),options.target || '青溪日测记录')
    if (code===115) {
      await choose(dialog.locator('.el-select').nth(2),column('start_at'))
      await page.locator('.el-select-dropdown:visible').waitFor({state:'hidden'})
      await choose(dialog.locator('.el-select').last(),column('end_at'))
    } else {
      await select('检查字段').click()
      for (const col of cols.split(',')) {
        await page.locator('.el-select-dropdown__item:visible').getByText(column(col),{exact:true}).first().click()
      }
      if (cols.includes(',') || [112,404].includes(code)) await page.keyboard.press('Escape')
    }
    if ([112,403,404].includes(code)) {
      await dialog.locator('.el-checkbox').filter({hasText:'自定义同源参考表'}).click()
      const mapping=code===403 ? ['qx_review','site_id','obs_day','review_level','record_status']
        : code===112 ? ['station_registry','station_code','active_flag'] : ['station_registry','station_code']
      for (const [index,name] of mapping.entries()) {
        await choose(dialog.locator('.mapping .el-select').nth(index),column(name))
        await page.locator('.el-select-dropdown:visible').first().waitFor({state:'hidden'})
      }
      if (code!==404) await dialog.locator('.mapping input[maxlength="64"]').fill(code===403?'VALID':'1')
    }
    if (code===107) {
      await dialog.locator('.el-checkbox').filter({hasText:'使用正则'}).click()
      await dialog.getByPlaceholder('请输入正则表达式').fill('^[A-Z][0-9]{2}$')
    }
    if (code===108 || code===306) {
      await field('最小',dialog).locator('input').fill(code===108?'2':'0')
      await field('最大',dialog).locator('input').fill(code===108?'4':'12')
    }
    if (code===111) {
      for(const [value,label] of [['OPEN','已开启'],['CLOSED','已关闭']]) {
        await button('新增',dialog).click()
        const row=dialog.locator('tr.el-table__row').last()
        await row.locator('input').first().fill(value)
        await row.locator('input').last().fill(label)
      }
    }
    await button('确定',dialog).click()
    await dialog.waitFor({state:'hidden'})
  }
}

export async function preview(driver,start=0) {
  const {page,dialog,button}=driver
  await edit(driver)
  for (const [code,name,cols] of rules.slice(start)) {
    const row=page.locator('tr.el-table__row').filter({hasText:'日测'+code+name})
    await row.getByText('修改',{exact:true}).click()
    await dialog.getByText('qx_daily',{exact:false}).first().waitFor()
    const duplicate=[310,311].includes(code)
    for(const [tab,action,ids] of [
      ['problem',button('抽查',dialog),duplicate?[3,4]:[4]],
      ['normal',page.getByRole('tab',{name:'正常数据'}),duplicate?[1,2]:[1,2,3]]
    ]) {
      const route=tab==='problem'?'/validationErrorDataSql':'/validationValidDataSql'
      const response=page.waitForResponse(r=>r.url().includes(route))
      await action.click()
      const json=await (await response).json()
      assert.equal(json.code,200,code+' '+tab)
      const rows=dialog.locator('tr.el-table__row:visible td:first-child')
      await rows.nth(ids.length-1).waitFor()
      assert.deepEqual((await rows.allInnerTexts()).map(Number).sort(),ids,code+' '+tab+' row identities')
    }
    console.log('FIX-20',code,cols,'normal and exception IDs OK')
    await button('关闭',dialog).click()
    await page.getByRole('tab',{name:'正常数据'}).waitFor({state:'hidden'})
    await button('确定',dialog).click()
    await dialog.waitFor({state:'hidden'})
  }
}

export async function run({page,goto,button,api},sql) {
  await goto('/da/quality/qualityTask')
  const row=page.locator('tr.el-table__row').filter({hasText:'青溪河道日测综合复核'})
  await row.first().waitFor()
  if (await row.locator('.el-switch:not(.is-checked)').count()) {
    const pending=page.waitForResponse(r=>r.url().includes('/updateDppQualityTaskStatus'))
    await row.locator('.el-switch').click()
    await page.locator('.el-message-box:visible .el-button--primary').click()
    assert.equal((await (await pending).json()).code,200)
  }
  const last=()=>Number(sql('SELECT COALESCE(MAX(id),0) FROM dpp_quality_log WHERE quality_id=85'))
  const prior=last()
  const pending=page.waitForResponse(r=>r.url().includes('/startDppQualityTask/85'))
  await button('更多',row).click()
  await button('执行一次',page.locator('.el-popover:visible')).click()
  assert.equal((await (await pending).json()).code,200)
  for(let i=0;i<50;i++){
    await page.waitForTimeout(500)
    const id=last()
    if(id<=prior || !sql("SELECT id FROM dpp_quality_log WHERE success_flag IN ('0','1') AND end_time IS NOT NULL AND id="+id))continue
    const result=await api('/dpp/qualityLog/'+id)
    console.log('FIX-20 quality run',id,result.successFlag,result.score)
    assert.equal(result.successFlag,'0')
    return id
  }
  assert.fail('Timed out waiting for quality run')
}

export async function report({page,goto,api},id,clean=false) {
  await goto('/da/quality/qualityTaskLog/detail?id='+id)
  await page.getByText('日测404'+rules.at(-1)[1],{exact:true}).first().waitFor()
  const download=page.waitForEvent('download')
  await page.locator('.quality-report button').click()
  const book=xlsx.readFile(await (await download).path())
  const sheet=xlsx.utils.sheet_to_json(book.Sheets[book.SheetNames[1]],{header:1})
  const results=await api('/dpp/evaluateLog/statisticsEvaluateTable/'+id)
  assert.equal(sheet.length,21)
  assert.equal(results.length,20)
  for(const [code,name] of rules) {
    const ids=clean?[]:[310,311].includes(code)?[3,4]:[4]
    const line=sheet.find(row=>row[0]==='日测'+code+name)
    assert.ok(line,'Missing report line '+code)
    assert.deepEqual([line[1],line[4],line[5]],[name,4,ids.length])
    const row=results.find(r=>Number(r.ruleCode)===code)
    assert.deepEqual([Number(row.taskLogId),Number(row.total),Number(row.problemTotal)],[id,4,ids.length])
    const detail=await api('/dpp/evaluateLog/pageErrorData?reportId='+row.id+'&pageNum=1&pageSize=10')
    assert.deepEqual(detail.content.map(item=>JSON.parse(item.dataJsonStr).rid).sort(),ids)
  }
  console.log('FIX-20 verified report, stored exceptions and workbook',id,clean?'80/80':'58/80')
}

export async function verify(driver,sql) {
  sql(readFileSync(new URL('./daily.sql',import.meta.url),'utf8'))
  await edit(driver)
  await fill(driver)
  const saved=driver.page.waitForResponse(r=>r.request().method()==='PUT' && r.url().includes('/dpp/qualityTask'))
  await driver.button('确定并退出').click()
  assert.equal((await (await saved).json()).code,200)
  const data=await driver.api('/dpp/qualityTask/85')
  assert.deepEqual(data.dppQualityTaskEvaluateRespVOS.map(x=>[Number(x.ruleCode),x.evaColumn]).sort(),
                   rules.map(([code,,cols])=>[code,cols]).sort())
  for (const rule of data.dppQualityTaskEvaluateRespVOS.filter(r=>[112,403,404].includes(Number(r.ruleCode)))) {
    const config=JSON.parse(rule.rule)
    assert.equal(config.referenceKeys,Number(rule.ruleCode)===403?'site_id,obs_day':'station_code')
  }
  await preview(driver)
  const before=await run(driver,sql)
  await report(driver,before)
  sql(`UPDATE basin.qx_daily SET station_ref='B02',zone_ref='QX',obs_text='2026-12-01',
    depth_m=8.10,depth_text='8.10',gate_state='CLOSED',site='B',end_at='2026-12-01 16:15',
    radio_code=NULL,observer='陈涛',note='已复核',batch_id='D04',east_m=429,north_m=317,
    finished='16:15',min_m=7,avg_m=8,max_m=9,flow_m3s=12,slot_id='04',parent_code='B',measured_m=8 WHERE rid=4`)
  await report(driver,await run(driver,sql),true)
  await report(driver,before)
  await driver.api('/dpp/qualityTask/updateDppQualityTaskStatus',{id:85,status:'1'})
}
