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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.module.ds.dal.mapper.api.DsApiMapper;

import javax.annotation.Resource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;

/** Authorization is checked on every formal call, before consuming the application's quota. */
@Component
public class ApiAccessGuard {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    @Resource
    private DsApiMapper dsApiMapper;
    @Resource(name = "redisTemplate")
    private RedisTemplate<Object, Object> redis;
    @Resource(name = "limitScript")
    private DefaultRedisScript<Long> limitScript;

    public void check(String identity, Long apiId) {
        Long clientId;
        try {
            clientId = Long.valueOf(identity);
        } catch (NumberFormatException e) {
            throw forbidden();
        }
        if (clientId <= 0 || apiId == null) {
            throw forbidden();
        }
        DsApiDO grant;
        try {
            grant = dsApiMapper.activeGrant(clientId, apiId, LocalDate.now(ZoneId.of("Asia/Shanghai")));
        } catch (RuntimeException e) {
            throw unavailable();
        }
        if (grant == null) {
            throw forbidden();
        }
        JsonNode limit;
        try {
            limit = parseLimit(grant.getLimitJson());
        } catch (ServiceException e) {
            // A broken server-side rule must not become an unlimited endpoint.
            throw unavailable();
        }
        if (limit == null) {
            return;
        }
        int times = limit.get("times").asInt();
        int seconds = limit.get("seconds").asInt();
        String key = "qdata:ds:limit:" + clientId + ":" + apiId + ":" + seconds;
        Long used;
        try {
            used = redis.execute(limitScript, Collections.singletonList(key), times, seconds);
        } catch (RuntimeException e) {
            throw unavailable();
        }
        if (used == null || used < 1) {
            throw unavailable();
        }
        if (used > times) {
            throw new ServiceException("ds.error.api.throttled", "API rate limit exceeded", 429);
        }
    }

    public static JsonNode parseLimit(String text) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        try {
            JsonNode rule = JSON.readTree(text);
            String enabled = rule.path("enable").asText();
            if ("0".equals(enabled)) {
                return null;
            }
            if ("1".equals(enabled) && positive(rule.path("times")) && positive(rule.path("seconds"))) {
                return rule;
            }
        } catch (JsonProcessingException ignored) {
            // Configuration contents are never returned to the client.
        }
        throw new ServiceException("ds.error.api.limitConfig", "Invalid API rate limit configuration", 400);
    }

    private static boolean positive(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToInt() && value.intValue() > 0;
    }

    private static ServiceException forbidden() {
        return new ServiceException("ds.error.api.grant", "No active grant for this API", 403);
    }

    private static ServiceException unavailable() {
        return new ServiceException("ds.error.api.guard", "API access checks are temporarily unavailable", 503);
    }
}
