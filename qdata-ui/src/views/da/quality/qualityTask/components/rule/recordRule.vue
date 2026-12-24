<template>
  <el-form-item :error="error">
    <div>{{ labels[ruleType] }}</div>
    <div>{{ fields.join(' → ') }}</div>
    <el-input v-if="ruleType === 'CONDITIONAL_REQUIRED'" v-model="whenValue" maxlength="100"
      :disabled="falg" :placeholder="labels.when" @input="error = ''" />
  </el-form-item>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import useDefaultLang from '@/composables/useDefaultLang'
import zh from '@/locales/zh-CN/team/data-quality'
import en from '@/locales/en-US/team/data-quality'
import ja from '@/locales/ja-JP/team/data-quality'
const props = defineProps({ ruleType: String, selectedFields: [Array, String], form: [Object, String], falg: Boolean })
const { locale } = useDefaultLang()
const labels = computed(() => ({ 'zh-CN': zh, 'en-US': en, 'ja-JP': ja }[locale.value] || zh).record)
const fields = computed(() => Array.isArray(props.selectedFields) ? props.selectedFields : (props.selectedFields || '').split(',').filter(Boolean))
const whenValue = ref(''), error = ref('')
watch(() => props.form, form => { whenValue.value = form?.whenValue ?? '已完成' }, { immediate: true })
watch(fields, () => { error.value = '' }, { deep: true })
function validate() {
  const n = fields.value.length
  const condition = props.ruleType === 'CONDITIONAL_REQUIRED'
  const value = whenValue.value.trim()
  if (n < 2 || n > 64 || new Set(fields.value).size !== n ||
      (props.ruleType === 'ORDERED_NUMBERS' && n !== 3) ||
      (condition && (n !== 2 || !value || value.includes('\\') || value.includes('\0')))) {
    error.value = labels.value.invalid
    return { valid: false }
  }
  return { valid: true, data: condition ? { whenValue: value } : {} }
}
defineExpose({ validate })
</script>
