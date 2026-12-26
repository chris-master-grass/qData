package tech.qiantong.qdata.ai.core.service.impl;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.*;
import java.util.*;
import static tech.qiantong.qdata.ai.core.service.impl.AnalysisCatalog.*;
import static tech.qiantong.qdata.ai.core.service.impl.ObservationScope.denied;

/** Manage one project's explicit projections. Connections and SQL are never supplied by the client. */
@Service
public class AnalysisManagement {
    private final JdbcTemplate db;
    private final AnalysisCatalog catalog;

    public AnalysisManagement(JdbcTemplate db,AnalysisCatalog catalog) {
        this.db=db;
        this.catalog=catalog;
    }

    public record Option(String id,String name) {}
    public record Edit(String id,String source,String name,Definition definition,List<String> roles,
                       boolean enabled,String revision) {}
    public record Overview(List<Option> sources,List<Option> roles,List<Edit> datasets) {}

    private List<Option> sources(long actor,long project) {
        if(!catalog.enabled || actor!=1) throw denied();
        List<Option> rows=db.query("""
            SELECT DISTINCT d.id,d.datasource_name FROM da_datasource d
              JOIN da_datasource_project_rel r ON r.datasource_id=d.id AND r.valid_flag=1
              JOIN att_project p ON p.id=r.project_id AND p.code=r.project_code AND p.valid_flag=1 AND p.del_flag=0
              JOIN att_project_user_rel u ON u.project_id=p.id AND u.valid_flag=1 AND u.del_flag=0
              JOIN system_user a ON a.user_id=u.user_id AND a.status='0' AND a.del_flag=0
            WHERE d.valid_flag=1 AND d.del_flag=0 AND u.user_id=? AND p.id=? ORDER BY d.id
            """,(rs,i)->new Option(rs.getString(1),rs.getString(2)),actor,project);
        if(rows.isEmpty()) throw denied();
        return rows.stream().filter(o->{
            try { catalog.target(Long.valueOf(o.id())); return true; }
            catch(RuntimeException unavailable) { return false; }
        }).toList();
    }

    private List<Option> roles(long project) {
        return db.query("""
            SELECT role_id,role_name FROM system_role WHERE status='0' AND del_flag='0'
              AND (project_id IS NULL OR project_id=0 OR project_id=?) ORDER BY role_id
            """,(rs,i)->new Option(rs.getString(1),rs.getString(2)),project);
    }

