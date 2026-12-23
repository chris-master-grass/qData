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

package tech.qiantong.qdata.module.att.service.client.impl;

import org.junit.Before;
import org.junit.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.att.controller.admin.client.AttClientApiRelController;
import tech.qiantong.qdata.module.att.controller.admin.client.vo.AttClientApiRelPageReqVO;
import tech.qiantong.qdata.module.att.controller.admin.client.vo.AttClientApiRelSaveReqVO;
import tech.qiantong.qdata.module.att.dal.mapper.client.AttClientApiRelMapper;

import java.sql.Date;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class AttClientApiRelServiceImplTest {
    private final AttClientApiRelMapper mapper = mock(AttClientApiRelMapper.class);
    private final AttClientApiRelServiceImpl service = new AttClientApiRelServiceImpl();
    private final AttClientApiRelSaveReqVO request = new AttClientApiRelSaveReqVO();

    @Before
    public void setUp() {
        ReflectionTestUtils.setField(service, "attClientApiRelMapper", mapper);
        request.setClientId(1L);
        request.setApiId(10L);
        request.setPvFlag("1");
        when(mapper.lockActiveClient(1L)).thenReturn(1L);
        when(mapper.countPublishedApi(10L)).thenReturn(1);
    }

    @Test
    public void rejectsDuplicateAndUnavailableTargets() {
        when(mapper.selectCount(any())).thenReturn(1L);
        assertThrows(ServiceException.class, () -> service.createAttClientApiRel(request));
        verify(mapper).selectCount(any());
        request.setClientId(2L);
        assertThrows(ServiceException.class, () -> service.createAttClientApiRel(request));
        request.setClientId(1L);
        request.setApiId(11L);
        assertThrows(ServiceException.class, () -> service.createAttClientApiRel(request));
        verify(mapper, never()).insert(any());
    }

    @Test
    public void validatesRangeAndClearsDatesForPermanentGrant() {
        request.setPvFlag("0");
        request.setStartTime(Date.valueOf("2026-12-02"));
        assertThrows(ServiceException.class, () -> service.createAttClientApiRel(request));
        request.setEndTime(Date.valueOf("2026-12-01"));
        assertThrows(ServiceException.class, () -> service.createAttClientApiRel(request));
        request.setPvFlag("1");
        service.createAttClientApiRel(request);
        assertNull(request.getStartTime());
        assertNull(request.getEndTime());
        verify(mapper).insert(any());
    }

    @Test
    public void requiresManagementPermissions() throws Exception {
        permission("list", AttClientApiRelPageReqVO.class, "att:client:query");
        permission("add", AttClientApiRelSaveReqVO.class, "att:clientApiRel:add");
        permission("edit", AttClientApiRelSaveReqVO.class, "att:clientApiRel:edit");
        permission("remove", Long[].class, "att:clientApiRel:remove");
    }

    private void permission(String method, Class<?> arg, String key) throws Exception {
        PreAuthorize check = AttClientApiRelController.class.getMethod(method, arg).getAnnotation(PreAuthorize.class);
        assertEquals("@ss.hasPermi('" + key + "')", check.value());
    }
}
