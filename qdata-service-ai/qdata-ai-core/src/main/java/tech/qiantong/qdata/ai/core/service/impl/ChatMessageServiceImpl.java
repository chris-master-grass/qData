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

import com.alibaba.fastjson2.JSONObject;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import tech.qiantong.qdata.ai.core.enums.ChatMessageTypeEnum;
import tech.qiantong.qdata.ai.core.enums.ReplyTypeEnum;
import tech.qiantong.qdata.ai.core.service.IChatMessageService;
import tech.qiantong.qdata.ai.core.service.IChatModelService;
import tech.qiantong.qdata.ai.core.utils.AiUtils;
import tech.qiantong.qdata.ai.core.vo.ChatMessageExportDetailDataReqVO;
import tech.qiantong.qdata.ai.core.vo.ChatMessageSendReqVO;
import tech.qiantong.qdata.ai.core.vo.ChatMessageSendRespVO;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.common.utils.DateUtils;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.module.ai.controller.admin.chat.vo.AiChatMessageSaveReqVO;
import tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatConversationDO;
import tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatMessageDO;
import tech.qiantong.qdata.module.ai.service.chat.IAiChatConversationService;
import tech.qiantong.qdata.module.ai.service.chat.IAiChatMessageService;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * <P>
 * Purpose:
 * </p>
 *
 * @author: FXB
 * @create: 2026-04-07 14:18
 **/
@Service
public class ChatMessageServiceImpl implements IChatMessageService {


    private static final int TITLE_MAX_LENGTH = 10;
    private static final String USER_MESSAGE_TYPE = "1";
    private static final String AI_MESSAGE_TYPE = "2";
    private static final String CONTEXT_FLAG_ENABLED = "1";
    private static final String CONTEXT_FLAG_DISABLED = "0";
    private static final String DATE_FORMAT_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final int EXCEL_COLUMN_WIDTH = 25 * 256;
    private static final short HEADER_ROW_HEIGHT = 2 * 200;
    private static final short DATA_ROW_HEIGHT = 4 * 200;
    private static final short HEADER_FONT_SIZE = 24;
    private static final short CONTENT_FONT_SIZE = 11;
    private static final String FONT_NAME = "宋体";


    @Resource
    private IChatModelService chatModelService;

    @Resource
    private IAiChatMessageService aiChatMessageService;

    @Resource
    private IAiChatConversationService aiChatConversationService;

    @Resource
    private ObservationScope scope;
    @org.springframework.beans.factory.annotation.Value("${QDATA_AI_TIMEOUT_SECONDS:30}")
    private int timeoutSeconds = 30;
    @Resource
    private org.springframework.transaction.support.TransactionTemplate transaction;

    private record Access(AiChatConversationDO row, AnalysisCatalog.Scope bound) {
        boolean district() { return bound==null && ObservationScope.withDistrict(row.getDimensionTable()); }
    }

    private Access authorize(ChatMessageSendReqVO request, Long userId) {
        AiChatConversationDO row=aiChatConversationService.getAiChatConversationById(request.getConversationId());
        return new Access(row,scope.check(row,userId,request.getProjectId()));
    }

    private static ChatMessageSendRespVO progress(String stage) {
        ChatMessageSendRespVO event=new ChatMessageSendRespVO();
        event.setStage(stage);
        return event;
    }

