/*
 * Copyright © 2025-present Jiangsu Qiantong Technology Co., Ltd.
 *
 * This file is part of qData Data Middle Platform (Open Source Edition).
 *
 * qData is licensed under Apache License 2.0 with additional qData terms.
 * You may use qData for commercial purposes, but you may not remove, hide,
 * modify, or replace the qData logo, copyright notices, license notices,
 * or attribution information without a separate commercial license.
 *
 * White-label use, OEM distribution, rebranding, or presenting qData as
 * another product requires separate commercial authorization from
 * Jiangsu Qiantong Technology Co., Ltd.
 *
 * Business License: https://community.qdata.tech/business/policy.html
 * See the LICENSE file in the project root for full license information.
 */

export default {
  reasons: {
    "MISMATCH": "与对端日均值的差异超过容差",
    "NO_COUNTERPART": "未找到同站同日对端记录",
    "DUPLICATE_COUNTERPART": "同站同日存在多条对端记录",
    "INVALID_VALUE": "数值缺失或格式无效",
    "INVALID_REFERENCE": "引用对象不存在或不符合启用条件",
    "MISSING_KEY": "缺少引用键",
    "OUTLIER": "偏离中位数超过阈值",
    "pending": "修复对账中",
    "conflict": "源数据有冲突，需复核"
  },
  reference: {"MEDIAN_DISTANCE": "选择数值字段，偏离中位数超过阈值时报告异常", "ACTIVE_REFERENCE": "选择站码，参考站点必须存在且启用", "DAILY_RECONCILE": "依次选择站码、业务日期、日均水位。超过容差、缺少对端或重复分别报告", "PARENT_EXISTS": "选择引用站码，检查父记录是否存在", "optional": "允许空键", "invalid": "请按顺序选择字段并填写非负阈值"},
  record: {"MUTUALLY_EXCLUSIVE": "选择 2 至 64 个字段，最多填写一项。", "EMPTY_RECORD": "仅选择业务字段，全部为空时判为缺失。", "CONDITIONAL_REQUIRED": "依次选择状态字段和必填字段。", "ORDERED_NUMBERS": "依次选择最小值、均值、最大值。缺值或非数值为异常。", "when": "触发值", "invalid": "字段数量、顺序或触发值无效"},
  format: "日期格式",
  skipNull: "忽略 NULL",
  placeholders: "非法值，每行一项",
  badList: "请填写 1 至 100 个不同的值，每项不超过 100 字符，不含反斜杠。",
  requiredHint: "NULL、空串和纯空白均不通过，数字 0 有效。",
  uniqueHint: "重复值的每一行均计为异常。",
  coverage: "请为每个稽查对象至少配置一条规则",
  inUse: "请先移除或调整该对象关联的规则",
  duplicate: "同一数据源下的表不能重复添加",
  exportBtn: "导出本次报告",
  exportError: "报告导出失败，请重试",
  summary: "汇总",
  rules: "规则明细",
  alerts: "告警",
  level: "告警级别",
  levels: ["一般", "告警", "严重"],
  unknown: "未分级",
  failure: "执行失败",
  success: "执行成功",
  running: "执行中",
  noIssues: "无告警",
  noData: "暂无规则结果",
  task: "任务名称",
  taskId: "任务编号",
  logId: "执行编号",
  start: "开始时间",
  end: "结束时间",
  status: "执行状态",
  score: "质量评分",
  checks: "检查总数",
  problems: "异常总数",
  ruleCount: "规则结果数",
  alertCount: "告警规则数",
  evaluation: "评测名称",
  rule: "规则名称",
  table: "表名",
  column: "字段",
  ratio: "异常占比 (%)",
  advice: "处理建议",
  method: "统计口径",
  countNote: "按规则累计，同一行可能重复计数",
};
