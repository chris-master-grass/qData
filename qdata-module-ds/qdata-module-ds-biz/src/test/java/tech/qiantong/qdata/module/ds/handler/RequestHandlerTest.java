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

package tech.qiantong.qdata.module.ds.handler;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import org.junit.Test;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ReqParam;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class RequestHandlerTest {
    @Test
    public void logsOnlySuppliedDeclaredFieldsAndMasksTheirValues() {
        DsApiDO api = new DsApiDO();
        api.setReqParamsList(Arrays.asList(field("STAT_DATE"), field("STATION_CODE"),
                field("client_token"), field("password"), field("omitted")));
        Map<String, Object> params = new HashMap<>();
        params.put("pageNum", 2);
        params.put("STAT_DATE", "2026-12-01");
        params.put("STATION_CODE", "sample");
        params.put("client_token", "private");
        params.put("password", "private");
        params.put("unknown", "private");

        JSONObject logged = JSON.parseObject(RequestHandler.logParameters(api, params));
        assertEquals(4, logged.size());
        assertEquals(2, logged.getIntValue("pageNum"));
        assertEquals("2026-12-01", logged.getString("STAT_DATE"));
        assertEquals("***", logged.getString("STATION_CODE"));
        assertEquals("***", logged.getString("password"));
        assertEquals("sample", params.get("STATION_CODE"));
    }

    @Test
    public void validatesLimitBeforeSavingOrCounting() {
        assertNull(ApiAccessGuard.parseLimit(null));
        assertNull(ApiAccessGuard.parseLimit("{\"enable\":0}"));
        assertEquals(60, ApiAccessGuard.parseLimit("{\"enable\":\"1\",\"times\":60,\"seconds\":60}").get("times").asInt());
        for (String value : Arrays.asList("{", "{}", "null", "{\"enable\":1}",
                "{\"enable\":1,\"times\":-1,\"seconds\":10}",
                "{\"enable\":1,\"times\":1,\"seconds\":0}",
                "{\"enable\":1,\"times\":1.5,\"seconds\":10}")) {
            assertThrows(ServiceException.class, () -> ApiAccessGuard.parseLimit(value));
        }
    }

    private ReqParam field(String name) {
        ReqParam p = new ReqParam();
        p.setParamName(name);
        return p;
    }
}
