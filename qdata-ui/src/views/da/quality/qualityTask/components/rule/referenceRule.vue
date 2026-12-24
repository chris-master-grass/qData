<template>
  <el-form-item :error="error">
    <div>{{ labels[ruleType] }}</div>
    <el-input-number v-if="numeric" v-model="threshold" :min="0" :max="999999999999" :precision="8" :disabled="falg" @change="error=''" />
    <el-checkbox v-if="ruleType==='PARENT_EXISTS'" v-model="allowNull" :disabled="falg">{{ labels.optional }}</el-checkbox>
  </el-form-item>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import useDefaultLang from '@/composables/useDefaultLang'
import zh from '@/locales/zh-CN/team/data-quality'
import en from '@/locales/en-US/team/data-quality'
import ja from '@/locales/ja-JP/team/data-quality'
const props = defineProps({ ruleType:String, form:[Object,String], selectedFields:[Array,String], falg:Boolean })
const { locale } = useDefaultLang()
const labels = computed(() => ({'zh-CN':zh,'en-US':en,'ja-JP':ja}[locale.value] || zh).reference)
const threshold=ref(), allowNull=ref(false), error=ref('')
const numeric=computed(()=>['MEDIAN_DISTANCE','DAILY_RECONCILE'].includes(props.ruleType))
watch(()=>[props.form,props.ruleType],()=>{
  threshold.value=Number(props.form?.threshold ?? (props.ruleType==='MEDIAN_DISTANCE'?20:0.05))
  allowNull.value=props.form?.allowNull===true
  error.value=''
},{immediate:true})
function validate() {
  const keys=Array.isArray(props.selectedFields)?props.selectedFields:String(props.selectedFields||'').split(',').filter(Boolean)
  if(keys.length!==(props.ruleType==='DAILY_RECONCILE'?3:1) || new Set(keys).size!==keys.length ||
    (numeric.value && (!Number.isFinite(threshold.value) || threshold.value<0))) {
    error.value=labels.value.invalid
    return { valid:false }
  }
  return { valid:true, data:numeric.value?{threshold:threshold.value.toFixed(8)}:props.ruleType==='PARENT_EXISTS'?{allowNull:allowNull.value}:{} }
}
defineExpose({validate})
</script>
