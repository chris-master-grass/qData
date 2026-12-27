import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
import { open } from './driver.mjs'

const driver = await open(JSON.parse(readFileSync(0, 'utf8')))
try {
  await driver.goto('/ds/api')
  const pending = driver.page.getByText('待字段审核', { exact: true })
  await pending.nth(2).waitFor({ state: 'visible' })
  assert.equal(await pending.count(), 3)
  console.log('Three unreviewed API definitions marked in production UI')
} finally {
  await driver.close()
}
