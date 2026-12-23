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


import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import tech.qiantong.qdata.common.enums.ParamType;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.IPUtil;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Slf4j
public class RequestInterceptor implements HandlerInterceptor {

    private RedisTemplate<String, Object> redisTemplate;

    public RequestInterceptor(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Executes before the request.
     *
     * @return an object to return directly, or null to continue processing
     * @throws Exception
     */
    public void preHandle( HttpServletRequest request, HttpServletResponse response, DsApiDO api, Map<String, Object> params) {

        log.info("************ApiInterceptor preHandle executed**********");
        String uri = request.getRequestURI();
        log.info("getRequestURI value: " + uri);
        String ipAddr = IPUtil.getIpAddr(request);
        log.info("ipAddr value: " + ipAddr);

        // Validate the blacklist.
        String deny = api.getDenyIp();
        if (StrUtil.isNotBlank(deny)) {
            List<String> denyList = Arrays.asList(deny.split(","));
            if (CollUtil.isNotEmpty(denyList)) {
                for (String ip : denyList) {
                    if (ip.equals(ipAddr)) {
                        throw new ServiceException("ds.error.ip.blacklist", "IP has been added to blacklist");
                    }
                }
            }
        }
        api.setResParamsList();
        //Remove authorization parameters.
        params.remove("client_token");
        // Validate parameters.
        if (MapUtil.isNotEmpty(params) && api.getReqParamsList() != null) {
            api.getReqParamsList().forEach(param -> {
                if (params.containsKey(param.getParamName())) {
                    // Check whether the parameter type is correct.
                    ParamType.parse(ParamType.getParamType(param.getParamType()), params.get(param.getParamName()));
                }
            });
        }
    }

    /**
     * Executes after processing completes.
     *
     * @throws Exception
     */
    public void postHandle(HttpServletRequest request, HttpServletResponse response, DsApiDO api, Map<String, Object> params, Object value) throws Exception {
    }
}
