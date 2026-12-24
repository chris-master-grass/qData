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
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import tech.qiantong.qdata.module.ds.service.api.QueryResultPolicy;

import java.util.*;
import java.util.function.UnaryOperator;

/** One output filter per request, shared by preview and published queries. */
final class QueryOutput {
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
        if (policy == null) throw unavailable();
        if (clientId!=null && clientId<=0) throw denied();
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
            Map<String,Object> projected=new LinkedHashMap<>();
            for (String key:fields) if (data.containsKey(key)) projected.put(key,data.get(key));
            safe = projected.size()==fields.size()?filter.apply(projected):null;
        } catch (RuntimeException e) {
            throw unavailable();
        }
        if (safe == null || !fields.equals(safe.keySet())) {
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
