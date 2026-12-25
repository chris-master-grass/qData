import assert from 'node:assert/strict'

export async function reconcile({page,goto,api},sql) {
  const codes = {1:'152317790975712',2:'152317955043040'}
  async function check(id,stage) {
    await page.evaluate(id=>localStorage.setItem('qdataProjectId',String(id)),id)
    const response=page.waitForResponse(r=>r.url().includes('/dashboard/overview?') &&
      new URL(r.url()).searchParams.get('projectCode')===codes[id])
    await goto('/index')
    const {data}=await (await response).json()
    const cards=page.locator('.module-3 .module-item-t-l > span')
    await cards.nth(4).waitFor()
    const visible=(await cards.allTextContents()).map(Number)
    const lists=[],independent=[]
    const filters='projectId='+id+'&projectCode='+codes[id]
    for (const kind of ['1','3','4','asset','api']) {
      const task=kind.length===1
      const path=task?'/dpp/etlTask/getDppEtlTaskPage?'+filters+'&type='+kind+'&':
          kind==='asset'?'/da/asset/list?':'/ds/api/list?'
      lists.push(Number((await api(path+'pageNum=1&pageSize=2')).total))
      const source=task?"dpp_etl_task WHERE type='"+kind+"' AND status NOT IN ('-2','-3') AND project_id="+id+
          " AND project_code='"+codes[id]+"' AND ":kind==='asset'?'da_asset WHERE ':'ds_api WHERE '
      independent.push(Number(sql('SELECT COUNT(*) FROM '+source+'del_flag=0')))
    }
    assert.deepEqual(visible,lists)
    assert.deepEqual(visible,independent)
    console.log('FIX-19',stage,'admin',id,codes[id],data.updatedAt,JSON.stringify({visible,lists,independent}))
    return visible
  }
  await goto('/index')
  const start=await check(1,'baseline')
  const run=sql("INSERT INTO dpp_etl_task(type,name,code,project_id,project_code,person_charge,execution_type,ds_id,status,del_flag) "+
    "VALUES(1,'青溪雨量站小时归集','872960110731',1,'152317790975712',1,'PARALLEL',7,'0',0); SELECT LAST_INSERT_ID()")
  assert.match(run,/^[1-9]\d*$/)
  try {
    const added=await check(1,'addition')
    assert.deepEqual(added,[start[0]+1,...start.slice(1)])
    const other=await check(2,'switch')
    assert.deepEqual(other.slice(3),start.slice(3))
    assert.notEqual(other[0],added[0])
  } finally {
    sql('UPDATE dpp_etl_task SET del_flag=1 WHERE id='+run)
  }
  assert.deepEqual(await check(1,'withdrawal'),start)
}
