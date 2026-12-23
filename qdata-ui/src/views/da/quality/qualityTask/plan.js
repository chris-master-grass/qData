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

export const targetKey = (item) => `${item.datasourceId}:${item.tableName}`;

export function coversTargets(objects, rules) {
  const targets = new Set(objects.map(targetKey));
  const used = new Set(rules.map(targetKey));
  return targets.size > 0 && targets.size === used.size &&
    objects.every(item => used.has(targetKey(item)));
}

export function mergeImportedRule(rules, entry) {
  const existing = rules.find(item => targetKey(item) === targetKey(entry) &&
    item.evaColumn === entry.evaColumn && item.ruleName === entry.ruleName);
  if (existing) {
    Object.assign(existing, entry, {
      id: existing.id,
      name: existing.name || entry.name,
      warningLevel: existing.warningLevel ?? entry.warningLevel,
    });
    return false;
  }
  // A standard rule can be imported for multiple columns or data sources.
  const base = entry.name?.trim() || [entry.ruleName, entry.evaColumn].filter(Boolean).join("_");
  let name = base;
  let suffix = 2;
  while (rules.some(item => item.name?.trim() === name)) name = `${base}_${suffix++}`;
  rules.push({ ...entry, name });
  return true;
}

export function removeItem(items, row, removedIds) {
  const index = items.indexOf(row);
  if (index < 0) return;
  if (row.id != null) removedIds.push(row.id);
  items.splice(index, 1);
}
