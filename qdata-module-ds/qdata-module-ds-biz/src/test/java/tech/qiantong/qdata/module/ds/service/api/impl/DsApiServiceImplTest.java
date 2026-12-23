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

package tech.qiantong.qdata.module.ds.service.api.impl;

import org.junit.Test;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ReqParam;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class DsApiServiceImplTest {
    private final ReqParam field = new ReqParam();
    private final Map<String, Object> params = new HashMap<>();

    @Test
    public void rejectsBadPaginationBeforeOpeningADatasource() {
        DsApiDO api = new DsApiDO();
        DsApiServiceImpl service = new DsApiServiceImpl();
        for (Object page : Arrays.asList(0, -1, "1.2", Integer.MAX_VALUE)) {
            api.getParams().put("pageNum", page);
            assertThrows(ServiceException.class, () -> service.serviceTesting(api));
        }
        api.getParams().put("pageNum", 1);
        api.getParams().put("pageSize", 101);
        assertThrows(ServiceException.class, () -> service.serviceTesting(api));
    }

    @Test
    public void checksCalendarDatesNumbersAndCollections() {
        field.setParamName("STAT_DATE");
        field.setNullable("0");
        field.setParamComment("日期（YYYY-MM-DD）");
        check("1", "2024-02-29", "2026-02-29");
        field.setParamName("value");
        check("4", "2024-02-29 23:59:59", "2024-02-29 24:00:00");
        check("2", 0, "1.5");
        check("3", "1.5", "NaN");
        check("5", Arrays.asList(1, 2), "{}");
        check("1", "abc", "  ");
        field.setNullable("1");
        DsApiServiceImpl.validateTestParams(Collections.singletonList(field), params);
        assertFalse(params.containsKey("value"));
    }

    private void check(String type, Object valid, Object invalid) {
        field.setParamType(type);
        params.put(field.getParamName(), valid);
        DsApiServiceImpl.validateTestParams(Collections.singletonList(field), params);
        params.put(field.getParamName(), invalid);
        assertThrows(ServiceException.class,
                () -> DsApiServiceImpl.validateTestParams(Collections.singletonList(field), params));
    }
}
