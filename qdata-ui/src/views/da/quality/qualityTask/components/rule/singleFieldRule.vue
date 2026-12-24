<template>
  <el-form-item v-if="ruleType === 'DATE_FORMAT_VALIDATION'" :label="labels.format">
    <el-select v-model="format" :disabled="falg" style="width: 250px">
      <el-option v-for="item in formats" :key="item" :label="item" :value="item" />
    </el-select>
  </el-form-item>
  <el-form-item v-if="ruleType === 'PLACEHOLDER_VALIDATION'" :label="labels.placeholders" :error="error">
    <el-input v-model="text" type="textarea" :rows="4" :disabled="falg" @input="error = ''" />
  </el-form-item>
  <el-form-item v-if="required">{{ labels.requiredHint }}</el-form-item>
  <el-form-item v-else :label="labels.skipNull">
    <el-switch v-model="ignoreNull" :disabled="falg" />
    <span v-if="ruleType === 'SINGLE_UNIQUENESS_VALIDATION'" class="ml10">{{ labels.uniqueHint }}</span>
  </el-form-item>
</template>

<script setup>
import { computed, ref, watch } from "vue";
import useDefaultLang from "@/composables/useDefaultLang";
import zh from "@/locales/zh-CN/team/data-quality";
import en from "@/locales/en-US/team/data-quality";
import ja from "@/locales/ja-JP/team/data-quality";

const props = defineProps({ ruleType: String, form: [Object, String], falg: Boolean });
const { locale } = useDefaultLang();
const labels = computed(() => ({ "zh-CN": zh, "en-US": en, "ja-JP": ja }[locale.value] || zh));
const required = computed(() => props.ruleType === "REQUIRED_VALIDATION");
const formats = ["YYYY-MM-DD", "YYYY-MM-DD HH:mm:ss"];
const format = ref(), text = ref(""), ignoreNull = ref(false), error = ref("");

watch(() => props.form, config => {
  const saved = typeof config === "object" ? config : null;
  format.value = saved?.format ?? formats[0];
  text.value = (saved?.placeholders ?? ["N/A", "未知"]).join("\n");
  ignoreNull.value = [true, "true", 1, "1"].includes(saved?.ignoreNullValue);
  error.value = "";
}, { immediate: true });

function validate() {
  const data = { ignoreNullValue: !required.value && ignoreNull.value };
  if (props.ruleType === "DATE_FORMAT_VALIDATION") data.format = format.value;
  if (props.ruleType === "PLACEHOLDER_VALIDATION") {
    const values = text.value.split(/\r?\n/).map(v => v.trim()).filter(Boolean);
    if (!values.length || values.length > 100 || new Set(values).size !== values.length ||
        values.some(v => v.length > 100 || v.includes("\\") || v.includes("\0"))) {
      error.value = labels.value.badList;
      return { valid: false };
    }
    data.placeholders = values;
  }
  return { valid: true, data };
}
defineExpose({ validate });
</script>
