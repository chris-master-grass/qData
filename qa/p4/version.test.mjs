import assert from 'node:assert/strict'
import test from 'node:test'
import {versionFilter} from '../../qdata-ui/src/views/meta/versionFilter.mjs'
test('组合筛选保留来源与数据源，已发布和工作版本使用各自的字段',()=>{
  const base={datasourceId:1,sourceSystemId:4,tableName:'DWD_STATION_WATER_MONTH_REPORT_WIDE'}
  for (const key of ['version','releasedVersion']) {
    for(const [input,expected] of [['v0.0.1',1],['1.2.3',1002003],['1002003',1002003],['1.1000.0',-1],['2147483648',-1]]) {
      const initial={...base,[key]:input}
      assert.deepEqual(versionFilter(initial,key),{...base,[key]:expected})
      assert.equal(initial[key],input)
    }
    assert.deepEqual(versionFilter({...base,[key]:''},key),base)
  }
})