    @Override
    public Flux<ChatMessageSendRespVO> sendChatMessageStream(ChatMessageSendReqVO request, Long userId) {
        return Flux.defer(() -> {
            Access access=authorize(request,userId);
            boolean district=access.district();
            AnalysisCatalog.Scope bound=access.bound();
            String previous=null;
            String question = JSONObject.parseObject(request.getContent()).getString("msg");
            if (StringUtils.isBlank(question) || question.length()>1000
                    || !java.util.Set.of("1","2").contains(request.getReplyType())) throw ObservationScope.denied();
            String key=request.getRequestId();
            if(key!=null && !key.matches("[0-9a-fA-F-]{32,36}")) throw ObservationScope.denied();
            JSONObject input=JSONObject.of("msg",question);
            if(key!=null) input.put("requestId",key);
            request.setContent(input.toJSONString());
            List<AiChatMessageDO> history=aiChatMessageService.getChatMessageListByConversationId(request.getConversationId());
            String context="";
            for (AiChatMessageDO prior:history) {
                if(Boolean.FALSE.equals(prior.getValidFlag()) || !userId.equals(prior.getUserId()) || !request.getConversationId().equals(prior.getConversationId())) continue;
                if(!com.alibaba.fastjson2.JSON.isValidObject(prior.getContent())) continue;
                JSONObject body=JSONObject.parseObject(prior.getContent());
                if(key!=null && USER_MESSAGE_TYPE.equals(prior.getType()) && key.equals(body.getString("requestId"))) {
                    if(!question.equals(body.getString("msg")) || !request.getReplyType().equals(prior.getReplyType()))
                        throw ObservationScope.denied();
                    for(AiChatMessageDO saved:history) {
                        if(!Boolean.FALSE.equals(saved.getValidFlag()) && userId.equals(saved.getUserId()) && request.getConversationId().equals(saved.getConversationId()) &&
                                AI_MESSAGE_TYPE.equals(saved.getType()) && prior.getId().equals(saved.getReplyId())) {
                            AiChatMessageSaveReqVO sent=new AiChatMessageSaveReqVO();
                            sent.setId(prior.getId()); sent.setContent(prior.getContent()); sent.setCreateTime(prior.getCreateTime());
                            sent.setReplyType(prior.getReplyType());
                            return Flux.just(messageSent("loading",sent),messageEnd(saved.getId(),saved.getContent(),saved.getReplyType()));
                        }
                    }
                    throw ObservationScope.denied();
                }
                if(Boolean.TRUE.equals(request.getContextFlag()) && AI_MESSAGE_TYPE.equals(prior.getType())) {
                    if (bound!=null && body.containsKey("plan")) previous=body.getString("plan");
                    String day=body.getString("day"), op=body.getString("operation");
                    if(day!=null && day.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") && op!=null && op.matches("AVG|MIN|MAX"))
                        context="上一轮限定日期为 "+day+"，按站聚合方式为 "+op+"。追问未指定日期或聚合方式时沿用对应条件。";
                }
            }
            request.setContextFlag(Boolean.TRUE.equals(request.getContextFlag()));
            ChatModel model = chatModelService.getChatModel(request.getModelId());
            context += "只取最高站时添加整数 top=1，按上一轮聚合结果排名。";
            if (district) context += "仅允许按站码关联登记分区，询问分区时添加 dimension 值 district。";
            var today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
            String prior=previous;
            String system=bound==null ? ObservationQuery.INSTRUCTION+context : AnalysisQuery.prompt(bound,prior,today);
            Prompt prompt=new Prompt(List.of(new SystemMessage(system),new UserMessage(question)));
            Flux<ChatMessageSendRespVO> response=model.stream(prompt).mapNotNull(AiUtils::getChatResponseContent)
                    .filter(chunk -> !chunk.isEmpty())
                    .reduce(new StringBuilder(), (buf, text) -> {
                        if (buf.length()+text.length()>(bound==null?2048:8192)) throw ObservationScope.denied();
                        return buf.append(text);
                    }).timeout(java.time.Duration.ofSeconds(Math.max(1,Math.min(30,timeoutSeconds))))
                    .publishOn(Schedulers.boundedElastic())
                    .flatMapMany(buf -> {
                        Flux<ChatMessageSendRespVO> query=Flux.defer(()->{
                            Access current=authorize(request,userId);
                            if (district!=current.district() || !java.util.Objects.equals(bound,current.bound()))
                                throw ObservationScope.denied();
                            JSONObject result;
                            try (Connection db = scope.open(current.row().getDatasourceId())) {
                                result = bound==null ? ObservationQuery.parse(buf.toString(),today,district).execute(db)
                                        : AnalysisQuery.compile(bound,buf.toString(),prior,today,
                                            db.getMetaData().getURL().startsWith("jdbc:dm:")).execute(db);
                            } catch (SQLException failure) {
                                return Flux.error(new IllegalStateException("Read-only query unavailable"));
                            }
                            if ("1".equals(request.getReplyType())) {
                                JSONObject text = JSONObject.of("success",true,"type",ChatMessageTypeEnum.MSG.getType(),
                                        "msg",result.getString("msg"),"truncated",result.getBoolean("truncated"));
                                text.put("day",result.getString("day"));
                                text.put("operation",result.getString("operation"));
                                if (bound!=null) text.put("plan",result.getString("plan"));
                                result=text;
                            }
                            String answer = result.toJSONString(com.alibaba.fastjson2.JSONWriter.Feature.WriteMapNullValue);
                            return Flux.fromIterable(transaction.execute(status -> {
                                Access latest=authorize(request,userId);
                                if (!java.util.Objects.equals(bound,latest.bound()) || district!=latest.district())
                                    throw ObservationScope.denied();
                                AiChatConversationDO conversation = latest.row();
                                if (aiChatMessageService.getChatMessageListByConversationId(request.getConversationId()).isEmpty()) {
                                    conversation.setTitle(StringUtils.substring(question,0,TITLE_MAX_LENGTH));
                                    aiChatConversationService.updateById(conversation);
                                }
                                AiChatMessageSaveReqVO user = saveUserMessage(request,userId);
                                AiChatMessageSaveReqVO robot = new AiChatMessageSaveReqVO();
                                robot.setReplyId(user.getId());
                                robot.setReplyType(request.getReplyType());
                                robot.setConversationId(conversation.getId());
                                robot.setContextFlag(user.getContextFlag());
                                robot.setContent(answer);
                                Long id = saveRobotMessage(robot,userId).getId();
                                List<ChatMessageSendRespVO> events=new ArrayList<>();
                                events.add(messageSent("loading",user));
                                if(request.getRequestId()!=null) {
                                    String summary=JSONObject.parseObject(answer).getString("msg");
                                    for(int start=0;start<summary.length();) {
                                        int end=summary.offsetByCodePoints(start,Math.min(12,summary.codePointCount(start,summary.length())));
                                        ChatMessageSendRespVO event=new ChatMessageSendRespVO();
                                        event.setDelta(summary.substring(start,end));
                                        events.add(event);
                                        start=end;
                                    }
                                }
                                events.add(messageEnd(id,answer,request.getReplyType()));
                                return events;
                            }));
                        });
                        return bound==null ? query : query.startWith(progress("正在校验范围并执行只读查询"));
                    });
            return bound==null ? response : response.startWith(progress("正在解析问题与分析条件"));
        }).subscribeOn(Schedulers.boundedElastic());
    }

    @Override
    public void exportDetailData(HttpServletResponse response, ChatMessageExportDetailDataReqVO exportDetailDataReqVO) {
        //Get message data
        AiChatMessageDO message = aiChatMessageService.getById(exportDetailDataReqVO.getMessageId());
        if (message == null || Boolean.FALSE.equals(message.getValidFlag()) || !message.getConversationId().equals(exportDetailDataReqVO.getConversationId()) || !tech.qiantong.qdata.common.utils.SecurityUtils.getUserId().equals(message.getUserId())) {
            throw new ServiceException("ai.error.message.notfound", "Message does not exist");
        }
        scope.requireCurrent(aiChatConversationService.getAiChatConversationById(message.getConversationId()),message.getUserId());
        if (!AI_MESSAGE_TYPE.equals(message.getType())) throw ObservationScope.denied();
        if (StringUtils.isBlank(message.getReplyType()) || !ReplyTypeEnum.CHART.getType().equals(message.getReplyType())) {
            throw new ServiceException("ai.error.message.export.unsupported", "This message does not support export");
        }
        if (StringUtils.isBlank(message.getContent())) {
            throw new ServiceException("ai.error.message.content.empty", "Message content is empty");
        }

        JSONObject content = JSONObject.parseObject(message.getContent());
        JSONObject detailData = content.getJSONObject("detailData");
        if (detailData == null) {
            throw new ServiceException("ai.error.message.content.error", "Message content error");
        }

        List<String> label = detailData.getList("label", String.class);
        List<JSONObject> dataList = detailData.getList("list", JSONObject.class);
        if (dataList == null || dataList.isEmpty()) {
            throw new ServiceException("ai.error.message.content.error", "Message content error");
        }

        //Export
        exportByList(response, label, dataList, content.getList("selectColumn",String.class),
                MessageUtils.messageWithFallback("ai.export.detail.title", "Detail List"));
    }

    private static void exportByList(HttpServletResponse response, List<String> labels, List<JSONObject> rows, String sheet) {
        List<String> order=rows.get(0).containsKey("district") ? List.of("station_code","level_m","district") : List.of("station_code","level_m");
        exportByList(response,labels,rows,order,sheet);
    }

    @lombok.SneakyThrows
    private static void exportByList(HttpServletResponse response, List<String> labelList, List<JSONObject> dataList,
                                     List<String> order, String sheetName) {
        if (dataList == null || dataList.isEmpty()) {
            throw new ServiceException("ai.error.form.notfound", "No form information available");
        }

        if (order==null || order.isEmpty() || order.size()>12 || new java.util.HashSet<>(order).size()!=order.size()) throw ObservationScope.denied();
        if (labelList==null || labelList.size()!=order.size() || dataList.size()>500 || dataList.stream().anyMatch(
                row->!row.keySet().equals(new java.util.HashSet<>(order)))) throw ObservationScope.denied();

        //1. Create a workbook
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            //Header field font
            XSSFFont headFont = workbook.createFont();
            //Font height
            headFont.setFontHeightInPoints(HEADER_FONT_SIZE);
            //Font
            headFont.setFontName(FONT_NAME);
            headFont.setBold(true);

            // Set cell type
            XSSFCellStyle headCellStyle = workbook.createCellStyle();
            headCellStyle.setFont(headFont);
            //Horizontal layout: centered
            headCellStyle.setAlignment(HorizontalAlignment.CENTER);
            //Center vertically
            headCellStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            headCellStyle.setWrapText(true);

            //Annotation and stroke font
            XSSFFont font = workbook.createFont();
            //Font height
            font.setFontHeightInPoints(CONTENT_FONT_SIZE);
            //Font
            font.setFontName(FONT_NAME);

            //Column style
            XSSFCellStyle cellStyle = workbook.createCellStyle();
            cellStyle.setFont(font);
            //Horizontal layout: centered
            cellStyle.setAlignment(HorizontalAlignment.CENTER);
            //Center vertically
            cellStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            cellStyle.setWrapText(true);

            //2. Create worksheet
            XSSFSheet sheet = workbook.createSheet(sheetName);

            //Freeze first row
            sheet.createFreezePane(0, 1, 0, 1);

            //3. Create field row
            XSSFRow headerRow = sheet.createRow(0);
            headerRow.setHeight(HEADER_ROW_HEIGHT);

            for (int i = 0; i < labelList.size(); i++) {
                //Set default width
                sheet.setColumnWidth(i, EXCEL_COLUMN_WIDTH);
                XSSFCell cell = headerRow.createCell(i);
                cell.setCellStyle(cellStyle);
                cell.setCellValue(labelList.get(i));
            }

            //4. data row
            SimpleDateFormat dateFormat = new SimpleDateFormat(DATE_FORMAT_PATTERN);
            for (int i = 0; i < dataList.size(); i++) {
                Map<String, Object> map = dataList.get(i);
                //Data row
                XSSFRow dataRow = sheet.createRow(i + 1);
                dataRow.setHeight(DATA_ROW_HEIGHT);

                int columnIndex = 0;
                for (String key : order) {
                    Object valueObj = map.get(key);
                    String value = "";
                    if (valueObj instanceof Date) {
                        // If it is a date type, convert it to a fixed format string
                        value = dateFormat.format((Date) valueObj);
                    } else {
                        value = java.util.Objects.toString(valueObj,"");
                    }

                    XSSFCell cell = dataRow.createCell(columnIndex);
                    cell.setCellStyle(cellStyle);
                    cell.setCellValue(value);
                    columnIndex++;
                }
            }

            if (response != null) {
                //5. Output stream output
                try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                    workbook.write(baos);
                    baos.flush();

                    byte[] data = baos.toByteArray();
                    response.setCharacterEncoding("UTF-8");
                    response.setHeader("Content-Disposition", "attachment;filename=" + URLEncoder.encode(sheetName + ".xlsx", "UTF-8"));
                    response.setHeader("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                    response.setContentLength(data.length);
                    response.getOutputStream().write(data);
                    response.getOutputStream().flush();
                }
            }
        }
    }

