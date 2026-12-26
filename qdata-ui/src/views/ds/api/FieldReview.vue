<template>
  <el-dialog v-model="visible" title="API 字段审核" width="85%" destroy-on-close>
    <div v-loading="busy" v-if="info">
      <el-descriptions :column="4" border>
        <el-descriptions-item label="API">{{ api.name }}</el-descriptions-item>
        <el-descriptions-item label="版本">{{ info.apiVersion }}</el-descriptions-item>
        <el-descriptions-item label="数据源">{{ info.config.sourceId }}</el-descriptions-item>
        <el-descriptions-item label="审核">{{ states[state] || '待配置' }}</el-descriptions-item>
      </el-descriptions>
      <pre style="white-space:pre-wrap;overflow-wrap:anywhere">{{ info.config.sqlText || info.config.tableName }}</pre>
      <el-alert v-if="info.originError" type="error" :title="info.originError" :closable="false" />
      <el-alert v-if="online" title="修改或撤销审核前请先将服务下线" :closable="false" />
      <el-table :data="rows" border>
        <el-table-column label="返回字段" prop="alias" />
        <el-table-column v-if="rows.some(r=>r.database)" label="来源库" prop="database" />
        <el-table-column v-for="(label,key) in sources" :key="key" :label="label">
          <template #default="{row}"><el-input v-model.trim="row[key]" disabled /></template>
        </el-table-column>
        <el-table-column label="输出方式">
          <template #default="{row}">
            <el-select v-model="row.decision" :disabled="locked" placeholder="选择方式">
              <el-option label="公开" value="PUBLIC" /><el-option label="脱敏" value="MASK" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="数据分类">
          <template #default="{row}">
            <el-select v-if="row.decision==='MASK'" v-model="row.categoryId" :disabled="locked" filterable>
              <el-option v-for="c in info.categories" :key="c.id" :label="c.name" :value="String(c.id)" />
            </el-select>
          </template>
        </el-table-column>
      </el-table>
      <div style="margin:16px 0">
        <template v-if="!locked">
          <el-button v-hasPermi="['ds:api:edit']" @click="save(false)" :disabled="busy">保存映射</el-button>
          <el-button v-hasPermi="['ds:api:edit']" type="primary" @click="save(true)" :disabled="busy || !!info.originError">提交审核</el-button>
        </template>
        <template v-if="!online && ['SUBMITTED','APPROVED'].includes(state)">
          <el-button v-if="state==='SUBMITTED'" v-hasPermi="['ds:api:review']" type="success" @click="decide(true)" :disabled="busy">审核生效</el-button>
          <el-button v-hasPermi="['ds:api:review']" type="danger" @click="decide(false)" :disabled="busy">撤销审核</el-button>
        </template>
      </div>
      <el-table :data="info.history" max-height="260" border>
        <el-table-column type="expand"><template #default="{row}">
          <div v-for="m in JSON.parse(row.mapping)" :key="m.alias" style="padding:4px 16px">
            {{ m.database ? m.database + '.' : '' }}{{ m.schema }}.{{ m.table }}.{{ m.column }} → {{ m.alias }} · {{ m.decision==='MASK'?'脱敏 / 分类 '+m.categoryId:'公开' }}
          </div>
        </template></el-table-column>
        <el-table-column prop="policyVersion" label="策略版本" min-width="300" />
        <el-table-column prop="apiVersion" label="API 版本" />
        <el-table-column label="操作"><template #default="{row}">{{ states[row.action] }}</template></el-table-column>
        <el-table-column prop="actorId" label="操作人 ID" />
        <el-table-column prop="createdAt" label="操作时间" width="190" />
      </el-table>
    </div>
  </el-dialog>
</template>

<script setup>
import { ref, computed } from 'vue'
import request from '@/utils/request'
import { ElMessageBox } from 'element-plus'
const emit = defineEmits(['changed'])
const visible = ref(false), busy = ref(false), info = ref(), api = ref(), rows = ref([])
const states = {DRAFT:'草稿', SUBMITTED:'待审核', APPROVED:'已生效', REVOKED:'已撤销', INVALIDATED:'配置已修改'}
const sources = {schema:'来源库或模式', table:'来源表', column:'来源字段'}
const state = computed(() => info.value.history[0]?.action)
const online = computed(() => String(info.value.status)==='1')
const locked = computed(() => online.value || ['SUBMITTED','APPROVED'].includes(state.value))
async function open(row) {
  api.value = row
  const { data } = await request({ url:'/ds/api/'+row.id+'/review' })
  info.value = data
  const previous = JSON.parse(data.history[0]?.mapping || '[]')
  rows.value = data.fields.map(({fieldName:alias}) => {
    const prior = state.value==='INVALIDATED' ? null : previous.find(m => m.alias===alias)
    return {alias, schema:data.config.dbName, table:data.config.tableName, column:alias,
      ...prior, ...(locked.value ? {} : {database:undefined, ...data.origins?.[alias]}), categoryId:prior?.categoryId ? String(prior.categoryId) : undefined}
  })
  visible.value = true
}
async function change(path, body) {
  busy.value = true
  try {
    await request({url:'/ds/api/'+api.value.id+'/'+path,method:'post',data:{...body,revision:info.value.revision}})
    await open(api.value)
    emit('changed')
  } finally { busy.value=false }
}
function save(submit) {
  const mapping = rows.value.map(({categoryId,...m}) => m.decision==='MASK' ? {...m,categoryId} : m)
  return change('mapping',{mapping,submit})
}
async function decide(approve) {
  await ElMessageBox.confirm(approve?'确认已核对字段来源和输出方式，允许该版本生效？':'确认撤销该版本？',api.value.name)
  await change('decision',{approve})
}
defineExpose({open})
</script>
