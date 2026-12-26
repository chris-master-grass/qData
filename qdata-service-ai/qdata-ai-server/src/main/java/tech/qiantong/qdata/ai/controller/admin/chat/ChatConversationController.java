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

package tech.qiantong.qdata.ai.controller.admin.chat;
import tech.qiantong.qdata.common.exception.ServiceException;

import cn.hutool.core.date.DateUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tech.qiantong.qdata.ai.core.service.IChatConversationService;
import tech.qiantong.qdata.ai.core.vo.AiChatConversationSaveRespVO;
import tech.qiantong.qdata.common.core.controller.BaseController;
import tech.qiantong.qdata.common.core.domain.CommonResult;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import tech.qiantong.qdata.module.ai.controller.admin.chat.vo.AiChatConversationRespVO;
import tech.qiantong.qdata.module.ai.controller.admin.chat.vo.AiChatConversationSaveReqVO;
import tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatConversationDO;
import tech.qiantong.qdata.module.ai.dal.mapper.model.AiModelMapper;
import tech.qiantong.qdata.module.ai.service.chat.IAiChatConversationService;

import tech.qiantong.qdata.ai.core.service.impl.AnalysisManagement;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * <P>
 * Purpose: ai chat conversation
 * </p>
 *
 * @author: FXB
 * @create: 2026-04-08 14:12
 **/
@Tag(name = "ai聊天对话")
@RestController
@RequestMapping("/chat/conversation")
public class ChatConversationController extends BaseController {

    @Resource
    private IAiChatConversationService aiChatConversationService;

    @Resource
    private IChatConversationService chatConversationService;

    @Resource
    private tech.qiantong.qdata.ai.core.service.impl.ObservationScope scope;

    @Resource private AnalysisManagement management;
    @Resource private JdbcTemplate jdbc;

    @GetMapping("/manage")
    public CommonResult<?> management() {
        return CommonResult.success(management.overview(getUserId(),scope.currentProject()));
    }

    @GetMapping("/manage/{source}/columns")
    public CommonResult<?> columns(@PathVariable("source") long source) {
        return CommonResult.success(management.columns(getUserId(),scope.currentProject(),source));
    }

    @PostMapping("/manage")
    public CommonResult<?> saveDataset(@RequestBody AnalysisManagement.Edit edit) {
        return CommonResult.success(management.save(getUserId(),scope.currentProject(),edit));
    }

    @PostMapping("/manage/{id}/disable")
    public CommonResult<?> disableDataset(@PathVariable("id") long id) {
        management.disable(getUserId(),scope.currentProject(),id);
        return CommonResult.success(true);
    }

    public record Hit(AiChatConversationRespVO conversation,String messageId,String snippet,String kind) {}

    @GetMapping("/search")
    public CommonResult<List<Hit>> search(@RequestParam("keyword") String keyword) {
        String term=keyword.strip();
        if(term.isEmpty() || term.length()>80) return CommonResult.success(List.of());
        long actor=getUserId();
        List<Hit> hits=new java.util.ArrayList<>();
        for(var row:aiChatConversationService.getChatConversationListByUserId(actor)) {
            try {
                scope.requireCurrent(row,actor);
                var item=BeanUtils.toBean(row,AiChatConversationRespVO.class);
                // Search only visible text, never embedded SQL, plans or detail rows.
                var matches=jdbc.query("""
                    SELECT id,type,body,LOCATE(LOWER(?),LOWER(body)) AS pos FROM (
                      SELECT id,type,CASE WHEN JSON_VALID(content) THEN JSON_UNQUOTE(JSON_EXTRACT(content,'$.msg'))
                          ELSE content END AS body
                      FROM ai_chat_message WHERE conversation_id=? AND user_id=? AND valid_flag=1 AND del_flag=0
                    ) visible_messages WHERE LOCATE(LOWER(?),LOWER(body))>0 ORDER BY id DESC LIMIT 1
                    """,(rs,i)->{
                        String body=rs.getString(3);
                        int start=body.offsetByCodePoints(0,Math.max(0,rs.getInt(4)-21));
                        return new Hit(item,rs.getString(1),body.substring(start,Math.min(body.length(),start+term.length()+56)),
                                "1".equals(rs.getString(2))?"问题":"回答");
                    },term,row.getId(),actor,term);
                if(!matches.isEmpty()) hits.add(matches.get(0));
                else if(row.getTitle()!=null && row.getTitle().toLowerCase(java.util.Locale.ROOT)
                        .contains(term.toLowerCase(java.util.Locale.ROOT))) hits.add(new Hit(item,null,null,"标题"));
            } catch(ServiceException revoked) {
                // Omit the entire conversation, including its title and any snippet.
            }
        }
        return CommonResult.success(hits);
    }

