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

package tech.qiantong.qdata.module.ds.utils;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SqlBuilderUtilTest {
    private final SqlBuilderUtil builder = SqlBuilderUtil.getInstance();

    @Test
    public void removesOnlyOneTrailingTerminator() {
        String query = "SELECT 'a;b' AS label FROM stations";
        assertEquals(query, build(query));
        assertEquals(query, build(query + ";"));
        assertEquals(query + " \r\n", build(query + "; \r\n"));
        assertEquals(query + ";", build(query + ";;"));
        assertEquals("SELECT FROM", build("SELECT FROM;"));
        assertEquals("SELECT 1; SELECT 2", build("SELECT 1; SELECT 2;"));
    }

    @Test
    public void preservesNamedFiltersWithOrWithoutTerminator() {
        String query = "SELECT code FROM stations WHERE 1=1 ${ AND code = :code }";
        for (String suffix : new String[]{"", ";"}) {
            SqlBuilderUtil.SqlFilterResult filtered = builder.applyFilters(query + suffix,
                    Collections.singletonMap("code", "ST0001"));
            assertTrue(filtered.getSql().trim().endsWith("AND code = :code"));
            assertEquals(Collections.singletonMap("code", "ST0001"), filtered.getAcceptedFilters());
            assertEquals("SELECT code FROM stations WHERE 1=1", build(query + suffix).trim());
        }
    }

    private String build(String query) {
        return builder.applyFilters(query, Collections.emptyMap()).getSql();
    }
}
