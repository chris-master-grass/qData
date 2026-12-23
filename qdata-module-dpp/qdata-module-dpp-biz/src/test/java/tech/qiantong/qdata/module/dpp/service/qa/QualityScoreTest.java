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

import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class QualityScoreTest {
    @Test
    public void distinguishesMissingZeroAndPerfectScores() {
        QualityScore score = new QualityScore();
        score.add(0, 0);
        assertNull(score.percentage());
        score.add(10, 10);
        assertEquals(new BigDecimal("0.00"), score.percentage());
        QualityScore perfect = new QualityScore();
        perfect.add(10, 0);
        assertEquals(new BigDecimal("100.00"), perfect.percentage());
    }

    @Test
    public void weightsChecksAndRoundsOnce() {
        QualityScore score = new QualityScore();
        score.add(1, 1);
        score.add(2, 0);
        assertEquals(3L, score.getTotal());
        assertEquals(1L, score.getProblems());
        assertEquals(new BigDecimal("66.67"), score.percentage());
    }
}
