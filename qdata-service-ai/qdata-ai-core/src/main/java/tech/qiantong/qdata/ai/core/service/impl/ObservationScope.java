package tech.qiantong.qdata.ai.core.service.impl;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tech.qiantong.qdata.common.exception.ServiceException;

@Service
public class ObservationScope {
    private final JdbcTemplate metadata;
    @Value("${QDATA_AI_PROJECT_ID:0}") private long allowedProject;
    @Value("${QDATA_AI_SOURCE_ID:0}") private long allowedSource;
    @Value("${QDATA_AI_USERS:}") private String users;
    @Value("${QDATA_AI_READ_URL:}") private String url;
    @Value("${QDATA_AI_READER:}") private String reader;
    @Value("${QDATA_AI_READ_PASSWORD:}") private String password;

    public ObservationScope(JdbcTemplate metadata) { this.metadata = metadata; }

    @Value("${QDATA_AI_DISTRICT_USERS:}") private String districtUsers = "";

    static boolean withDistrict(String dimensions) {
        if (dimensions == null || dimensions.isBlank()) return false;
        try {
            var tables = new com.fasterxml.jackson.databind.ObjectMapper()
                    .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                    .readTree(dimensions);
            if (tables.isArray() && tables.isEmpty()) return false;
            if (tables.isArray() && tables.size()==1 && "station_registry".equals(tables.get(0).path("tableName").asText())
                    && tables.get(0).size()==(tables.get(0).has("tableComment") ? 2 : 1)) return true;
        } catch (java.io.IOException ignored) { }
        throw denied();
    }

    public boolean canJoin(Long actor) {
        return actor != null && Arrays.asList(districtUsers.split(",")).contains(actor.toString());
    }

    public boolean canListModels(Long actor) {
        try {
            requireSource(actor, allowedSource);
            return true;
        } catch (ServiceException denied) {
            return false;
        }
    }

    public void requireSource(Long user, Long source) {
        require(user, currentProject(), source, ObservationQuery.TABLE, null);
    }

    void require(Long user, Long project, Long source, String table, String dimensions) {
        if (allowedProject <= 0 || allowedSource <= 0 || user == null || project == null || project != allowedProject
                || source == null || source != allowedSource || !ObservationQuery.TABLE.equals(table)
                || withDistrict(dimensions) && !canJoin(user)
                || !Arrays.asList(users.split(",")).contains(user.toString())
                || !url.startsWith("jdbc:mysql://") || reader.isBlank() || "root".equalsIgnoreCase(reader) || password.isBlank())
            throw denied();
        Integer matched = metadata.queryForObject("""
            SELECT COUNT(*) FROM att_project p
              JOIN att_project_user_rel u ON u.project_id=p.id AND u.del_flag='0' AND u.valid_flag='1'
              JOIN da_datasource_project_rel r ON r.project_id=p.id AND r.project_code=p.code AND r.valid_flag='1'
              JOIN da_datasource d ON d.id=r.datasource_id AND d.del_flag='0' AND d.valid_flag='1'
            WHERE p.id=? AND p.valid_flag='1' AND p.del_flag='0' AND u.user_id=? AND d.id=?
            """, Integer.class, project, user, source);
        if (matched == null || matched < 1) throw denied();
    }

    public void requireCurrent(tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatConversationDO conversation,Long actor) {
        if(conversation==null || actor==null || !actor.equals(conversation.getUserId()) ||
                Boolean.FALSE.equals(conversation.getValidFlag())) throw denied();
        require(actor,currentProject(),conversation.getDatasourceId(),conversation.getFactTableName(),conversation.getDimensionTable());
    }

    private Long currentProject() {
        var attributes=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        String id=attributes instanceof org.springframework.web.context.request.ServletRequestAttributes request
                ? request.getRequest().getHeader("X-QData-Project") : null;
        if(id==null || !id.matches("[0-9]{1,18}")) throw denied();
        try {
            return Long.valueOf(id);
        } catch (NumberFormatException invalid) {
            throw denied();
        }
    }

    static ServiceException denied() {
        return new ServiceException("ai.scope.denied", "当前账号、项目或数据范围未授权");
    }

    Connection open() throws SQLException {
        Properties props = new Properties();
        props.setProperty("user",reader);
        props.setProperty("password",password);
        props.setProperty("connectTimeout","5000");
        props.setProperty("socketTimeout","16000");
        props.setProperty("allowMultiQueries","false");
        return DriverManager.getConnection(url,props);
    }
}
