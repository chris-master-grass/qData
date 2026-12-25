<!--
  Copyright © 2025-present Jiangsu Qiantong Technology Co., Ltd.

  This file is part of qData Data Middle Platform (Open Source Edition).

  qData is licensed under Apache License 2.0 with additional qData terms.
  You may use qData for commercial purposes, but you may not remove, hide,
  modify, or replace the qData logo, copyright notices, license notices,
  or attribution information without a separate commercial license.

  White-label use, OEM distribution, rebranding, or presenting qData as
  another product requires separate commercial authorization from
  Jiangsu Qiantong Technology Co., Ltd.

  Business License: https://community.qdata.tech/business/policy.html
  See the LICENSE file in the project root for full license information.
-->

<template>
  <section class="scope" v-loading="loading">
    <header>
      <strong>{{ title }}</strong>
      <el-button link type="primary" @click="expanded = !expanded">
        {{ factTableComment || '选择问数范围' }}
        {{ dimensionTableNames.length ? ' + ' + dimensionTableNames.length + ' 张表' : '' }}
        {{ expanded ? '收起' : '展开' }}
      </el-button>
      <slot name="extra" />
    </header>
    <div v-if="expanded && disabled" class="details">
      <span>{{ current?.sourceName }} · {{ current?.name }} · {{ [factTableName, ...dimensionTableNames].join(' / ') }}</span>
      <span v-if="saved.fields">{{ saved.fields.join('、') }}</span>
      <small>范围已锁定，调整表或字段请新建对话。</small>
    </div>
    <template v-else-if="expanded">
      <el-empty v-if="!loading && !catalog.length" :image-size="42" description="暂无可用数据范围">
        <el-button @click="load">重新加载</el-button>
      </el-empty>
      <div v-else class="details">
        <div class="choices">
          <el-select v-model="source" placeholder="业务数据源" filterable @change="chooseSource">
            <el-option v-for="[key,name] in sources" :key="key" :label="name" :value="key" />
          </el-select>
          <el-select v-model="dataset" placeholder="数据集" filterable @change="chooseDataset">
            <el-option v-for="d in options" :key="d.id" :value="d.id" :label="d.name" />
          </el-select>
          <el-select v-model="root" placeholder="主表" filterable @change="chooseRoot">
            <el-option v-for="t in roots" :key="t.name" :value="t.name" :label="t.label+' · '+t.name" />
          </el-select>
          <el-checkbox v-if="legacy && tables.length > 1" v-model="district" @change="publish">
            {{ tables[1].label }}
          </el-checkbox>
          <el-select v-else-if="available.length" :model-value="null" placeholder="添加关联表" @change="addEdge">
            <el-option v-for="e in available" :key="e.id" :label="describe(e)" :value="e.id" />
          </el-select>
        </div>
        <div v-if="edges.length" class="relations">
          <el-tag v-for="(e,i) in edges" :key="e.id" closable @close="removeEdge(i)">{{ describe(e) }}</el-tag>
        </div>
        <el-select v-if="root && !legacy" v-model="fields" multiple filterable collapse-tags
          collapse-tags-tooltip :multiple-limit="64" placeholder="选择可用于指标、时间和筛选的字段" @change="publish">
          <el-option-group v-for="t in selectedTables" :key="t.name" :label="t.label">
            <el-option v-for="f in t.fields" :key="t.name+'.'+f.name" :value="t.name+'.'+f.name"
                       :label="f.label+' · '+t.name+'.'+f.name" />
          </el-option-group>
        </el-select>
        <small v-if="root && !legacy">已选 {{ fields.length }} 个字段。关联使用已授权的键，移除关系会同步移除后续关联。</small>
      </div>
    </template>
  </section>
</template>

<script setup>
import { computed, ref, onMounted } from 'vue'
import { ChatConversationApi } from '@/api/ai/chat/conversation'

const props = defineProps({
  title: String, disabled: Boolean, factTableName: String, factTableComment: String,
  dimensionTableNames: Array, associations: String
})
const emit = defineEmits(['confirm'])
const expanded = ref(!props.disabled)
const loading = ref(false)
const catalog = ref([])
const source = ref('')
const dataset = ref('')
const root = ref('')
const edges = ref([])
const fields = ref([])
const district = ref(false)
const saved = computed(() => {
  try { return JSON.parse(props.associations || '{}') || {} } catch { return {} }
})
const sources = computed(() => [...new Map(catalog.value.map(d => [d.source,d.sourceName]))])
const options = computed(() => catalog.value.filter(d => d.source === source.value))
const current = computed(() => catalog.value.find(d => d.id === (props.disabled ? saved.value.datasetId || 'legacy' : dataset.value)))
const legacy = computed(() => dataset.value === 'legacy')
const tables = computed(() => current.value?.definition.tables || [])
const roots = computed(() => legacy.value ? tables.value.slice(0,1) : tables.value)
const names = computed(() => [root.value,...edges.value.map(e => e.to)])
const selectedTables = computed(() => tables.value.filter(t => names.value.includes(t.name)))
const available = computed(() => (current.value?.definition.edges || []).filter(e =>
  names.value.includes(e.from) && !names.value.includes(e.to)))
const describe = e => e.keys.map(k => e.from+'.'+k.left+' = '+e.to+'.'+k.right).join(' 且 ')

function publish() {
  const ready = root.value && (legacy.value || fields.value.length)
  emit('confirm', {
    datasourceId: ready ? source.value : '',
    factTableName: ready ? root.value : '',
    factTableComment: ready ? tables.value.find(t => t.name === root.value)?.label : '',
    dimensionTableNames: legacy.value ? (district.value ? [tables.value[1].name] : []) : names.value.slice(1),
    tableCommentMap: Object.fromEntries(tables.value.map(t => [t.name,t.label])),
    associations: legacy.value ? '[]' : JSON.stringify({datasetId:dataset.value,fields:fields.value,joins:edges.value.map(e => e.id)})
  })
}

function chooseSource() {
  dataset.value = options.value.length === 1 ? options.value[0].id : ''
  chooseDataset()
}
function chooseDataset() {
  root.value = roots.value.length === 1 ? roots.value[0].name : ''
  chooseRoot()
}
function chooseRoot() {
  district.value = false
  edges.value = []
  fields.value = []
  publish()
}
function addEdge(id) {
  const edge = available.value.find(e => e.id === id)
  if (edge && edges.value.length < 5) edges.value.push(edge)
  publish()
}
function removeEdge(i) {
  edges.value.splice(i)
  fields.value = fields.value.filter(k => names.value.includes(k.split('.')[0]))
  publish()
}
let request = 0
async function load() {
  const seq = ++request
  loading.value = true
  try {
    const res = await ChatConversationApi.catalog()
    if (seq === request) catalog.value = res.data || []
  } catch {
    if (seq === request) catalog.value = []
  } finally {
    if (seq === request) loading.value = false
  }
}
onMounted(load)
</script>

<style scoped>
.scope { padding: 12px 20px; background: white; border-bottom: 1px solid #e6ecf4; }
header, .relations { display:flex; gap:12px; flex-wrap:wrap; align-items:center; }
header strong { max-width:48%; overflow:hidden; white-space:nowrap; text-overflow:ellipsis; }
.details { display:grid; gap:10px; margin-top:12px; overflow-wrap:anywhere; max-height:30vh; overflow:auto; }
.choices { display:grid; grid-template-columns:repeat(auto-fit,minmax(170px,1fr)); gap:10px; }
small { color:#536681; }
</style>
