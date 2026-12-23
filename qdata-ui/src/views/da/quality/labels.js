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

import zh from "../../../locales/zh-CN/team/data-quality.js";
import en from "../../../locales/en-US/team/data-quality.js";
import ja from "../../../locales/ja-JP/team/data-quality.js";

export function qualityLabels(locale) {
  return ({ "en-US": en, "ja-JP": ja })[locale] || zh;
}
