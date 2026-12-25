import { chromium } from 'playwright'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createServer } from 'node:http'
import { once } from 'node:events'

export async function open(config) {
  const root = 'qdata-ui/dist'
  const server = createServer(async (req,res) => {
    const u = new URL(req.url, 'http://127.0.0.1')
    try {
      if (/^\/prod-(api|ai)\//.test(u.pathname)) {
        const port = u.pathname.startsWith('/prod-ai/') ? config.ai : config.main
        const path = u.pathname.replace(/^\/prod-\w+\/+/, '/')
        const headers = new Headers(req.headers)
        for (const name of ['connection','host','content-length','accept-encoding','transfer-encoding','origin']) headers.delete(name)
        const upstream = await fetch('http://127.0.0.1:'+port+path+u.search, {
          headers, method:req.method, redirect:'manual',
          body:['HEAD','GET'].includes(req.method) ? undefined : req, duplex:'half'
        })
        res.writeHead(upstream.status,{'content-type':upstream.headers.get('content-type') || 'application/json'})
        for await (const chunk of upstream.body || []) res.write(chunk)
        return res.end()
      }
      const file = u.pathname.split('/').at(-1)
      const type = {js:'text/javascript',css:'text/css',svg:'image/svg+xml',png:'image/png',json:'application/json'}
      const ext = file.split('.').pop()
      const content = readFileSync(join(root,file.includes('.') ? u.pathname : 'index.html'))
      res.writeHead(200,{'content-type':file.includes('.') ? type[ext] || 'application/octet-stream':'text/html;charset=utf-8'})
      res.end(content)
    } catch { res.writeHead(404);res.end() }
  })
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  const origin = 'http://127.0.0.1:'+server.address().port
  const browser = await chromium.launch()
  const page = await browser.newPage({locale:'zh-CN',viewport:{width:1600,height:970},timezoneId:'Asia/Shanghai'})
  await page.context().addCookies([{name:'Admin-Token',value:config.admin,url:origin}])
  await page.route('**/*',route => route.request().url().startsWith(origin+'/') ? route.continue() : route.abort())
  page.setDefaultTimeout(9000)
  const goto = path => page.goto(origin+path,{waitUntil:'domcontentloaded'})
  const button = (name,parent=page) => parent.getByRole('button',{name,exact:true}).last()
  const field = (label,parent=page) => parent.locator('.el-form-item:visible').filter({has:page.locator('.el-form-item__label').filter({hasText:label})}).last()
  const dialog = page.locator('.el-dialog:visible').last()
  const choose = async (loc,name) => {
    await loc.click()
    await page.locator('.el-select-dropdown__item:visible').getByText(name,{exact:true}).first().click()
  }
  const api = async (path,body,method=body?'POST':'GET') => {
    const result = await page.request.fetch(origin+'/prod-api'+path,{method,data:body,headers:{Authorization:'Bearer '+config.admin,'Accept-Language':'zh-CN'}})
    const json = await result.json()
    assert.equal(json.code,200,path+' '+json.msg)
    return json.data
  }
  return {page,goto,button,field,dialog,choose,api,close:async()=>{await browser.close(); server.close()}}
}
