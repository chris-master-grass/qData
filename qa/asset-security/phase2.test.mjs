// 只读验收。使用本地样本库，设置 QDATA_TOKEN 后执行 node --test qa/asset-security/phase2.test.mjs。
import assert from 'node:assert/strict'
import test from 'node:test'

const { QDATA_URL = 'http://127.0.0.1:8080', QDATA_TOKEN } = process.env

async function read(path) {
  const res = await fetch(`${QDATA_URL}/dg/${path}`, {
    headers: { Authorization: `Bearer ${QDATA_TOKEN}` },
    redirect: 'error',
    signal: AbortSignal.timeout(15000),
  })
  assert.equal(res.status, 200, path)
  const result = await res.json()
  assert.equal(result.code, 200, path)
  return result.data
}

function leaves(nodes) {
  return nodes.flatMap(node => String(node.type) === '2' ? [node.id] : leaves(node.children ?? []))
}

test('D6 第二阶段样本库', { skip: !QDATA_TOKEN && '需设置 QDATA_TOKEN' }, async t => {
  await t.test('分类、目录和分级的引用一致', async () => {
    const { rows: levels } = await read('dataLevel/list?pageSize=100&pageNum=1')
    const selectable = await read('dataLevel/listAll')
    assert.ok(!selectable.some(level => level.shortName === 'UNRATED'))
    const dirs = await read('dataCategoryCat/list')
    const page = await read('dataCategory/list?pageSize=100&pageNum=1')
    assert.equal(page.total, 12)
    const pending = page.rows.find(row => row.id === 16)
    assert.equal(pending?.name, '待确认水文字段')
    assert.equal(pending.validFlag, false)
    assert.equal(pending.dataLevelShortName, 'UNRATED')
    for (const row of page.rows) {
      const dir = dirs.find(d => d.id === row.catId)
      assert.ok(dir)
      assert.equal(row.catCode, dir.code)
      assert.equal(row.catName, dir.name)
      const level = levels.find(l => l.id === row.dataLevelId)
      assert.ok(level)
      assert.equal(row.dataLevelShortName, level.shortName)
    }
    const arg = 'dataCategory/selectTree?type='
    for (const type of [1, 2]) {
      const ids = leaves(await read(arg + type))
      assert.deepEqual(ids.sort(), page.rows.filter(r => r.validFlag).map(r => r.id).sort())
    }
  })

  await t.test('13 条绑定全部可见，保留原启停状态并关联占位分类', async () => {
    const list = 'DgDesensitizeList/list?pageSize=100&pageNum=1'
    const page = await read(list)
    assert.equal(page.total, 13)
    assert.equal(new Set(page.rows.map(row => row.assetcolumnId)).size, 13)
    assert.deepEqual(page.rows.filter(r => r.validFlag).map(r => r.id).sort((a,b) => a-b), [1,4,6,9,10,12,13])
    for (const [id, count] of [[1,4], [3,6], [4,1], [16,2]]) {
      const filtered = await read(list + '&assetId=' + id)
      assert.equal(filtered.total, count)
      assert.ok(filtered.rows.every(row => row.assetId === id && row.assetcolumnName))
    }
    const unresolved = await read(list + '&dataCategoryId=16')
    assert.equal(unresolved.total, 7)
    assert.ok(unresolved.rows.every(row => row.dataCategoryId === 16 &&
      row.dataCategoryName === '待确认水文字段' && row.dataLevelName === 'UNRATED' && !row.desensitizeRuleName))
    const detail = await read('DgDesensitizeList/4')
    assert.equal(detail.assetcolumnName, 'STATION_CODE')
    assert.equal(detail.dataCategoryId, 16)
  })
})
