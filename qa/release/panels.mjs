// Exercise the actual Vue setup functions without a DOM or application credentials.
import test from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {createRequire} from 'node:module'
import zh from '../../qdata-ui/src/locales/zh-CN/team/metadata.js'

const local = createRequire(new URL('../../qdata-ui/package.json', import.meta.url))
const {parse,compileScript,compileTemplate} = local('@vue/compiler-sfc')
const {transformSync} = local('esbuild')
const vue = local('vue')

function panel(path,props,services) {
  const filename = 'qdata-ui/src/views/'+path+'.vue'
  const {descriptor,errors} = parse(readFileSync(filename,'utf8'),{filename})
  assert.deepEqual(errors,[])
  const script = compileScript(descriptor,{id:path})
  assert.deepEqual(compileTemplate({id:path,filename,source:descriptor.template.content,
    compilerOptions:{bindingMetadata:script.bindings}}).errors,[])
  const {code} = transformSync(script.content,{format:'cjs',target:'node22'})
  function resolve(key) {
    if (key==='vue') return {...vue,onMounted:()=>{},getCurrentInstance:()=>({proxy:{useDict:()=>({})}})}
    if (key.endsWith('.vue')) return {}
    if (key.startsWith('@/locales/')) return zh
    if (key==='@/composables/useDefaultLang') return () => ({locale:vue.ref('zh-CN'),td:s=>s})
    assert.ok(key in services,'Unexpected dependency '+key)
    return services[key]
  }
  const component = {exports:{}}
  new Function('module','require',code)(component,resolve)
  return component.exports.default.setup(props,{emit(){},expose(){}})
}

test('提交公开映射时去掉原分类，已提交的版本锁定编辑', async () => {
  let sent
  const request = async ({url,data}) => {
    if (url.endsWith('/mapping')) { sent=data;return {} }
    return {data:{fields:[{fieldName:'level'}],config:{dbName:'basin',tableName:'readings'},
      status:'0',revision:'abc',history:[{action:sent?'SUBMITTED':'DRAFT',
      mapping:JSON.stringify([{alias:'level',column:'level',decision:'MASK',categoryId:76}])}]}}
  }
  const ui=panel('ds/api/FieldReview',{}, {'@/utils/request':request,'element-plus':{}})
  await ui.open({id:23})
  assert.equal(ui.rows.value[0].categoryId,'76')
  ui.rows.value[0].decision='PUBLIC'
  await ui.save(true)
  assert.equal(sent.revision,'abc')
  assert.ok(sent.submit && !('categoryId' in sent.mapping[0]))
  assert.ok(ui.locked.value)
})

test('历史分页保留基准，比较摘要显示两侧字段数、执行方式和可空性',async () => {
  const make = id => ({id,complete:true,tableId:7,version:'V'+id,snapshotSize:id+3,
    collectionMode:'1',executionMode:id===1?'MANUAL':'QUARTZ',dataType:'2'})
  const api={
    async listTableVersions({pageNum}) {return {data:{total:50,rows:[make(pageNum)]}}},
    async compareVersions({baseLogId,targetLogId}) {
      return {data:{base:make(baseLogId),target:make(targetLogId),changes:[]}}
    }
  }
  const ui=panel('meta/unreleased/structured/table/detail/VersionManagement',
    {detail:{id:7},released:false},{'@/api/mc/unreleased/table':api})
  await new Promise(resolve=>setImmediate(resolve))
  ui.base.value=1
  await ui.findVersions(2)
  assert.deepEqual(ui.choices.value.map(v=>v.id),[1,2])
  ui.target.value=2
  await vue.nextTick()
  await ui.compare()
  const byLabel=Object.fromEntries(ui.summary.value.map(r=>[r.label,[r.base,r.target]]))
  assert.deepEqual(byLabel['字段数量'],[4,5])
  assert.deepEqual(byLabel['执行方式'],['手动','Quartz'])
  assert.equal(ui.flag('0','nullableFlag'),'是')
  assert.equal(ui.flag('0','pkFlag'),'否')
  assert.equal(ui.flag(null,'fkFlag'),'—')
  ui.target.value=3
  await vue.nextTick()
  assert.equal(ui.summary.value,null)
})

test('分类数字跳转仅生效字段，敏感清单支持 L1 至 L4 和路由切换', async () => {
  const route=vue.reactive({path:'',fullPath:'',query:{}})
  const router={push(target){Object.assign(route,target,{fullPath:target.path+'?'+new URLSearchParams(target.query)})}}
  const nav={useRoute:()=>route,useRouter:()=>router}
  const category=panel('dg/safety/dataCategory/index',{},{
    'vue-router':nav,'@/utils/request':async()=>({data:{1:96,3:96,4:97}}),
    '@/utils/permission':{checkPermi:()=>true},
    '@/api/dg/safety/dataCategory/dataCategory.js':{},
    '@/api/dg/safety/dataCategory/dataCategoryCat.js':{},
    '@/api/dg/dataLevel/dataLevel':{listAllDataLevel:async()=>({data:[]})},
    '@/api/dg/safety/desensitizeRules':{listDesensitizeRules:async ({dataCategoryId})=>{
      assert.equal(dataCategoryId,76)
      return {data:{rows:[{id:96},{id:97}],total:2}}
    }}
  })
  category.handleMapping({id:76})
  await new Promise(resolve=>setImmediate(resolve))
  assert.equal(category.ruleRows.value.length,2)
  assert.equal(category.matches.value['4'],97)
  category.openSensitive({id:76})
  assert.equal(route.path,'/da/security/sensitiveList')
  const list=panel('dg/safety/sensitiveList/index',{},{
    'vue-router':nav,'@/api/dg/safety/DgDesensitizeList':{},'@/api/dg/safety/dataCategory/dataCategory':{}
  })
  assert.deepEqual(list.tableStore.params,{dataCategoryId:76,effectiveOnly:true})
  assert.deepEqual(list.searchStore.items.find(i=>i.prop==='levelCode').component.options.map(i=>i.value),
    ['L1','L2','L3','L4'])
  category.openSensitive({id:77})
  await vue.nextTick()
  assert.equal(list.tableStore.params.dataCategoryId,77)
})
