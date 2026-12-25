import test from 'node:test'
import assert from 'node:assert/strict'
import {qualityLabels} from '../../qdata-ui/src/views/da/quality/labels.js'
test('质量明细区分七类诊断和对账状态，中英日均有独立说明', () => {
  for (const locale of ['zh-CN','en-US','ja-JP']) {
    const names = qualityLabels(locale).reasons
    const codes = ['MISMATCH','NO_COUNTERPART','DUPLICATE_COUNTERPART','INVALID_VALUE',
      'INVALID_REFERENCE','MISSING_KEY','OUTLIER','pending','conflict']
    assert.ok(codes.every(code => names[code]?.trim()))
    assert.equal(new Set(codes.map(code => names[code])).size,codes.length)
  }
})
