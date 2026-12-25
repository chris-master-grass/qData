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


import cn.hutool.core.map.MapUtil;
import com.alibaba.fastjson.JSON;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import tech.qiantong.qdata.common.core.domain.AjaxResult;
import tech.qiantong.qdata.common.database.core.PageResult;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.IPUtil;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.module.att.api.client.ClientApi;
import tech.qiantong.qdata.module.att.api.client.dto.AttClientRespDTO;
import tech.qiantong.qdata.module.ds.annotation.DsCheckClientToken;
import tech.qiantong.qdata.module.ds.annotation.handler.DsCheckClientTokenInterceptor;
import tech.qiantong.qdata.module.ds.async.AsyncTask;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.module.ds.dal.dataobject.apiLog.DsApiLogDO;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ReqParam;
import tech.qiantong.qdata.module.ds.service.api.impl.ApiMappingEngine;

import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@Slf4j
public class RequestHandler {

    @Resource
    private ClientApi clientApi;

    @Resource
    private ApiAccessGuard accessGuard;

    private RequestInterceptor requestInterceptor;

    private ApiMappingEngine apiMappingEngine;

    private ObjectMapper objectMapper;

    @Lazy
    @Resource
    private AsyncTask asyncTask;

    public void setRequestInterceptor(RequestInterceptor requestInterceptor) {
        this.requestInterceptor = requestInterceptor;
    }

    public void setApiMappingEngine(ApiMappingEngine apiMappingEngine) {
        this.apiMappingEngine = apiMappingEngine;
    }

    public void setObjectMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @SneakyThrows
    @ResponseBody
    @DsCheckClientToken
    public Object invoke(HttpServletRequest request, HttpServletResponse response,
                         @PathVariable(required = false) Map<String, Object> pathVariables,
                         @RequestParam(required = false) Map<String, Object> requestParams,
                         @RequestBody(required = false) Map<String, Object> requestBodys) {

        long start = System.nanoTime();
        DsApiLogDO entry = new DsApiLogDO();
        entry.setRequestId(java.util.UUID.randomUUID().toString());
        response.setHeader("X-Request-Id",entry.getRequestId());
        entry.setCallerStartDate(new Date());
        entry.setCallerUrl(request.getRequestURI());
        entry.setCallerIp(IPUtil.getIpAddr(request));
        String clientId = (String) request.getAttribute(DsCheckClientTokenInterceptor.CLIENT_ID);
        entry.setCallerId(StringUtils.isBlank(clientId) ? "-" : clientId);
        entry.setCallerBy(clientName(clientId));

        Map<String, Object> params = new HashMap<>();
        if (MapUtil.isNotEmpty(pathVariables)) {
            params.putAll(pathVariables);
        }
        if (MapUtil.isNotEmpty(requestParams)) {
            params.putAll(requestParams);
        }
        if (MapUtil.isNotEmpty(requestBodys)) {
            params.putAll(requestBodys);
        }
        params.remove("client_token");
        try {
            DsApiDO api = MappingHandlerMapping.getMappingApiInfo(request);
            entry.setApiId(api.getId());
            entry.setCatId(api.getCatId());
            entry.setCatCode(api.getCatCode());
            accessGuard.check(clientId, api.getId());
            api = objectMapper.readValue(objectMapper.writeValueAsString(api), DsApiDO.class);
            try {
                requestInterceptor.preHandle(request, response, api, params);
            } finally {
                entry.setCallerParams(logParameters(api, params));
            }

            if ("3".equals(api.getApiServiceType())) {
                apiMappingEngine.executeServiceForwarding(api, params, response);
                entry.setCallerSize(1);
                return null;
            }
            if ("4".equals(api.getApiServiceType())) {
                apiMappingEngine.executeFileService(api, response);
                entry.setCallerSize(1);
                return null;
            }

            api.setAuditRequestId(entry.getRequestId());
            Object value;
            try {
                value = apiMappingEngine.execute(api, params, Long.valueOf(clientId));
            } finally {
                entry.setPolicyVersion(api.getOutputPolicyVersion());
            }
            requestInterceptor.postHandle(request, response, api, params, value);
            Object rows = value instanceof PageResult ? ((PageResult<?>) value).getData() : value;
            entry.setCallerSize(rows instanceof List ? ((List<?>) rows).size() : rows == null ? 0 : 1);
            return AjaxResult.success(value);
        } catch (Exception e) {
            if (e instanceof ServiceException && !response.isCommitted()) {
                Integer status = ((ServiceException) e).getCode();
                if (status != null && (status == 403 || status == 429 || status == 503)) {
                    response.setStatus(status);
                }
            }
            // Exception messages can contain SQL, credentials or supplied values.
            String key = e instanceof ServiceException ? ((ServiceException) e).getI18nCode() : null;
            if (key != null && key.matches("[a-zA-Z0-9_.-]{1,100}")) {
                entry.setMsg(MessageUtils.messageWithFallback(key, key));
            } else {
                entry.setMsg(e.getClass().getSimpleName());
            }
            throw e;
        } finally {
            if (entry.getMsg() == null && response.getStatus() >= 400) {
                entry.setMsg("HTTP " + response.getStatus());
            }
            entry.setStatus(entry.getMsg() == null ? 1 : 0);
            entry.setCallerEndDate(new Date());
            entry.setCallerTime(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
            asyncTask.doTask(entry);
        }
    }

    private String clientName(String id) {
        if (StringUtils.isNotBlank(id)) {
            try {
                AttClientRespDTO client = clientApi.getClient(Long.valueOf(id));
                if (client != null && StringUtils.isNotBlank(client.getName())) {
                    return StringUtils.left(client.getName(), 50);
                }
            } catch (RuntimeException e) {
                log.warn("Cannot resolve API caller name");
            }
        }
        return "-";
    }

    // Keep only declared, supplied fields. Only pagination and ISO dates are safe to log verbatim.
    static String logParameters(DsApiDO api, Map<String, Object> params) {
        Map<String, Object> safe = new LinkedHashMap<>();
        for (String key : new String[]{"pageNum", "pageSize"}) {
            Object value = params.get(key);
            if (value != null && value.toString().matches("[0-9]{1,10}")) {
                safe.put(key, value);
            }
        }
        if (api.getReqParamsList() != null) {
            for (ReqParam param : api.getReqParamsList()) {
                String name = param.getParamName();
                Object value = params.get(name);
                if (value == null || "".equals(value) || "client_token".equalsIgnoreCase(name)) {
                    continue;
                }
                safe.put(name, "STAT_DATE".equalsIgnoreCase(name)
                        && value.toString().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") ? value : "***");
            }
        }
        return JSON.toJSONString(safe);
    }
}
