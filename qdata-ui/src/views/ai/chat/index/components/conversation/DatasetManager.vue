<template>
  <el-button class="catalog-button" text type="primary" @click="open">管理问数数据集</el-button>
  <el-dialog v-model="visible" title="问数数据集" width="min(1080px, 94vw)" append-to-body destroy-on-close>
    <div v-loading="busy" class="datasets">
      <template v-if="!draft">
        <div class="toolbar">
          <span>同一数据集的角色共享下列字段范围。需要不同字段时，请分别建立数据集。</span>
          <el-button type="primary" :disabled="!overview.sources.length" @click="edit()">新建数据集</el-button>
        </div>
        <el-table :data="overview.datasets" border empty-text="当前项目还没有问数数据集">
          <el-table-column prop="name" label="数据集" min-width="145"/>
          <el-table-column label="只读数据源" min-width="130">
            <template #default="{row}">{{ display(overview.sources,row.source) }}</template>
          </el-table-column>
          <el-table-column label="范围" width="140">
            <template #default="{row}">{{ row.definition.tables.length }} 张表 · {{ row.definition.edges.length }} 个关联</template>
          </el-table-column>
          <el-table-column label="可见角色" min-width="138">
            <template #default="{row}">{{ row.roles.map(id=>display(overview.roles,id)).join('、') }}</template>
          </el-table-column>
          <el-table-column label="状态" width="88">
            <template #default="{row}"><el-tag :type="row.enabled?'success':'info'">{{ row.enabled?'启用':'停用' }}</el-tag></template>
          </el-table-column>
          <el-table-column label="操作" width="130">
            <template #default="{row}">
              <el-button link type="primary" @click="edit(row)">编辑</el-button>
              <el-button link :type="row.enabled?'danger':'primary'" @click="toggle(row)">{{ row.enabled?'停用':'启用' }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <el-form v-else label-position="top" @submit.prevent>
        <div class="pair">
          <el-form-item label="数据集名称" required><el-input v-model.trim="draft.name" placeholder="如 青溪水位分析" maxlength="100" /></el-form-item>
          <el-form-item label="业务数据源" required>
            <el-select v-model="draft.source" filterable placeholder="选择项目只读数据源" @change="changeSource">
              <el-option v-for="s in overview.sources" :key="s.id" :label="s.name" :value="s.id"/>
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="可见角色" required>
          <el-select v-model="draft.roles" multiple filterable placeholder="选择授权角色">
            <el-option v-for="r in overview.roles" :key="r.id" :label="r.name" :value="r.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="允许问数的表" required>
          <el-select :model-value="names" multiple filterable placeholder="从可读目录中选表" @change="chooseTables">
            <el-option v-for="t in Object.keys(columns)" :key="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-tabs v-if="names.length" v-model="active">
          <el-tab-pane v-for="t in draft.definition.tables" :key="t.name" :name="t.name" :label="t.name">
            <div class="pair">
              <el-form-item label="表中文名"><el-input v-model.trim="t.label" maxlength="100" /></el-form-item>
              <el-form-item label="允许访问的字段（包含关联键）" required>
                <el-select :model-value="t.fields.map(f=>f.name)" multiple filterable collapse-tags collapse-tags-tooltip
                  @change="items=>chooseFields(t,items)">
                  <el-option v-for="key in Object.keys(columns[t.name] || {})" :key="key" :value="key"/>
                </el-select>
              </el-form-item>
            </div>
            <el-table :data="t.fields" border max-height="260" empty-text="选择允许访问的字段后，配置中文名与用途">
              <el-table-column label="字段" prop="name" />
              <el-table-column label="字段中文名" min-width="155">
                <template #default="{row}"><el-input v-model.trim="row.label" maxlength="100"/></template>
              </el-table-column>
              <el-table-column label="类型" min-width="115">
                <template #default="{row}">
                  <el-select v-if="columns[t.name]?.[row.name]==='text'" v-model="row.type">
                    <el-option label="文本" value="text"/><el-option label="区域" value="region"/>
                  </el-select>
                  <span v-else>{{ {date:'日期',number:'数值'}[columns[t.name]?.[row.name]] || '已不可用' }}</span>
                </template>
              </el-table-column>
              <el-table-column label="用途" min-width="155">
                <template #default="{row}">
                  <el-select v-model="row.usage" placeholder="指标与维度">
                    <el-option label="维度" value="dimension"/><el-option label="指标" value="metric"/>
                    <el-option label="指标与维度" value="both"/>
                  </el-select>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
        <div class="toolbar">
          <strong>表关系 · 左表多条记录关联右表唯一记录</strong>
          <el-button :disabled="names.length<2" @click="addEdge">添加关系</el-button>
        </div>
        <section class="edge" v-for="(edge,i) in draft.definition.edges" :key="edge.id">
          <div class="relation">
            <el-select v-model="edge.from" placeholder="左表" @change="resetKeys(edge)">
              <el-option v-for="n in names" :value="n" :key="n" :disabled="n===edge.to"/>
            </el-select>
            <span>关联</span>
            <el-select v-model="edge.to" placeholder="右表" @change="resetKeys(edge)">
              <el-option v-for="n in names" :value="n" :key="n" :disabled="n===edge.from"/>
            </el-select>
            <el-button link type="danger" @click="draft.definition.edges.splice(i,1)">删除关系</el-button>
          </div>
          <div class="relation" v-for="(key,j) in edge.keys" :key="j">
            <el-select v-model="key.left" placeholder="左表字段">
              <el-option v-for="f in fields(edge.from)" :key="f.name" :value="f.name"/>
            </el-select>
            <span>=</span>
            <el-select v-model="key.right" placeholder="右表字段">
              <el-option v-for="f in fields(edge.to)" :key="f.name" :value="f.name"/>
            </el-select>
            <el-button link :disabled="edge.keys.length===1" @click="edge.keys.splice(j,1)">移除键</el-button>
          </div>
          <el-button link type="primary" :disabled="edge.keys.length>=4" @click="edge.keys.push({})">增加关联键</el-button>
        </section>
        <el-switch v-model="draft.enabled" active-text="启用数据集"/>
        <p>修改表、字段或关联后，旧会话会重新核对授权范围。停用后无法查询和下载。</p>
      </el-form>
    </div>
    <template #footer>
      <el-button :disabled="busy" @click="draft ? draft=null : visible=false">{{ draft?'返回列表':'关闭' }}</el-button>
      <el-button type="primary" v-if="draft" :loading="busy" @click="save">保存数据集</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatConversationApi as api } from '@/api/ai/chat/conversation'
