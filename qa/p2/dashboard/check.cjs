const pw=require('playwright')
const assert=require('node:assert/strict')
;(async()=>{
 const browser=await pw.chromium.launch({executablePath:process.env.CHROMIUM_PATH,args:['--no-sandbox']})
 try {
 const p=await browser.newPage({viewport:{width:1640,height:1000}})
 let errors=[]
 p.on('pageerror',e=>{console.log('pageerror',e.message);errors.push(e.message)})
 p.on('console',m=>{if(m.type()==='error')console.log('console',m.text().slice(0,180))})
 await p.route('**/*',route=>route.request().url().startsWith('http://127.0.0.1:39194/')?route.continue():route.abort())
 await p.goto('http://127.0.0.1:39194/p2.html')
 await p.waitForFunction(()=>window.values && values().length===2)
 await p.waitForTimeout(1300)
 const data=await p.evaluate(()=>values())
 console.log(data)
 assert.deepEqual(data,[[[6,3,0,9,11,8,4],[0,1,0,1,2,0,1],[6,4,0,10,13,8,5]],[[3,2,0,4,5,4,2],[2,1,0,3,4,3,1],[88,43,0,174,212,126,62]]])
 await p.locator('.module-9').locator('xpath=../..').screenshot({path:'trends.png'})
 for(const locale of ['zh-CN','en-US','ja-JP']){
   await p.evaluate(lang=>i18n.global.locale.value=lang,locale)
   await p.waitForTimeout(150)
   assert.equal(await p.locator('.entrance-item').count(),5)
   for(let i=0;i<5;i++){
     await p.locator('.entrance-item').nth(i).click({timeout:1800})
     await p.waitForFunction(i=>router.currentRoute.value.path===paths[i],i)
   }
   console.log(locale,await p.locator('.entrance-item').allTextContents())
 }
 await p.evaluate(()=>i18n.global.locale.value='zh-CN')
 for (const project of [72,73]){await p.evaluate(id=>actor.projectId=id,project);await p.waitForTimeout(80)}
 await p.waitForTimeout(700)
 assert.deepEqual(await p.locator('.module-item-t-l span').allTextContents(),['0','0','0','0','0'])
 for(const [id,t] of [[75,'查询超时'],[76,'无权限']]){
   await p.evaluate(id=>actor.projectId=id,id)
   await p.waitForFunction(t=>document.body.innerText.includes(t),t)
   await p.getByText('重试',{exact:true}).first().click()
 }
 await p.evaluate(()=>actor.projectId=71)
 await p.context().setOffline(true)
 await p.getByText('网络已断开').first().waitFor({timeout:3500})
 await p.context().setOffline(false)
 await p.waitForFunction(()=>window.values().length===2)
 assert.deepEqual(errors,[])
 console.log('PASS')
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)})
