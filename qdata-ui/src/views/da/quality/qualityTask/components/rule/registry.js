// Quality Rules Asynchronous Registration Center
// Purpose:
// - Uniformly maintain the mapping of "rule type key → subcomponent path"
// - Load subcomponents on demand through import.meta.glob and defineAsyncComponent to reduce the size of the first screen
// Extension steps:
// 1) Add subcomponent files in the components/rule directory
// 2) Add the mapping between key and componentPath in ruleRegistry
// 3) The rule type key needs to be consistent with the form.ruleType used by the backend/page
import { defineAsyncComponent } from "vue"
const modules = import.meta.glob("./**/*.vue")

export const ruleRegistry = {
  MUTUALLY_EXCLUSIVE: { label: "互斥字段冲突校验", componentPath: "./recordRule.vue" },
  EMPTY_RECORD: { label: "整记录缺失检查校验", componentPath: "./recordRule.vue" },
  CONDITIONAL_REQUIRED: { label: "条件字段完整性校验", componentPath: "./recordRule.vue" },
  MEDIAN_DISTANCE: { label: "数值字段异常值识别", componentPath: "./referenceRule.vue" },
  ACTIVE_REFERENCE: { label: "主数据引用一致性校验", componentPath: "./referenceRule.vue" },
  DAILY_RECONCILE: { label: "跨表字段值一致性校验", componentPath: "./referenceRule.vue" },
  PARENT_EXISTS: { label: "外键有效性校验", componentPath: "./referenceRule.vue" },
  ORDERED_NUMBERS: { label: "数值字段逻辑值合法校验", componentPath: "./recordRule.vue" },

  DATE_FORMAT_VALIDATION: { label: '日期时间格式校验', componentPath: "./singleFieldRule.vue" },
  REQUIRED_VALIDATION: { label: '必填字段非空校验', componentPath: "./singleFieldRule.vue" },
  PLACEHOLDER_VALIDATION: { label: '非法占位值识别', componentPath: "./singleFieldRule.vue" },
  SINGLE_UNIQUENESS_VALIDATION: { label: '单字段唯一性校验', componentPath: "./singleFieldRule.vue" },
  DECIMAL_PRECISION_VALIDATION: { label: '数值精度校验', componentPath: "./decimalScaleRule.vue" },
  CHARACTER_VALIDATION: { label: '字符串类型校验', componentPath: "./characterValidationRule.vue" },
  LENGTH_VALIDATION: { label: '字段长度范围校验', componentPath: "./lengthRangeRule.vue" },
  NUMERIC_RANGE_VALIDATION: { label: '数值字段范围校验', componentPath: "./numberRangeRule.vue" },
  ENUM_VALIDATION: { label: '枚举值校验', componentPath: "./enumRule.vue" },
  GROUP_FIELD_COMPLETENESS: { label: '字段组完整性校验', componentPath: "./combinerFieldUniqueRule.vue" },
  TIME_ORDER_VALIDATION: { label: '时间字段先后顺序校验', componentPath: "./timeOrderRule.vue" },
}

// Obtain rule meta-information: used to display basic descriptions such as label
export function getRuleConfig(key) {
  return ruleRegistry[key] || null
}

// Get the rule asynchronous component:
// - If the path does not appear in modules (the file does not exist or the path does not match), return null
// - Use defineAsyncComponent wrapper to achieve lazy loading
export function getRuleComponent(key) {
  const cfg = getRuleConfig(key)
  const path = cfg?.componentPath
  if (!path || !modules[path]) return null
  return defineAsyncComponent(() => modules[path]())
}
