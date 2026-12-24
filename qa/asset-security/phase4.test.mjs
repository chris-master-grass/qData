import assert from 'node:assert/strict';
import test from 'node:test';
import { loadCardQuality, qualityBadge } from '../../qdata-ui/src/views/da/asset/cardQuality.mjs';

const td = (key, fallback) => fallback ?? (key === 'da.asset.scoreUnit' ? '分' : '质量评分');
const run = { assetId: 4, logId: 1119, successFlag: '0', lastExecuteTime: '2026-12-24 00:00:01' };
const badge = data => qualityBadge(4, data, td);

test('卡片显示真实分数和最近一次评测信息，保留零分和满分', () => {
  const zero = badge({ ...run, score: 0 });
  assert.equal(zero.text, '0.00分');
  assert.match(zero.detail, /1119.*2026-12-24 00:00:01/);
  assert.equal(badge({ ...run, score: '100.00' }).text, '100.00分');
  assert.equal(badge({ ...run, score: 79.82 }).text, '79.82分');
});

test('未评测、无有效检查、执行中、失败和异常响应互相区分', () => {
  assert.equal(badge(null).text, '未评测');
  assert.equal(badge({ assetId: 4, logId: null, score: 0 }).text, '未评测');
  assert.equal(badge({ ...run, score: null }).text, '暂无评分');
  assert.equal(badge({ ...run, successFlag: '1', score: 100 }).text, '评测失败');
  assert.equal(badge({ ...run, successFlag: 2, score: 0 }).text, '评测中');
  assert.equal(badge({ ...run, score: 101 }).text, '评分不可用');
  assert.equal(badge({ ...run, assetId: 8, score: 99 }).text, '评分不可用');
});

test('按当前页资产去重、限制并发，单个请求失败不影响其他卡片', async () => {
  const rows = [1, 2, 3, 4, 5, 4].map(id => ({ id }));
  const badges = {};
  let active = 0, peak = 0, calls = 0;
  await loadCardQuality(rows, async ({ assetId }) => {
    calls++;
    peak = Math.max(peak, ++active);
    await new Promise(resolve => setImmediate(resolve));
    active--;
    if (assetId === 2) throw new Error('unavailable');
    if (assetId === 3) return { code: 403 };
    return { code: 200, data: assetId === 4 ? { ...run, score: 0 } : null };
  }, () => true, badges, td);
  assert.equal(calls, 5);
  assert.equal(peak, 3);
  assert.deepEqual(Object.values(badges).map(b => b.text),
    ['未评测', '评分不可用', '评分不可用', '0.00分', '未评测']);
});

test('翻页后丢弃迟到响应并停止排队的查询', async () => {
  let current = true, calls = 0;
  const badges = {};
  const pending = loadCardQuality([1, 2, 3, 4, 5].map(id => ({ id })), async () => {
    calls++;
    return { code: 200, data: null };
  }, () => current, badges, td);
  current = false;
  await pending;
  assert.equal(calls, 3);
  assert.deepEqual(badges, {});
});
