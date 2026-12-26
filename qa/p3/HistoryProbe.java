import java.util.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tech.qiantong.qdata.ai.controller.admin.chat.ChatMessageController;
import tech.qiantong.qdata.ai.core.service.impl.ObservationScope;
import tech.qiantong.qdata.module.ai.dal.dataobject.chat.*;
import tech.qiantong.qdata.module.ai.service.chat.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class HistoryProbe {
    static class Controller extends ChatMessageController {
        Long actor=301L;
        @Override public Long getUserId(){return actor;}
    }
    static void reject(Runnable call) {
        try { call.run(); throw new AssertionError("unauthorized"); }
        catch (org.springframework.security.access.AccessDeniedException | tech.qiantong.qdata.common.exception.ServiceException expected) {}
    }
    public static void main(String[] args) {
        var db=mock(JdbcTemplate.class);
        when(db.queryForObject(anyString(),eq(Integer.class),eq(71L),eq(301L),eq(12L))).thenReturn(1);
        when(db.queryForObject(anyString(),eq(Integer.class),eq("12"),eq("basin"),eq("basin"),anyBoolean())).thenReturn(0);
        var scope=new ObservationScope(db);
        setField(scope,"allowedProject",71L);
        setField(scope,"allowedSource",12L);
        setField(scope,"users","301");
        setField(scope,"url","jdbc:mysql://127.0.0.1/basin");
        setField(scope,"reader","basin_report");
        setField(scope,"password",UUID.randomUUID().toString());
        var history=mock(IAiChatConversationService.class);
        var messages=mock(IAiChatMessageService.class);
        var chat=new AiChatConversationDO();
        chat.setId(31L);chat.setUserId(301L);chat.setDatasourceId(12L);chat.setFactTableName("water_observation");
        when(history.getAiChatConversationById(31L)).thenReturn(chat);
        var user=new AiChatMessageDO();user.setId(51L);user.setUserId(301L);user.setConversationId(31L);
        var robot=new AiChatMessageDO();robot.setId(52L);robot.setUserId(301L);robot.setConversationId(31L);robot.setReplyId(51L);
        when(messages.getById(52L)).thenReturn(robot);
        when(messages.getChatMessageListByConversationId(31L)).thenReturn(List.of(user,robot));
        when(messages.list(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(List.of(user,robot));
        when(messages.removeAiChatMessage(any())).thenReturn(2);
        var controller=new Controller();
        setField(controller,"scope",scope);
        setField(controller,"aiChatMessageService",messages);
        setField(controller,"aiChatConversationService",history);
        var request=new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        request.addHeader("X-QData-Project","72");
        reject(()->controller.getChatMessageListByConversationId(31L));
        request.removeHeader("X-QData-Project");
        request.addHeader("X-QData-Project","71");
        assert controller.getChatMessageListByConversationId(31L).getData().size()==2;
        controller.actor=302L;
        assert controller.getChatMessageListByConversationId(31L).getData().isEmpty();
        reject(()->controller.remove(new Long[]{52L}));
        verify(messages,never()).removeAiChatMessage(any());
        controller.actor=301L;
        controller.remove(new Long[]{52L});
        verify(messages).removeAiChatMessage(Set.of(51L,52L));
        RequestContextHolder.resetRequestAttributes();
        System.out.println("History OK owner, other project, other user, paired deletion");
    }
}
