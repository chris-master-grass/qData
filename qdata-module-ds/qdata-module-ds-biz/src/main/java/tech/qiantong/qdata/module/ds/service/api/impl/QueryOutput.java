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

import org.apache.commons.lang3.StringUtils;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.SecurityUtils;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.ExecuteConfig;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import tech.qiantong.qdata.module.ds.service.api.QueryResultPolicy;

import java.util.*;
import java.util.function.UnaryOperator;

/** One output filter per request, shared by preview and published queries. */
final class QueryOutput {
    // Pin the two approved demo statements from 20261223_D4_001. Matching a column alias alone
    // must never turn a different query into an approved one.
    private static final String DAILY = "SELECT STAT_DATE, STATION_CODE, AVG_LEVEL, P95_LEVEL, MAX_LEVEL, MIN_LEVEL " +
            "FROM DWS.DWS_WATER_LEVEL_DAILY_AGG " +
            "WHERE 1 = 1 " +
            "${ AND STAT_DATE = :STAT_DATE } " +
            "${ AND STATION_CODE = :STATION_CODE } " +
            "ORDER BY STAT_DATE DESC, STATION_CODE, STATION_ID";
    private static final String MONTH = "SELECT station_code, CAST(DATE(obs_date) AS CHAR) AS stat_date, AVG(water_level_m) AS avg_water_level " +
            "FROM hydrology.hyd_water_level " +
            "WHERE obs_date >= CURDATE() - INTERVAL 29 DAY " +
            "AND obs_date < CURDATE() + INTERVAL 1 DAY " +
            "${ AND station_code = :station_code } " +
            "GROUP BY station_code, stat_date " +
            "ORDER BY station_code, stat_date";

    private final Set<String> fields;
    private final UnaryOperator<Map<String, Object>> filter;

    private QueryOutput(Set<String> fields, UnaryOperator<Map<String, Object>> filter) {
        this.fields = fields;
        this.filter = filter;
    }

    static QueryOutput prepare(DsApiDO api, Long clientId, QueryResultPolicy policy) {
        if (api.getExecuteConfig() == null || api.getResParamsList() == null || api.getResParamsList().isEmpty()) {
            throw denied();
        }
        Set<String> fields = new LinkedHashSet<>();
        for (ResParam field : api.getResParamsList()) {
            if (field == null || StringUtils.isBlank(field.getFieldName()) || !fields.add(field.getFieldName())) {
                throw denied();
            }
        }
        if (policy == null) {
            if (!approvedDemo(api, fields)) {
                throw denied();
            }
            return new QueryOutput(fields, UnaryOperator.identity());
        }
        UnaryOperator<Map<String, Object>> filter;
        try {
            filter = policy.resolve(api, clientId, clientId == null ? SecurityUtils.getUserId() : null);
        } catch (RuntimeException e) {
            throw unavailable();
        }
        if (filter == null) {
            throw denied();
        }
        return new QueryOutput(fields, filter);
    }

    private static boolean approvedDemo(DsApiDO api, Set<String> fields) {
        ExecuteConfig cfg = api.getExecuteConfig();
        String sql = StringUtils.defaultString(cfg.getSqlText()).trim().replaceFirst(";$", "").trim()
                .replaceAll("\\s+", " ");
        if (Long.valueOf(9).equals(api.getId()) && "8".equals(cfg.getSourceId())) {
            return "1".equals(cfg.getApiServiceType()) && "STATION".equals(cfg.getTableName())
                    && StringUtils.isBlank(cfg.getDbName()) && StringUtils.isBlank(cfg.getSid()) && sql.isEmpty()
                    && api.getReqParamsList() != null && api.getReqParamsList().stream()
                    .allMatch(param -> param != null && "STATION_CODE".equals(param.getParamName()))
                    && Arrays.asList("STATION_ID", "STATION_CODE", "STATION_NAME", "BASIN_CODE", "RIVER_NAME").containsAll(fields);
        }
        if (!"2".equals(cfg.getApiServiceType())) {
            return false;
        }
        if (Long.valueOf(10).equals(api.getId()) && "3".equals(cfg.getSourceId()) && DAILY.equals(sql)) {
            return Arrays.asList("STAT_DATE", "STATION_CODE", "AVG_LEVEL", "P95_LEVEL", "MAX_LEVEL", "MIN_LEVEL").containsAll(fields);
        }
        return Long.valueOf(11).equals(api.getId()) && "7".equals(cfg.getSourceId()) && MONTH.equals(sql)
                && Arrays.asList("station_code", "stat_date", "avg_water_level").containsAll(fields);
    }

    List<Map<String, Object>> rows(List<Map<String, Object>> data) {
        if (data == null) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> result = new ArrayList<>(data.size());
        for (Map<String, Object> row : data) {
            result.add(row(row));
        }
        return result;
    }

    Map<String, Object> row(Map<String, Object> data) {
        if (data == null) {
            return null;
        }
        Map<String, Object> safe;
        try {
            safe = filter.apply(new LinkedHashMap<>(data));
        } catch (RuntimeException e) {
            throw unavailable();
        }
        if (safe == null) {
            throw denied();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : fields) {
            if (safe.containsKey(key)) {
                result.put(key, safe.get(key));
            }
        }
        return result;
    }

    private static ServiceException denied() {
        return new ServiceException("ds.error.api.outputDenied", "No approved output policy for this query", 403);
    }

    private static ServiceException unavailable() {
        return new ServiceException("ds.error.api.outputUnavailable", "Output policy unavailable", 503);
    }
}
