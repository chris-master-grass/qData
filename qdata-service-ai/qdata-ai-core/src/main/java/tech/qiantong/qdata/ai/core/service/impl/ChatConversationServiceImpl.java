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

package tech.qiantong.qdata.ai.core.service.impl;

import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import tech.qiantong.qdata.ai.core.service.IChatConversationService;
import tech.qiantong.qdata.ai.core.vo.AiChatConversationSaveRespVO;
import tech.qiantong.qdata.module.ai.controller.admin.chat.vo.AiChatConversationSaveReqVO;
import tech.qiantong.qdata.module.ai.service.chat.IAiChatConversationService;


/**
 * <P>
 * Purpose: Session implementation class
 * </p>
 *
 * @author: FXB
 * @create: 2026-04-09 10:50
 **/
@Service
public class ChatConversationServiceImpl implements IChatConversationService {

    @Resource
    private IAiChatConversationService aiChatConversationService;

    @Resource
    private ObservationScope scope;

    @Override
    public AiChatConversationSaveRespVO createAiChatConversation(AiChatConversationSaveReqVO reqVO) {
        String project = org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes request
                ? request.getRequest().getHeader("X-QData-Project") : null;
        if (project == null || !project.matches("[0-9]{1,18}")) throw ObservationScope.denied();
        scope.require(reqVO.getUserId(), Long.valueOf(project), reqVO.getDatasourceId(),
                reqVO.getFactTableName(), reqVO.getDimensionTable());
        reqVO.setAssociations("[]");
        reqVO.setJoinConditionMatchFlag(true);
        reqVO.setJoinConditionMatchType("1");
        return AiChatConversationSaveRespVO.builder()
                .id(aiChatConversationService.createAiChatConversation(reqVO)).code(200L).build();
    }
}
