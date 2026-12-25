<template>
  <el-form-item :error="error">
    <div>{{ labels[ruleType] }}</div>
    <el-checkbox v-if="ruleType==='PARENT_EXISTS'" v-model="allowNull" :disabled="falg">{{ labels.optional }}</el-checkbox>
    <el-checkbox v-if="!median" v-model="custom" :disabled="falg">自定义同源参考表</el-checkbox>
    <div v-if="custom && !median" class="mapping">
      <span>参考表</span>
      <el-select v-model="table" filterable :disabled="falg || !sourceId" @change="resetMapping">
        <el-option v-for="t in tables" :key="t.tableName" :value="t.tableName"
          :label="t.tableName + (t.tableComment ? ' · '+t.tableComment : '')" />
      </el-select>
      <template v-for="(field,i) in keys" :key="field">
        <span>{{ field }} → 参考键</span>
        <el-select v-model="peers[i]" filterable :disabled="falg">
          <el-option v-for="c in columns" :key="c" :value="c" />
        </el-select>
      </template>
      <template v-if="daily">
        <span>{{ fields.at(-1) || '末项检查字段' }} → 参考值</span>
        <el-select v-model="value" filterable :disabled="falg">
          <el-option v-for="c in columns" :key="c" :value="c" />
        </el-select>
        <span>比较方式</span>
        <el-radio-group v-model="comparison" :disabled="falg">
          <el-radio value="NUMBER">数值容差</el-radio><el-radio value="EXACT">等值</el-radio>
        </el-radio-group>
      </template>
      <span>生效状态字段</span>
      <el-select v-model="active" clearable filterable :disabled="falg" placeholder="不限状态">
        <el-option v-for="c in columns" :key="c" :value="c" />
      </el-select>
      <template v-if="active">
        <span>生效值</span><el-input v-model.trim="activeValue" :disabled="falg" maxlength="64" />
      </template>
      <span>对端缺失</span>
      <el-radio-group v-model="missing" :disabled="falg">
        <el-radio value="ERROR">记为异常</el-radio><el-radio value="IGNORE">允许缺失</el-radio>
      </el-radio-group>
      <span>对端重复</span>
      <el-radio-group v-model="duplicate" :disabled="falg">
        <el-radio value="ERROR">记为异常</el-radio><el-radio value="ANY">任一匹配即可</el-radio>
      </el-radio-group>
    </div>
    <el-input-number v-if="numeric" v-model="threshold" :min="0" :max="999999999999" :precision="8" :disabled="falg" @change="error=''" />
  </el-form-item>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import {tableList} from '@/api/da/dataSource/dataSource'
import {getColumnByAssetId} from '@/api/dpp/task/index'
import useDefaultLang from '@/composables/useDefaultLang'
import zh from '@/locales/zh-CN/team/data-quality'
import en from '@/locales/en-US/team/data-quality'
import ja from '@/locales/ja-JP/team/data-quality'
const props=defineProps({ruleType:String,form:[Object,String],selectedFields:[Array,String],sourceId:[Number,String],falg:Boolean})
const { locale }=useDefaultLang()
const labels=computed(()=>({'zh-CN':zh,'en-US':en,'ja-JP':ja}[locale.value] || zh).reference)
const threshold=ref(), allowNull=ref(false), error=ref('')
const daily=computed(()=>props.ruleType==='DAILY_RECONCILE')
const median=computed(()=>props.ruleType==='MEDIAN_DISTANCE')
const custom=ref(false),table=ref(),tables=ref([]),columns=ref([]),peers=ref([])
const value=ref(),active=ref(),activeValue=ref(),comparison=ref(),missing=ref(),duplicate=ref()
const numeric=computed(()=>median.value || (daily.value && (!custom.value || comparison.value==='NUMBER')))
const fields=computed(()=>Array.isArray(props.selectedFields)?props.selectedFields:String(props.selectedFields||'').split(',').filter(Boolean))
const keys=computed(()=>daily.value?fields.value.slice(0,-1):fields.value)
function resetMapping() {
  peers.value=[]
  active.value=value.value=activeValue.value=undefined
}
watch(()=>[props.form,props.ruleType],()=>{
  const config=props.form || {}
  threshold.value=Number(config.threshold ?? (median.value?20:0.05))
  allowNull.value=config.allowNull===true
  custom.value=!!config.referenceTable
  table.value=config.referenceTable
  peers.value=config.referenceKeys?.split(',') || []
  value.value=config.referenceValue
  active.value=config.activeColumn
  activeValue.value=config.activeValue
  comparison.value=config.comparison || 'NUMBER'
  missing.value=config.onMissing || 'ERROR'
  duplicate.value=config.onDuplicate || 'ERROR'
  error.value=''
},{immediate:true})
watch([custom,()=>props.sourceId],async ([use,id],_,cleanup)=>{
  tables.value=[]
  if(!use || !id)return
  let current=true
  cleanup(()=>current=false)
  const res=await tableList(id)
  if(current)tables.value=res.data || []
},{immediate:true})
watch([custom,()=>props.sourceId,table],async ([use,id,name],_,cleanup)=>{
  columns.value=[]
  if(!use || !id || !name)return
  let current=true
  cleanup(()=>current=false)
  const res=await getColumnByAssetId({id,tableName:name})
  if(current)columns.value=res.data.map(c=>c.columnName)
},{immediate:true})
function validate() {
  const invalid=message=>{error.value=message; return {valid:false}}
  if(new Set(fields.value).size!==fields.value.length || (numeric.value && (!Number.isFinite(threshold.value) || threshold.value<0)))
    return invalid(labels.value.invalid)
  const data=numeric.value?{threshold:threshold.value.toFixed(8)}:props.ruleType==='PARENT_EXISTS'?{allowNull:allowNull.value}:{}
  if(custom.value && !median.value) {
    const selected=keys.value.map((_,i)=>peers.value[i])
    if(!tables.value.some(t=>t.tableName===table.value) || !selected.length || selected.length>8 ||
       new Set(selected).size!==selected.length || selected.some(c=>!columns.value.includes(c)) ||
       (daily.value && !columns.value.includes(value.value)) ||
       (active.value && (!columns.value.includes(active.value) || !/^[\p{L}0-9_ .-]{1,64}$/u.test(activeValue.value||''))))
      return invalid('请指定参考表、1 至 8 组不同的关联键以及相关比较字段和生效值')
    Object.assign(data,{referenceTable:table.value,referenceKeys:selected.join(','),onMissing:missing.value,onDuplicate:duplicate.value})
    if(active.value)Object.assign(data,{activeColumn:active.value,activeValue:activeValue.value})
    if(daily.value)Object.assign(data,{referenceValue:value.value,comparison:comparison.value})
  } else if(fields.value.length!==(daily.value?3:1))return invalid(labels.value.invalid)
  error.value=''
  return {valid:true,data}
}
defineExpose({validate})
</script>
<style scoped>
.mapping {width:100%;display:grid;grid-template-columns:minmax(130px,auto) 1fr;align-items:center;gap:8px 12px;margin:10px 0}
</style>
