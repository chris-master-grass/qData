import {readFileSync} from 'node:fs'
import {execFileSync} from 'node:child_process'
import {open} from './driver.mjs'
import {reconcile} from './dashboard.mjs'
import {verify as quality} from './quality.mjs'
import {verify as services} from './services.mjs'
import {verify as analysis} from './analysis.mjs'
import {verify as metadata} from './metadata.mjs'

const config=JSON.parse(readFileSync(0,'utf8'))
function sql(input) {
  return execFileSync('docker',['exec','-i',config.cid,'sh','-ec',
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot --default-character-set=utf8mb4 -N qdata'],
    {input,encoding:'utf8'}).trim()
}

for (const test of [analysis,reconcile,quality,services,metadata]) {
  const driver=await open(config)
  try {
    await test(driver,sql)
  } finally {
    await driver.close()
  }
}
