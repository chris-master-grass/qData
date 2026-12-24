import assert from 'node:assert/strict'
import {createRequire} from 'node:module'
import {readFileSync} from 'node:fs'
import {qualityLabels} from '../../qdata-ui/src/views/da/quality/labels.js'
import {reportWorkbook, summarize} from '../../qdata-ui/src/views/da/quality/qualityTaskLog/report.js'
import {qualityBadge} from '../../qdata-ui/src/views/da/asset/cardQuality.mjs'
const xlsx=createRequire(new URL('../../qdata-ui/package.json',import.meta.url))('xlsx')
const labels=qualityLabels('zh-CN')
const rows=JSON.parse(readFileSync(process.argv[2],'utf8')).map(r=>({
  taskLogId:String(r.run_id), tableName:r.obj, ruleName:r.name, total:r.n, problemTotal:r.bad,
  proportion:Math.round(10000*r.bad/r.n)/100, columnName:['depth_m','depth_m','district','active'][r.id],
  rule:JSON.stringify({warningLevel:r.severity,evaluateName:r.name,
    suggestion:['核实探头离线时段','复核量程上限','补录分区','核对启停状态'][r.id]})
}))
assert.deepEqual(summarize(rows),{checks:10,problems:2,counts:[0,1,1,0]})
const log={id:7402,qualityId:74,name:'青溪断面与闸门日检',successFlag:'0',score:80}
const book=reportWorkbook(xlsx,log,rows,labels)
xlsx.writeFile(book,process.argv[3])
const reopened=xlsx.readFile(process.argv[3])
const sheets=reopened.SheetNames.map(n=>xlsx.utils.sheet_to_json(reopened.Sheets[n],{header:1}))
assert.equal(sheets[0][6][1],80)
assert.equal(sheets[1].length,5)
assert.deepEqual(sheets[2].slice(1).map(r=>r[7]),['告警','严重'])
const badge=status=>qualityBadge(4,{...log,successFlag:status,assetId:4,logId:log.id},(key,fallback)=>fallback??'分')
assert.equal(badge('0').text,'80.00分')
assert.equal(badge('1').text,'评测失败')
console.log('Report OK 7402, 10 checks, 2 exceptions, 80.00, failed state cleared')
