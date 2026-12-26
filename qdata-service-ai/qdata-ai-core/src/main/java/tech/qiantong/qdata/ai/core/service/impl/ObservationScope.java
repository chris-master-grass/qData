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

    @org.springframework.beans.factory.annotation.Autowired private AnalysisCatalog catalog;

    public boolean dynamic() { return catalog!=null && catalog.enabled; }

    public java.util.List<AnalysisCatalog.Dataset> datasets(Long actor) {
        if (dynamic()) return catalog.list(actor,currentProject());
        requireSource(actor,allowedSource);
        var tables=new java.util.ArrayList<AnalysisCatalog.Table>();
        tables.add(new AnalysisCatalog.Table(ObservationQuery.TABLE,"水位观测",java.util.List.of()));
        if (canJoin(actor)) tables.add(new AnalysisCatalog.Table("station_registry","站点分区",java.util.List.of()));
        return java.util.List.of(new AnalysisCatalog.Dataset("legacy","水位观测",String.valueOf(allowedSource),
                "水文监测",new AnalysisCatalog.Definition(tables,java.util.List.of())));
    }

    void prepare(tech.qiantong.qdata.module.ai.controller.admin.chat.vo.AiChatConversationSaveReqVO req) {
        if (dynamic()) {
            var bound=catalog.resolve(req.getUserId(),currentProject(),req.getDatasourceId(),req.getFactTableName(),
                    req.getAssociations(),false);
            req.setAssociations(bound.binding());
            req.setFactTableComment(bound.root().label());
            req.setDimensionTable(bound.dimensions());
        } else {
            require(req.getUserId(),currentProject(),req.getDatasourceId(),req.getFactTableName(),req.getDimensionTable());
            req.setAssociations("[]");
        }
        req.setDatasourceType("MySql");
    }

    AnalysisCatalog.Scope check(tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatConversationDO row,
                                Long actor, Long project) {
        if (row==null || actor==null || !actor.equals(row.getUserId()) || Boolean.FALSE.equals(row.getValidFlag()))
            throw denied();
        if (dynamic()) return catalog.resolve(actor,project,row.getDatasourceId(),row.getFactTableName(),row.getAssociations(),true);
        if (row.getAssociations()!=null && row.getAssociations().stripLeading().startsWith("{")) throw denied();
        require(actor,project,row.getDatasourceId(),row.getFactTableName(),row.getDimensionTable());
        return null;
    }

    Connection open(Long source) throws SQLException {
        return dynamic() ? catalog.open(source) : open();
    }

    public boolean canListModels(Long actor) {
        try {
            if (dynamic()) return !datasets(actor).isEmpty();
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
        Integer restricted = metadata.queryForObject("""
            SELECT COUNT(*) FROM dg_scoped_field_policy WHERE source_id=? AND policy_category<>0 AND
                (resolved=0 OR (database_name=? AND schema_name=?)) AND
                ((table_name='water_observation' AND column_name IN ('station_code','obs_date','water_level_m'))
                 OR (? AND table_name='station_registry' AND column_name IN ('station_code','district','active_flag')))
            """, Integer.class, source.toString(), database(url), database(url), withDistrict(dimensions));
        if (restricted == null || restricted != 0) throw denied();
    }

    static String database(String url) {
        try {
            if(url.startsWith("jdbc:mysql://")) {
                String path=java.net.URI.create(url.substring(5)).getPath();
                if(path!=null && path.matches("/[a-zA-Z0-9_]+")) return path.substring(1).toLowerCase(java.util.Locale.ROOT);
            }
        } catch (IllegalArgumentException invalidUrl) {
            // Keep connection details out of the response.
        }
        throw denied();
    }

    public void requireCurrent(tech.qiantong.qdata.module.ai.dal.dataobject.chat.AiChatConversationDO conversation,Long actor) {
        check(conversation,actor,currentProject());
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
        return connect(url,reader,password);
    }

    static Connection connect(String url, String reader, String password) throws SQLException {
        Properties props = new Properties();
        props.setProperty("user",reader);
        props.setProperty("password",password);
        props.setProperty("connectTimeout","5000");
        props.setProperty("socketTimeout","16000");
        props.setProperty("allowMultiQueries","false");
        return DriverManager.getConnection(url,props);
    }
}
