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

package tech.qiantong.qdata.module.dpp.service.qa;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Accumulate counts before rounding, both for one run and for a whole day. */
public class QualityScore {
    private long total;
    private long problems;

    public void add(long checked, long failed) {
        total += checked;
        problems += failed;
    }

    public long getTotal() {
        return total;
    }

    public long getProblems() {
        return problems;
    }

    public BigDecimal percentage() {
        if (total == 0) {
            return null;
        }
        return BigDecimal.valueOf(total - problems).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }
}