const emit=defineEmits(['changed'])
const visible=ref(false), busy=ref(false), active=ref('')
const overview=ref({sources:[],roles:[],datasets:[]})
const draft=ref(null), columns=ref({})
const names=computed(()=>draft.value?.definition.tables.map(t=>t.name) || [])
const fields=name=>draft.value.definition.tables.find(t=>t.name===name)?.fields || []
const display=(list,id)=>list.find(o=>o.id===id)?.name || '不可用（'+id+'）'
async function run(fn) {
  if(busy.value) return
  busy.value=true
  try { await fn() } finally { busy.value=false }
}
async function load() {
  overview.value=(await api.overview()).data
  draft.value=null
}
function open() {
  return run(async()=>{ await load(); visible.value=true })
}
async function loadColumns(id) {
  columns.value={}
  if(id) columns.value=(await api.columns(id)).data
}
function edit(row) {
  return run(async()=>{
    await loadColumns(row?.source)
    draft.value=row ? JSON.parse(JSON.stringify(row)) :
      {source:'',name:'',roles:[],enabled:false,definition:{tables:[],edges:[]}}
    active.value=names.value[0] || ''
  })
}
function changeSource(id) {
  draft.value.definition={tables:[],edges:[]}
  return run(()=>loadColumns(id))
}
function chooseTables(items) {
  const def=draft.value.definition
  def.tables=items.map(name=>def.tables.find(t=>t.name===name) || {name,label:name,fields:[]})
  def.edges=def.edges.filter(e=>items.includes(e.from)&&items.includes(e.to))
  if(!items.includes(active.value)) active.value=items[0] || ''
}
function chooseFields(table,items) {
  table.fields=items.map(name=>{
    const type=columns.value[table.name][name]
    return table.fields.find(f=>f.name===name) || {name,label:name,type,usage:type==='number'?'metric':'dimension'}
  })
}
function addEdge() {
  const edges=draft.value.definition.edges
  let n=1
  while(edges.some(e=>e.id==='join_'+n)) n++
  edges.push({id:'join_'+n,from:names.value[0],to:names.value[1],keys:[{}]})
}
function resetKeys(edge) { edge.keys=[{}] }
async function commit(change) {
  await change()
  emit('changed')
  await load()
  ElMessage.success('问数范围已更新')
}
function save() {
  const d=draft.value
  if(!d.name || !d.roles.length || !d.source || !names.value.length ||
      d.definition.tables.some(t=>!t.label || !t.fields.length || t.fields.some(f=>!f.label || !columns.value[t.name]?.[f.name]))) {
    return ElMessage.warning('请填写名称、角色，并为每张表选择可用字段和中文名')
  }
  if(d.definition.edges.some(e=>e.from===e.to || e.keys.some(k=>!k.left || !k.right ||
      !fields(e.from).some(a=>a.name===k.left && fields(e.to).some(b=>b.name===k.right && b.type===a.type))))) {
    return ElMessage.warning('请选择两侧已授权且类型一致的关联键')
  }
  return run(()=>commit(()=>api.saveDataset(d)))
}
async function toggle(row) {
  await ElMessageBox.confirm('确认'+(row.enabled?'停用':'启用')+'「'+row.name+'」？','数据集访问范围')
  return run(()=>commit(()=>row.enabled?api.disableDataset(row.id):api.saveDataset({...row,enabled:true})))
}
</script>
<style scoped>
.catalog-button{width:100%;margin:6px 0 0!important}
.datasets{max-height:63vh;overflow:auto;padding:0 12px}
.toolbar,.relation{display:flex;align-items:center;justify-content:space-between;gap:12px;margin:12px 0}
.pair{display:grid;grid-template-columns:1fr 1fr;gap:16px}
.edge{background:var(--el-fill-color-lighter);padding:4px 16px 12px;margin-bottom:12px}
.relation>span{min-width:32px;text-align:center}
.relation button{min-width:70px}
@media(max-width:700px){.pair{grid-template-columns:1fr;gap:0}}
</style>