    /**
     * The message ends and the reference document fragment is stored
     */
    public ChatMessageSendRespVO messageEnd(Long saveId, String content, String replyType) {
        // Send complete answer data
        ChatMessageSendRespVO sendRespVO = new ChatMessageSendRespVO();
        ChatMessageSendRespVO.Message message = new ChatMessageSendRespVO.Message();
        message.setId(saveId);
        message.setContent(content);
        message.setType(AI_MESSAGE_TYPE);
        message.setReplyType(replyType);
        // Receive messages
        sendRespVO.setReceive(message);
        return sendRespVO;
    }

    /**
     * Streaming data processing
     *
     * @param content
     * @param chatMessageSaveReqVO
     * @return
     */
    public ChatMessageSendRespVO messageSent(String content, AiChatMessageSaveReqVO chatMessageSaveReqVO) {
        ChatMessageSendRespVO sendRespVO = new ChatMessageSendRespVO();
        // Bot reply to message
        ChatMessageSendRespVO.Message message = new ChatMessageSendRespVO.Message();
        message.setType(AI_MESSAGE_TYPE);
        message.setContent(content);
        message.setCreateTime(DateUtils.getNowDate());
        message.setReplyType(chatMessageSaveReqVO.getReplyType());
        sendRespVO.setReceive(message); // Receive messages

        // User sends message
        ChatMessageSendRespVO.Message messageUser = new ChatMessageSendRespVO.Message();
        messageUser.setType(USER_MESSAGE_TYPE);
        messageUser.setContent(chatMessageSaveReqVO.getContent());
        messageUser.setCreateTime(chatMessageSaveReqVO.getCreateTime());
        messageUser.setId(chatMessageSaveReqVO.getId());
        sendRespVO.setSend(messageUser); // Send message

        return sendRespVO;
    }

