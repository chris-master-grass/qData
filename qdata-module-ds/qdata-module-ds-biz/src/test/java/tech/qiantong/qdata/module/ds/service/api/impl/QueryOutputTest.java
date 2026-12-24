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
import tech.qiantong.qdata.module.ds.dal.dataobject.api.ExecuteConfig;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import tech.qiantong.qdata.module.ds.service.api.QueryResultPolicy;

import java.util.*;

import static org.junit.Assert.*;

public class QueryOutputTest {
    private DsApiDO stations() {
        ExecuteConfig config = new ExecuteConfig();
        config.setApiServiceType("1");
        config.setSourceId("8");
        config.setTableName("STATION");
        DsApiDO api = new DsApiDO();
        api.setId(9L);
        api.setExecuteConfig(config);
        ResParam code = new ResParam();
        code.setFieldName("STATION_CODE");
        api.setResParamsList(Collections.singletonList(code));
        api.setReqParamsList(Collections.emptyList());
        return api;
    }

    @Test
    public void missingPolicyFailsClosedAndExplicitPolicyOnlySeesDeclaredFields() {
        Map<String, Object> input = new HashMap<>();
        input.put("STATION_CODE", "A");
        input.put("STATION_NAME", "hidden");
        input.put("other", "hidden");
        for (Long client : Arrays.asList(null, 1L)) {
            assertEquals(503, assertThrows(ServiceException.class, () -> QueryOutput.prepare(stations(), client, null)).getCode().intValue());
            if (client==null) continue;
            QueryOutput output = QueryOutput.prepare(stations(), client, (api,id,user) -> row -> {
                assertEquals(Collections.singleton("STATION_CODE"),row.keySet());
                return row;
            });
            assertThrows(ServiceException.class, () -> output.row(Collections.emptyMap()));
            assertThrows(ServiceException.class, () -> QueryOutput.prepare(stations(),client,(api,id,user)->row->input).row(input));
            assertEquals(Collections.singletonMap("STATION_CODE", "A"), output.row(input));
            assertEquals(Collections.singletonList(output.row(input)), output.rows(Collections.singletonList(input)));
            assertTrue(output.rows(Collections.emptyList()).isEmpty());
        }
    }

    @Test
    public void demoApprovalDoesNotTransferToOtherSourcesFieldsOrStatements() {
        DsApiDO api = stations();
        api.setId(90L);
        assertThrows(ServiceException.class, () -> QueryOutput.prepare(api, 1L, null));
        api.setId(9L);
        api.getExecuteConfig().setSourceId("7");
        assertThrows(ServiceException.class, () -> QueryOutput.prepare(api, 1L, null));
        api.getExecuteConfig().setSourceId("8");
        api.getExecuteConfig().setSqlText("SELECT 1 AS STATION_CODE");
        assertThrows(ServiceException.class, () -> QueryOutput.prepare(api, null, null));
        api.getExecuteConfig().setSqlText(null);
        api.getResParamsList().get(0).setFieldName("other");
        assertThrows(ServiceException.class, () -> QueryOutput.prepare(api, null, null));
    }

    @Test
    public void explicitPolicyTakesPrecedenceAndNeverFallsBackToRawValues() {
        DsApiDO api = stations();
        Map<String, Object> input = Collections.singletonMap("STATION_CODE", "original");
        QueryResultPolicy mask = (request, client, user) -> {
            assertEquals(Long.valueOf(7), client);
            assertNull(user);
            return row -> Collections.singletonMap("STATION_CODE", "***");
        };
        assertEquals("***", QueryOutput.prepare(api, 7L, mask).row(input).get("STATION_CODE"));
        assertEquals(403, assertThrows(ServiceException.class,
                () -> QueryOutput.prepare(api, 7L, (a, c, u) -> null)).getCode().intValue());
        QueryResultPolicy broken = (a, c, u) -> row -> { throw new IllegalStateException(); };
        assertEquals(503, assertThrows(ServiceException.class,
                () -> QueryOutput.prepare(api, 7L, broken).row(input)).getCode().intValue());
        assertEquals("original", input.get("STATION_CODE"));
    }
}
