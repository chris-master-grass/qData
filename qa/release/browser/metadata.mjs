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
  let response=await (await merged).json()
  assert.equal(response.code,200)
  // The first page may contain only single-source records.
  for(let seen=0; !response.data.rows.some(r=>r.sourceCount>1); ) {
    seen+=response.data.rows.length
    assert.ok(response.data.rows.length && seen<response.data.total,'Missing duplicate physical table')
    const next=page.waitForResponse(res=>res.url().includes('/mc/table/list') && res.url().includes('physical=true'))
    await page.locator('.el-pagination:visible .btn-next').last().click()
    response=await (await next).json()
    assert.equal(response.code,200)
  }
  const select=page.getByText(/^选择来源（/).first()
  await select.click()
  const dialog=page.locator('.el-dialog:visible').last()
  await dialog.getByText('进入任务',{exact:true}).first().waitFor()
  assert.ok(await dialog.locator('tr.el-table__row').count()>1)
  await dialog.getByText('表头记录',{exact:true}).first().click()
  await page.getByText(/表头变更 · 任务/).last().waitFor()
  console.log('P1-FIX-41/42 UI source selection and header history OK')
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