    public AiChatMessageSaveReqVO saveUserMessage(ChatMessageSendReqVO sendReqVO, Long userId) {
        AiChatMessageSaveReqVO chatMessageSaveReqVO = new AiChatMessageSaveReqVO();
        chatMessageSaveReqVO.setConversationId(sendReqVO.getConversationId());
        chatMessageSaveReqVO.setUserId(userId);
        chatMessageSaveReqVO.setType(USER_MESSAGE_TYPE);
        chatMessageSaveReqVO.setReplyType(sendReqVO.getReplyType());
        chatMessageSaveReqVO.setContent(sendReqVO.getContent());
        chatMessageSaveReqVO.setContextFlag(sendReqVO.getContextFlag() ? CONTEXT_FLAG_ENABLED : CONTEXT_FLAG_DISABLED);
        chatMessageSaveReqVO.setCreateTime(DateUtils.getNowDate());

        Long id = aiChatMessageService.createAiChatMessage(chatMessageSaveReqVO);
        chatMessageSaveReqVO.setId(id);
        return chatMessageSaveReqVO;
    }

    /**
     * Save bot message
     *
     * @param userId
     * @return
     */
    public AiChatMessageSaveReqVO saveRobotMessage(AiChatMessageSaveReqVO chatMessageSaveReqVO, Long userId) {
        chatMessageSaveReqVO.setUserId(userId);
        chatMessageSaveReqVO.setType(AI_MESSAGE_TYPE);
        chatMessageSaveReqVO.setReplyType(chatMessageSaveReqVO.getReplyType());

        Long id = aiChatMessageService.createAiChatMessage(chatMessageSaveReqVO);
        chatMessageSaveReqVO.setId(id);
        return chatMessageSaveReqVO;
    }
}
