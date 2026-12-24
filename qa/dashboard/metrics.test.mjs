import test from 'node:test'
import assert from 'node:assert/strict'
import { dailyValues, weeklyChange } from '../../qdata-ui/src/views/sys/dashboard/metrics.js'
import zh from '../../qdata-ui/src/locales/zh-CN/team/dashboard.js'
import en from '../../qdata-ui/src/locales/en-US/team/dashboard.js'
import ja from '../../qdata-ui/src/locales/ja-JP/team/dashboard.js'

test('weekly additions handle zero, an absent metric and both directions', () => {
  assert.equal(weeklyChange(null, zh).text, '—')
  assert.equal(weeklyChange({ recent: 0, previous: 0 }, zh).text, zh.steady)
  assert.equal(weeklyChange({ recent: 1, previous: 0 }, zh).text, zh.fresh)
  assert.deepEqual(weeklyChange({ recent: 4, previous: 3 }, zh), { text: '33.3%', direction: 'up' })
  assert.deepEqual(weeklyChange({ recent: 0, previous: 2 }, zh), { text: '100%', direction: 'down' })
})

test('calendar alignment across months distinguishes empty days, missing sizes and unavailable queries', () => {
  const dates = ['2026-12-30', '2026-12-31', '2027-01-01']
  const metric = { state: 'ok', data: [{ dayNumber: 1, sharedRows: 4 }, { dayNumber: 30, sharedRows: null }] }
  assert.deepEqual(dailyValues(dates, metric, 'sharedRows'), [null, 0, 4])
  assert.deepEqual(dailyValues(dates, { state: 'ok', data: [] }, 'calls'), [0, 0, 0])
  for (const state of ['denied', 'unavailable']) {
    assert.deepEqual(dailyValues(dates, { state }, 'calls'), [])
  }
})

test('the three dashboard locales have identical keys', () => {
  for (const locale of [en, ja]) {
    assert.deepEqual(Object.keys(locale).sort(), Object.keys(zh).sort())
  }
})

import { dashboardFailure } from '../../qdata-ui/src/views/sys/dashboard/metrics.js'

test('network and access failures remain distinct in each locale', () => {
  for (const [error, online, state] of [
    [{code: 'ECONNABORTED'}, true, 'timeout'], [{response:{status:403}}, true, 'denied'],
    [{code: 'ERR_NETWORK'}, false, 'offline'], [{code:500}, true, 'unavailable']
  ]) {
    assert.equal(dashboardFailure(error, online), state)
    for (const labels of [zh, en, ja]) assert.ok(labels[state])
  }
})