    @GetMapping("/catalog")
    public CommonResult<?> catalog() {
        return CommonResult.success(scope.datasets(getUserId()));
    }

    @GetMapping("/tables")
    public CommonResult<List<java.util.Map<String,String>>> tables(@RequestParam("datasourceId") Long datasourceId) {
        var tables=scope.datasets(getUserId()).stream().filter(d->d.source().equals(datasourceId.toString()))
                .flatMap(d->d.definition().tables().stream())
                .map(t->java.util.Map.of("tableName",t.name(),"tableComment",t.label())).distinct().toList();
        if (tables.isEmpty()) throw new ServiceException("ai.scope.denied","数据源不可用");
        return CommonResult.success(tables);
    }

    @Operation(summary = "查询ai聊天对话列表")
    @GetMapping("/myList")
    public CommonResult<List<AiChatConversationRespVO>> myList() {
        List<AiChatConversationDO> list = aiChatConversationService.getChatConversationListByUserId(getUserId());
        Long actor = getUserId();
        list = list.stream().filter(row -> {
            try { scope.requireCurrent(row,actor); return true; }
            catch (ServiceException denied) { return false; }
        }).toList();
        return CommonResult.success(BeanUtils.toBean(list, AiChatConversationRespVO.class));
    }

    @Operation(summary = "获取ai聊天对话详细信息")
    @PreAuthorize("@ss.hasPermi('app:chat:conversation:query')")
    @GetMapping(value = "/{id}")
    public CommonResult<AiChatConversationRespVO> getInfo(@PathVariable("id") Long id) {
        AiChatConversationDO aiChatConversationDO = owned(id);
        return CommonResult.success(BeanUtils.toBean(aiChatConversationDO, AiChatConversationRespVO.class));
    }

    private AiChatConversationDO owned(Long id) {
        AiChatConversationDO row = aiChatConversationService.getAiChatConversationById(id);
        if (row == null || !getUserId().equals(row.getUserId())) throw new ServiceException("ai.scope.denied","会话不可用");
        scope.requireCurrent(row,getUserId());
        return row;
    }

    @Operation(summary = "新增ai聊天对话")
    @PostMapping
    public CommonResult<AiChatConversationSaveRespVO> add(@Valid @RequestBody AiChatConversationSaveReqVO appChatConversation) {
        appChatConversation.setId(null);
        appChatConversation.setUserId(getUserId());
        appChatConversation.setCreatorId(getUserId());
        appChatConversation.setCreateBy(getNickName());
        appChatConversation.setCreateTime(DateUtil.date());
        appChatConversation.setTitle(Optional.ofNullable(appChatConversation.getTitle()).orElseGet(() ->
                MessageUtils.messageWithFallback("ai.chat.title.default", "New Conversation")));
        return CommonResult.success(chatConversationService.createAiChatConversation(appChatConversation));
    }

    @Operation(summary = "修改ai聊天对话")
    @PutMapping
    public CommonResult<Integer> edit(@Valid @RequestBody AiChatConversationSaveReqVO appChatConversation) {
        AiChatConversationDO original = owned(appChatConversation.getId());
        appChatConversation.setUserId(getUserId());
        appChatConversation.setDatasourceId(original.getDatasourceId());
        appChatConversation.setFactTableName(original.getFactTableName());
        appChatConversation.setDimensionTable(original.getDimensionTable());
        appChatConversation.setFactTableComment(original.getFactTableComment());
        appChatConversation.setAssociations(original.getAssociations());
        appChatConversation.setDatasourceType(original.getDatasourceType());
        appChatConversation.setUpdatorId(getUserId());
        appChatConversation.setUpdateBy(getNickName());
        appChatConversation.setUpdateTime(DateUtil.date());
        return CommonResult.toAjax(aiChatConversationService.updateAiChatConversation(appChatConversation));
    }

    @Operation(summary = "删除ai聊天对话")
    @DeleteMapping("/{ids}")
    public CommonResult<Integer> remove(@PathVariable("ids") Long[] ids) {
        for (Long id : ids) owned(id);
        return CommonResult.toAjax(aiChatConversationService.removeAiChatConversation(Arrays.asList(ids)));
    }

    @Operation(summary = "设置关联关系")
    @PostMapping("/setAssociations")
    public CommonResult<Integer> associations(@RequestBody AiChatConversationSaveReqVO appChatConversation) {
        if (StringUtils.isBlank(appChatConversation.getAssociations())) {
            throw new ServiceException("ai.error.relation.required", "Please configure the relationship.");
        }
        AiChatConversationDO original = owned(appChatConversation.getId());
        if (!java.util.Objects.equals(original.getAssociations(),appChatConversation.getAssociations()))
            throw new ServiceException("ai.scope.denied","修改数据范围请新建对话");
        return CommonResult.toAjax(1);
    }
}
