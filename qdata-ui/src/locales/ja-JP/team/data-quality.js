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
    "MISMATCH": "日平均の差が許容値を超過",
    "NO_COUNTERPART": "同じ観測所・日付の参照先なし",
    "DUPLICATE_COUNTERPART": "同じ観測所・日付の参照先が重複",
    "INVALID_VALUE": "数値が未入力または不正",
    "INVALID_REFERENCE": "参照先なしまたは無効",
    "MISSING_KEY": "参照キーなし",
    "OUTLIER": "中央値からの偏差が上限を超過",
    "pending": "修復を照合中",
    "conflict": "元データの競合を確認してください"
  },
  reference: {"MEDIAN_DISTANCE": "数値項目と中央値からの許容偏差を指定", "ACTIVE_REFERENCE": "有効な観測所コードを確認", "DAILY_RECONCILE": "観測所、日付、日平均水位の順で選択し許容差を指定", "PARENT_EXISTS": "参照先の観測所コードの存在を確認", "optional": "空キーを許可", "invalid": "項目の順序と許容差を確認してください"},
  record: {"MUTUALLY_EXCLUSIVE": "2～64 項目を選択し、入力は 1 項目以内です。", "EMPTY_RECORD": "業務項目がすべて空の場合はエラーです。", "CONDITIONAL_REQUIRED": "状態、必須項目の順に選択します。", "ORDERED_NUMBERS": "最小値、平均値、最大値の順に選択します。欠損や数値以外はエラーです。", "when": "条件値", "invalid": "項目と条件値を確認してください"},
  format: "日付形式",
  skipNull: "NULL を無視",
  placeholders: "禁止値を改行で区切って入力",
  badList: "重複のない値を1～100件、各100文字以内で入力してください。バックスラッシュは使用できません。",
  requiredHint: "NULL、空文字、空白のみは無効です。0 は有効です。",
  uniqueHint: "重複するすべての行が異常となります。",
  coverage: "対象ごとにルールを1つ以上設定してください",
  inUse: "先に関連ルールを削除または変更してください",
  duplicate: "同じデータソースのテーブルが重複しています",
  exportBtn: "今回のレポートを出力",
  exportError: "出力に失敗しました。再試行してください",
  summary: "概要",
  rules: "ルール明細",
  alerts: "アラート",
  level: "警告レベル",
  levels: ["一般", "警告", "重大"],
  unknown: "未分類",
  failure: "実行失敗",
  success: "実行成功",
  running: "実行中",
  noIssues: "アラートなし",
  noData: "ルール結果なし",
  task: "タスク名",
  taskId: "タスクID",
  logId: "実行ID",
  start: "開始時刻",
  end: "終了時刻",
  status: "実行状態",
  score: "品質スコア",
  checks: "検査件数",
  problems: "異常件数",
  ruleCount: "ルール結果数",
  alertCount: "警告ルール数",
  evaluation: "評価名",
  rule: "ルール名",
  table: "テーブル名",
  column: "列名",
  ratio: "異常率 (%)",
  advice: "対応案",
  method: "集計方法",
  countNote: "ルールごとに集計するため、同じ行を複数回数える場合があります",
};