    private List<Edit> records(long project,Long id) {
        return db.query("""
            SELECT id,datasource_id,name,definition,valid_flag FROM ai_analysis_dataset WHERE project_id=?
            """+(id==null?" ORDER BY id":" AND id=? FOR UPDATE"),(rs,i)->{
                List<String> grants=db.queryForList("SELECT role_id FROM ai_analysis_role WHERE dataset_id=? ORDER BY role_id",
                        String.class,rs.getLong(1));
                try {
                    String revision=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                            .digest(JSON.writeValueAsBytes(List.of(rs.getString(1),rs.getString(2),rs.getString(3),
                                    rs.getString(4),rs.getBoolean(5),grants))));
                    return new Edit(rs.getString(1),rs.getString(2),rs.getString(3),
                            JSON.readValue(rs.getString(4),Definition.class),grants,rs.getBoolean(5),revision);
                } catch(Exception badDefinition) { throw denied(); }
            },id==null?new Object[]{project}:new Object[]{project,id});
    }

    public Overview overview(long actor,long project) {
        var available=sources(actor,project);
        return new Overview(available,roles(project),records(project,null));
    }

    public Map<String,Map<String,String>> columns(long actor,long project,long source) {
        if(sources(actor,project).stream().noneMatch(s->s.id().equals(String.valueOf(source)))) throw denied();
        ReaderTarget target=catalog.target(source);
        Set<String> blocked=new HashSet<>(db.query("""
            SELECT table_name,column_name FROM dg_scoped_field_policy WHERE source_id=? AND policy_category<>0
              AND (resolved=0 OR (database_name=? AND schema_name=?))
            """,(rs,i)->rs.getString(1)+"."+rs.getString(2),String.valueOf(source),target.database(),target.schema()));
        Map<String,Map<String,String>> tables=new TreeMap<>();
        String sql=target.dm() ?
                "SELECT TABLE_NAME,COLUMN_NAME,DATA_TYPE FROM ALL_TAB_COLUMNS WHERE OWNER=? ORDER BY TABLE_NAME,COLUMN_ID" :
                "SELECT TABLE_NAME,COLUMN_NAME,DATA_TYPE FROM information_schema.columns WHERE table_schema=? "+
                "AND FIND_IN_SET('select',PRIVILEGES)>0 ORDER BY TABLE_NAME,ORDINAL_POSITION";
        try(Connection reader=catalog.open(source); PreparedStatement query=reader.prepareStatement(sql)) {
            query.setString(1,target.dm()?reader.getSchema():reader.getCatalog());
            query.setQueryTimeout(12);
            try(ResultSet rs=query.executeQuery()) {
                while(rs.next()) {
                    String table=rs.getString(1), column=rs.getString(2), type=rs.getString(3).toUpperCase(Locale.ROOT);
                    if(!table.matches("[a-zA-Z_][a-zA-Z0-9_]{0,63}") || !column.matches("[a-zA-Z_][a-zA-Z0-9_]{0,63}")
                            || blocked.contains((table+"."+column).toLowerCase(Locale.ROOT))) continue;
                    String kind=switch(type) {
                        case "INT","INTEGER","BIGINT","SMALLINT","TINYINT","MEDIUMINT","NUMBER","NUMERIC",
                                "DECIMAL","FLOAT","DOUBLE","REAL","DOUBLE PRECISION" -> "number";
                        case "DATE","DATETIME","TIMESTAMP" -> "date";
                        case "VARCHAR","VARCHAR2","NVARCHAR","NVARCHAR2","CHAR","NCHAR","TEXT","ENUM" -> "text";
                        default -> null;
                    };
                    if(kind!=null) tables.computeIfAbsent(table,k->new LinkedHashMap<>()).put(column,kind);
                }
            }
        } catch(SQLException ex) { throw denied(); }
        return tables;
    }

    private static Long number(String id) {
        if(id==null || !id.matches("[1-9][0-9]{0,18}")) throw denied();
        try { return Long.valueOf(id); } catch(NumberFormatException ex) { throw denied(); }
    }

    @Transactional(rollbackFor=Exception.class)
    public String save(long actor,long project,Edit edit) {
        long source=number(edit.source());
        var columns=columns(actor,project,source);
        if(edit.name()==null || edit.name().isBlank() || edit.name().length()>100 || edit.roles()==null
                || edit.roles().isEmpty() || edit.roles().size()>128 || edit.definition()==null) throw denied();
        var permitted=roles(project).stream().map(Option::id).toList();
        if(!permitted.containsAll(edit.roles()) || new HashSet<>(edit.roles()).size()!=edit.roles().size()) throw denied();
        try {
            validate(edit.definition());
            for(Table t:edit.definition().tables()) {
                if(t.label().length()>100) throw denied();
                for(Field f:t.fields()) {
                    String kind=columns.getOrDefault(t.name(),Map.of()).get(f.name());
                    if(f.label().length()>100 || !Objects.equals(kind,"region".equals(f.type())?"text":f.type())) throw denied();
                }
            }
        } catch(NullPointerException ex) { throw denied(); }
        Long id;
        if(edit.id()==null) {
            id=db.queryForObject("SELECT UUID_SHORT()",Long.class);
            db.update("INSERT INTO ai_analysis_dataset(id,project_id,datasource_id,name,definition,valid_flag) VALUES(?,?,?,?,?,?)",
                    id,project,source,edit.name().trim(),json(edit.definition()),edit.enabled());
        } else {
            id=number(edit.id());
            var prior=records(project,id);
            if(prior.size()!=1 || !prior.get(0).revision().equals(edit.revision())) throw denied();
            db.update("UPDATE ai_analysis_dataset SET datasource_id=?,name=?,definition=?,valid_flag=? WHERE project_id=? AND id=?",
                    source,edit.name().trim(),json(edit.definition()),edit.enabled(),project,id);
            db.update("DELETE FROM ai_analysis_role WHERE dataset_id=?",id);
        }
        for(String role:edit.roles()) db.update("INSERT INTO ai_analysis_role(dataset_id,role_id) VALUES(?,?)",id,number(role));
        return String.valueOf(id);
    }

    @Transactional(rollbackFor=Exception.class)
    public void disable(long actor,long project,long id) {
        sources(actor,project);
        if(records(project,id).size()!=1) throw denied();
        db.update("UPDATE ai_analysis_dataset SET valid_flag=0 WHERE project_id=? AND id=?",project,id);
    }
}
