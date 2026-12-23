// Run against the phase-one sample database using a session with da:asset:query.
// Set QDATA_TOKEN in the environment, then run node --test qa/asset-security/phase1.test.mjs.
import assert from 'node:assert/strict'
import test from 'node:test'

const { QDATA_URL = 'http://127.0.0.1:8080', QDATA_TOKEN } = process.env
const samples = new Map([
  [1, null], [3, null], [4, null], [15, 1000], [16, null],
  [17, 500], [18, 500], [19, 500], [20, 500], [21, 200],
  [22, 200], [23, 200], [24, 500], [25, 0],
])

async function preview(id, options = {}) {
  const res = await fetch(`${QDATA_URL}/da/asset/preview`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${QDATA_TOKEN}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ id, pageNum: 1, pageSize: 10, filter: '', orderBy: [], ...options }),
    redirect: 'error',
    signal: AbortSignal.timeout(15000),
  })
  assert.equal(res.status, 200)
  return res.json()
}

test('D6 第一阶段资产预览', { skip: !QDATA_TOKEN && '需设置 QDATA_TOKEN' }, async t => {
  for (const [id, total] of samples) {
    await t.test(`资产 ${id}`, async () => {
      const { code, msg, data } = await preview(id)
      if (total === null) {
        assert.equal(code, 601)
        assert.match(msg, /预览受限.*脱敏规则/)
        assert.ok(data == null, '受限响应不得包含资产数据')
        return
      }
      assert.equal(code, 200)
      assert.equal(data.total, total)
      assert.equal(data.tableData.length, Math.min(10, total))
      const fields = data.columns.map(c => c.field).sort()
      assert.ok(fields.length > 0)
      for (const row of data.tableData) assert.deepEqual(Object.keys(row).sort(), fields)
      if (id === 20) {
        const months = Array.from({ length: 7 }, (_, i) => `2025_0${i + 1}`)
        assert.deepEqual(fields, [...months, 'STATION_ID', 'STATION_NAME'])
      }
    })
  }
  await t.test('月份筛选、排序及翻页', async () => {
    const orderBy = [{ orderByColumn: 'STATION_ID', isAsc: 'asc' }]
    const first = await preview(20, { orderBy })
    const second = await preview(20, { orderBy, pageNum: 2 })
    assert.equal(second.data.tableData.length, 10)
    assert.ok(first.data.tableData[0].STATION_ID !== second.data.tableData[0].STATION_ID)
    const filtered = await preview(20, {
      filter: "2025_01 > '0'", orderBy: [{ orderByColumn: '2025_01', isAsc: 'asc' }],
    })
    assert.equal(filtered.code, 200)
    assert.ok(filtered.data.total > 0)
    assert.ok(filtered.data.tableData.every(row => Number(row['2025_01']) > 0))
  })
  await t.test('字段映射缺失时不返回原始数据', async () => {
    const result = await preview(20, { filter: "UNKNOWN_MONTH = '1'" })
    assert.equal(result.code, 601)
    assert.match(result.msg, /字段映射/)
    assert.ok(result.data == null)
  })
})
