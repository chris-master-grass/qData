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

// Historical reports use the rule snapshot from this execution.
export function ruleSnapshot(row) {
  try {
    return (typeof row.rule === "string" ? JSON.parse(row.rule) : row.rule) || {};
  } catch {
    return {};
  }
}

export function ruleAlert(row) {
  if (!(Number(row.problemTotal) > 0)) return null;
  const level = String(ruleSnapshot(row).warningLevel);
  return ["0", "1", "2"].includes(level) ? Number(level) : 3;
}

export const alertColors = ["info", "warning", "danger", "info"];

export function summarize(rows) {
  const counts = [0, 0, 0, 0];
  let checks = 0;
  let problems = 0;
  let complete = rows.length > 0;
  for (const row of rows) {
    const level = ruleAlert(row);
    if (level !== null) counts[level]++;
    const { total, problemTotal } = row;
    if (total == null || problemTotal == null || !(Number(total) >= Number(problemTotal) && problemTotal >= 0)) {
      complete = false;
      continue;
    }
    checks += Number(total);
    problems += Number(problemTotal);
  }
  return { counts, checks: complete ? checks : null, problems: complete ? problems : null };
}

export function reportWorkbook(xlsx, log, rows, labels) {
  if (rows.some(row => String(row.taskLogId) !== String(log.id))) {
    throw new Error("Rule result does not belong to this run");
  }
  const book = xlsx.utils.book_new();
  function append(name, data) {
    const sheet = xlsx.utils.aoa_to_sheet(data);
    sheet["!cols"] = data[0].map((_, i) => ({
      wch: data.reduce((width, row) => Math.max(width, Math.min(50, String(row[i] ?? "").length * 2 + 2)), 16),
    }));
    xlsx.utils.book_append_sheet(book, sheet, name);
  }
  const { checks, problems, counts } = summarize(rows);
  const failed = log.successFlag === "1";
  const succeeded = log.successFlag === "0";
  const status = failed ? labels.failure : succeeded ? labels.success : labels.running;
  append(labels.summary, [
    [labels.task, log.name], [labels.taskId, String(log.qualityId ?? "-")],
    [labels.logId, String(log.id)], [labels.start, log.startTime ?? "-"],
    [labels.end, log.endTime ?? "-"], [labels.status, status],
    [labels.score, succeeded ? log.score ?? "-" : "-"],
    [labels.ruleCount, rows.length], [labels.checks, checks ?? "-"],
    [labels.problems, problems ?? "-"], [labels.alertCount, counts.reduce((a, b) => a + b, 0)],
    [labels.method, labels.countNote],
  ]);
  const columns = [labels.evaluation, labels.rule, labels.table, labels.column, labels.checks,
    labels.problems, labels.ratio, labels.level, labels.advice];
  const details = [columns];
  const alerts = [columns];
  if (failed) alerts.push([labels.failure, "-", "-", "-", "-", "-", "-", labels.failure, "-"]);
  for (const row of rows) {
    const snapshot = ruleSnapshot(row);
    const level = ruleAlert(row);
    const data = [
      String(snapshot.evaluateName || "-"), String(row.ruleName || "-"),
      String(row.tableName || "-"), String(row.columnName || "-"),
      row.total == null || row.total < 0 ? "-" : Number(row.total),
      row.problemTotal == null || row.problemTotal < 0 ? "-" : Number(row.problemTotal),
      row.total > 0 && row.problemTotal != null && row.problemTotal >= 0 ? row.proportion ?? "-" : "-",
      level === null ? "-" : labels.levels[level] ?? labels.unknown,
      String(snapshot.suggestion || "-"),
    ];
    details.push(data);
    if (level !== null) alerts.push(data);
  }
  append(labels.rules, details);
  append(labels.alerts, alerts);
  return book;
}
