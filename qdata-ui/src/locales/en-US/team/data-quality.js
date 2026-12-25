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
    "MISMATCH": "Daily difference exceeds tolerance",
    "NO_COUNTERPART": "No matching station and day",
    "DUPLICATE_COUNTERPART": "Duplicate station and day",
    "INVALID_VALUE": "Missing or invalid value",
    "INVALID_REFERENCE": "Missing or ineligible reference",
    "MISSING_KEY": "Missing reference key",
    "OUTLIER": "Median deviation exceeds threshold",
    "pending": "Reconciling repair",
    "conflict": "Source conflict, review required"
  },
  reference: {"MEDIAN_DISTANCE": "Select a numeric field and the maximum distance from the median", "ACTIVE_REFERENCE": "Station code must exist and be active", "DAILY_RECONCILE": "Select station, day and mean level in order. Set absolute tolerance", "PARENT_EXISTS": "Station code must exist in the registry", "optional": "Allow null keys", "invalid": "Check the field order and nonnegative tolerance"},
  record: {"MUTUALLY_EXCLUSIVE": "Select 2–64 fields. At most one can be filled.", "EMPTY_RECORD": "Select business fields only. An empty row fails.", "CONDITIONAL_REQUIRED": "Select status, then the required field.", "ORDERED_NUMBERS": "Select minimum, average, maximum in order. Missing or invalid numbers fail.", "when": "Trigger value", "invalid": "Check the fields and trigger value"},
  format: "Date format",
  skipNull: "Ignore NULL",
  placeholders: "Invalid values, one per line",
  badList: "Enter 1–100 distinct values, up to 100 characters each, without backslashes.",
  requiredHint: "NULL, empty and whitespace-only values fail. Zero is valid.",
  uniqueHint: "Every occurrence of a duplicate fails.",
  coverage: "Assign at least one rule to each target",
  inUse: "Remove or reassign the linked rules first",
  duplicate: "This table is already selected for this data source",
  exportBtn: "Export this run",
  exportError: "Export failed. Please retry.",
  summary: "Summary",
  rules: "Rule results",
  alerts: "Alerts",
  level: "Alert level",
  levels: ["General", "Warning", "Critical"],
  unknown: "Unclassified",
  failure: "Execution failed",
  success: "Succeeded",
  running: "Running",
  noIssues: "No alerts",
  noData: "No rule results",
  task: "Task",
  taskId: "Task ID",
  logId: "Run ID",
  start: "Start",
  end: "End",
  status: "Status",
  score: "Quality score",
  checks: "Checks",
  problems: "Issues",
  ruleCount: "Rule results",
  alertCount: "Rules with alerts",
  evaluation: "Evaluation",
  rule: "Rule",
  table: "Table",
  column: "Column",
  ratio: "Issue rate (%)",
  advice: "Recommendation",
  method: "Counting method",
  countNote: "Counts include each rule. A row may be counted more than once.",
};
