import assert from 'node:assert/strict'

export async function verify({page,goto},sql) {
  await goto('/dg/meta/task')
  await page.getByRole('button',{name:/新增|添加/}).first().click()
  for(const option of ['视图','包含字段','全量 · 每次复核字段快照','人工确认后复核']) {
    const control=page.locator('label:visible').filter({hasText:option}).last()
    if (!await control.locator('input').isChecked()) await control.click()
    await control.locator('input:checked').waitFor({state:'attached'})
  }

  await goto('/dg/meta/management')
  const merged=page.waitForResponse(res=>res.url().includes('/mc/table/list') && res.url().includes('physical=true'))
  await page.getByText('按物理表合并',{exact:true}).click()
  assert.equal((await (await merged).json()).code,200)
  const id=sql("SELECT id FROM mc_table WHERE task_id=89 AND table_name='gauge_register' AND del_flag=0")
  assert.match(id,/^\d+$/)
  await goto('/dg/meta/management/detail?id='+id)
  const tab=page.getByRole('tab',{name:'表级血缘'})
  await tab.waitFor()
  const graph=page.waitForResponse(res=>res.url().includes('/mc/table/'+id+'/lineage'))
  await tab.click()
  assert.equal((await (await graph).json()).code,200)
  console.log('P1-FIX-29/30 UI collection options, merged inventory and metadata graph OK')
}
