import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {open} from './driver.mjs'
import {debug,legacy} from './services.mjs'

const driver=await open(JSON.parse(readFileSync(0,'utf8')))
try {
  for(const spec of legacy) {
    const result=await debug(driver,spec)
    if(spec.id===11) assert.deepEqual(result,[])
    else {
      assert.equal(result.total,1)
      for(const [key,value] of Object.entries(spec.params)) assert.equal(result.data[0][key],value)
    }
    console.log('FIX-47 browser documentation and debug OK',spec.id)
  }
} finally {
  await driver.close()
}
