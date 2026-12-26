<template>
  <el-dialog v-model="visible" :title="published ? '撤销发布' : '发布到数据集市'" width="560px" append-to-body destroy-on-close>
    <el-form v-if="!published" label-width="125px" :model="form" ref="editor">
      <el-form-item label="挂载集市类目" prop="categoryId" required>
        <el-select v-model="form.categoryId" filterable>
          <el-option v-for="c in categories" :key="c.id" :value="c.id" :label="c.name + ' · ' + c.code" />
        </el-select>
      </el-form-item>
      <el-form-item label="集市展示名称" prop="displayName" :rules="textRules">
        <el-input v-model.trim="form.displayName" maxlength="128" show-word-limit />
      </el-form-item>
      <el-form-item v-for="[key,label,choices] in options" :key="key" :label="label" :prop="key" required>
        <el-select v-model="form[key]">
          <el-option v-for="(name,code) in choices" :key="code" :label="name" :value="code" />
        </el-select>
      </el-form-item>
      <el-form-item label="集市展示说明" prop="description" :rules="textRules">
        <el-input v-model.trim="form.description" type="textarea" :rows="4" maxlength="1024" show-word-limit />
      </el-form-item>
    </el-form>
    <div v-else>
      <p>确认撤销「{{ form.displayName }}」的集市发布？撤销后将保留发布配置。</p>
      <el-descriptions v-if="Number(form.revision)" :column="1" border>
        <el-descriptions-item label="集市类目">{{ categories.find(c => c.id == form.categoryId)?.name || '类目已停用' }}</el-descriptions-item>
        <el-descriptions-item v-for="[key,label,choices] in options" :key="key" :label="label">{{ choices[form[key]] }}</el-descriptions-item>
        <el-descriptions-item label="展示说明">{{ form.description }}</el-descriptions-item>
      </el-descriptions>
    </div>
    <template #footer>
      <el-button @click="visible=false" :disabled="busy">取消</el-button>
      <el-button :type="published ? 'danger' : 'primary'" :loading="busy" @click="save">{{ published ? '确认撤销' : '确认发布' }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import request from '@/utils/request'
const emit = defineEmits(['saved'])
const options = [
  ['updateFrequency','更新频率',{REALTIME:'实时',HOURLY:'每小时',DAILY:'每日',WEEKLY:'每周',MONTHLY:'每月',ON_DEMAND:'按需'}],
  ['deliveryStatus','交付状态',{READY:'可直接交付',ON_REQUEST:'按需交付'}],
  ['deliveryForm','交付形式',{TABLE:'数据表',API:'接口',FILE:'文件'}]
]
const textRules = [{ required:true, whitespace:true, message:'请输入展示内容' }]
const editor = ref()
const visible = ref(false)
const busy = ref(false)
const published = ref(false)
const categories = ref([])
const form = ref({})
let url
async function open(row) {
  const target = '/da/asset/' + row.id + '/publication'
  const {data} = await request({url:target})
  url = target
  const {status, categories:available, catCode, ...profile} = data
  categories.value = available
  published.value = String(status) === '2'
  if (!published.value && !available.some(c => c.id == profile.categoryId))
    profile.categoryId = available.find(c => c.code === catCode)?.id
  form.value = profile
  visible.value = true
}
async function save() {
  if (busy.value || (!published.value && !await editor.value.validate().catch(() => false))) return
  busy.value = true
  try {
    await request({url:url+(published.value?'/withdraw':''),method:'post',
      data:published.value?{revision:form.value.revision}:form.value})
    visible.value = false
    ElMessage.success(published.value?'已撤销发布':'已发布到数据集市')
    emit('saved')
  } finally {
    busy.value = false
  }
}
defineExpose({open})
</script>
