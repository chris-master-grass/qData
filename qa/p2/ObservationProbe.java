package tech.qiantong.qdata.ai.core.service.impl;

import com.alibaba.fastjson2.JSONObject;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import tech.qiantong.qdata.ai.core.vo.ChatMessageSendReqVO;
import tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatConversationDO;
import tech.qiantong.qdata.module.ai.dal.dataobject.model.AiModelDO;
import tech.qiantong.qdata.module.ai.service.chat.*;
import tech.qiantong.qdata.module.ai.service.model.IAiModelService;
import tech.qiantong.qdata.common.database.utils.AesEncryptUtil;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

/** Run against a disposable database and loopback SSE endpoint, with an actual scoped reader. */
public class ObservationProbe {
    static void refused(Runnable action) {
        try { action.run(); } catch(RuntimeException rejected) { return; }
        throw new AssertionError("expected denial");
    }
    public static void main(String[] args) throws Exception {
        var env=System.getenv();
        var ds=new DriverManagerDataSource(env.get("P2_URL"),"coordinator",env.get("P2_PASS"));
        var jdbc=new JdbcTemplate(ds);
        var scope=new ObservationScope(jdbc);
        setField(scope,"allowedProject",71L);
        setField(scope,"allowedSource",12L);
        setField(scope,"users","301");
        setField(scope,"url",env.get("P2_URL"));
        setField(scope,"reader","basin_report");
        setField(scope,"password",env.get("P2_READER_PASS"));
        scope.require(301L,71L,12L,"water_observation","[]");
        refused(()->scope.require(302L,71L,12L,"water_observation","[]"));
        refused(()->scope.require(301L,72L,12L,"water_observation","[]"));
        refused(()->scope.require(301L,71L,12L,"water_observation","[{}]"));
        var models=mock(IAiModelService.class);
        var model=new AiModelDO();
        model.setApiUrl(env.get("P2_ENDPOINT"));
        model.setApiKey(AesEncryptUtil.encrypt("local-fixture"));
        model.setPlatform("OpenAI");
        model.setValidFlag(true);
        model.setName("basin-analytics");
        when(models.getAiModelById(8L)).thenReturn(model);
        var provider=new ChatModelServiceImpl();
        setField(provider,"aiModelService",models);
        setField(provider,"approvedUrl",env.get("P2_ENDPOINT"));
        setField(provider,"approvedModel",8L);
        refused(()->provider.getChatModel(9L));
        var conversation=new AiChatConversationDO();
        conversation.setUserId(301L); conversation.setDatasourceId(12L);
        conversation.setId(31L); conversation.setFactTableName("water_observation");
        var history=mock(IAiChatConversationService.class);
        var messages=mock(IAiChatMessageService.class);
        when(history.getAiChatConversationById(31L)).thenReturn(conversation);
        when(messages.createAiChatMessage(any())).thenReturn(51L,52L);
        var service=new ChatMessageServiceImpl();
        setField(service,"scope",scope);
        setField(service,"chatModelService",provider);
        setField(service,"aiChatConversationService",history);
        setField(service,"aiChatMessageService",messages);
        setField(service,"transaction",new TransactionTemplate(new DataSourceTransactionManager(ds)));
        var request=new ChatMessageSendReqVO();
        request.setConversationId(31L); request.setProjectId(71L);
        request.setReplyType("2"); request.setModelId(8L);
        request.setContent("{\"msg\":\"按站点统计 2026-12-01 当天平均水位\"}");
        request.setRequestId("00000000000040008000000000000861");
        refused(()->service.sendChatMessageStream(request,302L).blockLast());
        var items=service.sendChatMessageStream(request,301L).collectList().block();
        var result=JSONObject.parseObject(items.get(items.size()-1).getReceive().getContent());
        var rows=result.getJSONObject("detailData").getJSONArray("list");
        assert rows.size()==2 && rows.getJSONObject(0).getDoubleValue("level_m")==3
                && rows.getJSONObject(1).getDoubleValue("level_m")==8;
        assert items.stream().map(e->e.getDelta()).filter(Objects::nonNull).collect(java.util.stream.Collectors.joining()).equals(result.getString("msg"));
        assert result.getJSONObject("chatData").getJSONArray("yAxisDataArr").getJSONArray(0).getDoubleValue(0)==3;
        assert result.getString("sql").contains("AVG(water_level_m)");
        if(env.get("P3_ANSWER")!=null) java.nio.file.Files.writeString(java.nio.file.Path.of(env.get("P3_ANSWER")),result.toJSONString());
        var download=new org.springframework.mock.web.MockHttpServletResponse();
        var details=result.getJSONObject("detailData");
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(ChatMessageServiceImpl.class,"exportByList",
            download,details.getList("label",String.class),details.getList("list",JSONObject.class),"断面日均水位");
        byte[] excel=download.getContentAsByteArray();
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(excel))) {
            var sheet=book.getSheetAt(0);
            assert sheet.getLastRowNum()==2 && sheet.getRow(1).getCell(0).getStringCellValue().equals("A");
            assert Double.parseDouble(sheet.getRow(1).getCell(1).getStringCellValue())==3;
            assert Double.parseDouble(sheet.getRow(2).getCell(1).getStringCellValue())==8;
        }
        if(env.get("P3_DETAIL")!=null) java.nio.file.Files.write(java.nio.file.Path.of(env.get("P3_DETAIL")),excel);
        var sent=new tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatMessageDO();
        sent.setId(51L);sent.setConversationId(31L);sent.setType("1");sent.setUserId(301L);sent.setReplyType("2");sent.setContent(request.getContent());
        var saved=new tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatMessageDO();
        saved.setId(52L);saved.setReplyId(51L);saved.setConversationId(31L);saved.setType("2");saved.setUserId(301L);saved.setReplyType("2");saved.setContent(result.toJSONString());
        when(messages.getChatMessageListByConversationId(31L)).thenReturn(List.of(sent,saved));
        assert service.sendChatMessageStream(request,301L).blockLast().getReceive().getId()==52L;
        verify(messages,times(2)).createAiChatMessage(any());
        request.setRequestId("00000000000040008000000000000862");
        request.setContextFlag(true);
        request.setContent(JSONObject.of("msg","同一天各站最高水位是多少").toJSONString());
        var next=JSONObject.parseObject(service.sendChatMessageStream(request,301L).blockLast().getReceive().getContent());
        assert next.getString("sql").contains("MAX(water_level_m)") && next.getString("msg").contains("4 米");
        assert next.getString("day").equals("2026-12-01");
        System.out.println("Follow-up MAX A=4 B=8, delta reconstruction, chart, duplicate replay OK");
        String plan="{\"table\":\"water_observation\",\"field\":\"water_level_m\",\"operation\":\"AVG\",\"date\":\"2026-12-01\",\"group\":\"station_code\"}";
        for(String bad:List.of("UPDATE water_observation SET water_level_m=0","SELECT 1; SELECT 2",
                plan.replace("water_level_m","operator_name"),plan.replace("water_observation","station_registry"),
                plan+" {}",plan.replace("AVG","DELETE"),"{}")) refused(()->ObservationQuery.parse(bad,LocalDate.now()));
        try(var db=scope.open()) {
            var empty=ObservationQuery.parse(plan.replace("12-01","12-06"),LocalDate.now()).execute(db);
            assert empty.getJSONObject("detailData").getJSONArray("list").isEmpty();
        }
        if (env.containsKey("P4_RUN")) {
            String dims=JSONObject.of("tableName","station_registry").toJSONString();
            String join="["+dims+"]";
            jdbc.update("INSERT INTO att_project_user_rel VALUES(71,302,1,0)");
            setField(scope,"users","301,302");
            setField(scope,"districtUsers","301");
            scope.require(302L,71L,12L,"water_observation","[]");
            refused(()->scope.require(302L,71L,12L,"water_observation",join));
            refused(()->ObservationQuery.parse(plan.replace("}",",\"dimension\":\"district\"}"),LocalDate.now()));
            conversation.setDimensionTable(join);
            request.setRequestId("00000000000040008000000000000863");
            request.setContent(JSONObject.of("msg","同一天最高的是哪个站，属于哪个区").toJSONString());
            var slow=mock(org.springframework.ai.chat.model.ChatModel.class);
            when(slow.stream(any(org.springframework.ai.chat.prompt.Prompt.class))).thenReturn(reactor.core.publisher.Flux.never());
            var timeout=mock(tech.qiantong.qdata.ai.core.service.IChatModelService.class);
            when(timeout.getChatModel(8L)).thenReturn(slow);
            setField(service,"chatModelService",timeout);
            setField(service,"timeoutSeconds",1);
            try {service.sendChatMessageStream(request,301L).blockLast();throw new AssertionError();}
            catch(RuntimeException e){assert reactor.core.Exceptions.unwrap(e) instanceof java.util.concurrent.TimeoutException;}
            verify(messages,times(4)).createAiChatMessage(any());
            setField(service,"chatModelService",provider);
            setField(service,"timeoutSeconds",30);
            var best=JSONObject.parseObject(service.sendChatMessageStream(request,301L).blockLast().getReceive().getContent());
            assert best.getString("msg").contains("B 站 乙区 8 米");
            assert best.getJSONObject("detailData").getJSONArray("list").size()==1;
            assert jdbc.queryForObject("SELECT CONCAT(w.station_code,district) FROM water_observation w JOIN station_registry r ON w.station_code=r.station_code WHERE obs_date='2026-12-01' GROUP BY w.station_code,district ORDER BY AVG(water_level_m) DESC LIMIT 1",String.class).equals("B乙区");
            saved.setContent(best.toJSONString());
            sent.setContent(request.getContent());
            assert service.sendChatMessageStream(request,301L).blockLast().getReceive().getId()==52L;
            verify(messages,times(6)).createAiChatMessage(any());
            when(messages.getById(52L)).thenReturn(saved);
            var auth=new tech.qiantong.qdata.common.core.domain.model.LoginUser();
            auth.setUserId(301L);
            var security=org.springframework.security.core.context.SecurityContextHolder.getContext();
            security.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(auth,null));
            var http=new org.springframework.mock.web.MockHttpServletRequest();
            http.addHeader("X-QData-Project","71");
            org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(new org.springframework.web.context.request.ServletRequestAttributes(http));
            var export=new tech.qiantong.qdata.ai.core.vo.ChatMessageExportDetailDataReqVO();
            export.setConversationId(31L);export.setMessageId(52L);
            var file=new org.springframework.mock.web.MockHttpServletResponse();
            service.exportDetailData(file,export);
            try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(file.getContentAsByteArray()))) {
                assert "乙区".equals(book.getSheetAt(0).getRow(1).getCell(2).getStringCellValue());
            }
            if(env.containsKey("P4_BEST")) java.nio.file.Files.writeString(java.nio.file.Path.of(env.get("P4_BEST")),best.toJSONString());
            auth.setUserId(302L);
            refused(()->service.exportDetailData(file,export));
            auth.setUserId(301L);
            setField(scope,"districtUsers","");
            refused(()->service.exportDetailData(file,export));
            refused(()->scope.requireCurrent(conversation,301L));
            refused(()->service.sendChatMessageStream(request,301L).blockLast());
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
            conversation.setDimensionTable("[]");
            System.out.println("P4 OK "+best.getString("msg")+" timeout retry, replay, export, revocation");
        }
        jdbc.update("UPDATE att_project_user_rel SET valid_flag='0' WHERE user_id=301");
        refused(()->service.sendChatMessageStream(request,301L).blockLast());
        System.out.println("Observation checks passed: "+result.getString("msg"));
    }
}
