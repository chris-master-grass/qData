package tech.qiantong.qdata.ai.core.service.impl;

import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.*;

import static tech.qiantong.qdata.ai.core.service.impl.ObservationScope.denied;

/** Role-specific projections. Never union fields from two grants or accept SQL from a dataset. */
@Service
public class AnalysisCatalog {
    static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private final JdbcTemplate metadata;
    private final Environment env;
    @Value("${QDATA_AI_CATALOG_ENABLED:false}") boolean enabled;

    public AnalysisCatalog(JdbcTemplate metadata, Environment env) {
        this.metadata = metadata;
        this.env = env;
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Field(String name, String label, String type, String usage) {
        public Field(String name,String label,String type) { this(name,label,type,null); }
    }
    public record Table(String name, String label, List<Field> fields) {}
    public record Key(String left, String right) {}
    public record Edge(String id, String from, String to, List<Key> keys) {}
    public record Definition(List<Table> tables, List<Edge> edges) {}
    public record Dataset(String id, String name, String source, String sourceName, Definition definition) {}
    record Selection(String datasetId, List<String> fields, List<String> joins, String revision) {}
    record Scope(Table root, Map<String,Field> fields, List<Edge> joins, String binding, String dimensions) {}

    static String json(Object object) {
        try { return JSON.writeValueAsString(object); }
        catch (java.io.IOException e) { throw denied(); }
    }

    private static <T> T parse(String input, Class<T> type) {
        try { return JSON.readValue(input,type); }
        catch (java.io.IOException | IllegalArgumentException e) { throw denied(); }
    }

    private static void identifier(String name) {
        if (name == null || !name.matches("[a-zA-Z_][a-zA-Z0-9_]{0,63}")) throw denied();
    }

    static Map<String,Field> validate(Definition def) {
        Map<String,Field> fields = new LinkedHashMap<>();
        Set<String> tables = new HashSet<>(), edges = new HashSet<>();
        if (def.tables().isEmpty() || def.tables().size()>32 || def.edges().size()>64) throw denied();
        for (Table table : def.tables()) {
            identifier(table.name());
            if (!tables.add(table.name()) || table.fields().isEmpty() || table.label().isBlank()) throw denied();
            for (Field f : table.fields()) {
                identifier(f.name());
                if (f.usage()!=null && !Set.of("metric","dimension","both").contains(f.usage())) throw denied();
                if (f.label().isBlank() || !Set.of("date","text","number","region").contains(f.type())
                        || fields.put(table.name()+"."+f.name(),f)!=null || fields.size()>256) throw denied();
            }
        }
        for (Edge edge : def.edges()) {
            identifier(edge.id());
            if (!edges.add(edge.id()) || edge.from().equals(edge.to()) || edge.keys().isEmpty() || edge.keys().size()>4)
                throw denied();
            for (Key key : edge.keys()) {
                Field a=fields.get(edge.from()+"."+key.left()), b=fields.get(edge.to()+"."+key.right());
                if (a==null || b==null || !a.type().equals(b.type())) throw denied();
            }
        }
        return fields;
    }

    public List<Dataset> list(Long actor, Long project) {
        if (!enabled || actor==null || project==null) throw denied();
        List<Dataset> candidates=metadata.query("""
            SELECT a.id,a.name,a.datasource_id,d.datasource_name,a.definition
            FROM ai_analysis_dataset a
            JOIN att_project p ON p.id=a.project_id AND p.valid_flag='1' AND p.del_flag='0'
            JOIN da_datasource d ON d.id=a.datasource_id AND d.valid_flag='1' AND d.del_flag='0'
            WHERE a.valid_flag=1 AND a.project_id=?
              AND EXISTS (SELECT 1 FROM da_datasource_project_rel r WHERE r.project_id=p.id
                    AND r.project_code=p.code AND r.datasource_id=d.id AND r.valid_flag='1')
              AND EXISTS (SELECT 1 FROM att_project_user_rel m WHERE m.project_id=p.id AND m.user_id=?
                    AND m.valid_flag='1' AND m.del_flag='0')
              AND EXISTS (SELECT 1 FROM ai_analysis_role g JOIN system_user_role ur ON ur.role_id=g.role_id
                    JOIN system_role r ON r.role_id=ur.role_id AND r.status='0' AND r.del_flag='0'
                         AND (r.project_id IS NULL OR r.project_id=0 OR r.project_id=a.project_id)
                    JOIN system_user u ON u.user_id=ur.user_id AND u.status='0' AND u.del_flag='0'
                    WHERE g.dataset_id=a.id AND ur.user_id=?)
            ORDER BY a.id
            """, (rs,i)->{
                Definition def=parse(rs.getString(5),Definition.class);
                validate(def);
                return new Dataset(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),def);
            },project,actor,actor);
        if (candidates.isEmpty()) return candidates;
        // A later classification also invalidates cached answers and joins using the field.
        Set<String> restricted=new HashSet<>(metadata.query("""
            SELECT f.source_id,f.table_name,f.column_name,f.database_name,f.schema_name,f.resolved
            FROM dg_scoped_field_policy f WHERE f.policy_category<>0 AND EXISTS (SELECT 1 FROM ai_analysis_dataset d
                WHERE d.project_id=? AND d.datasource_id=f.source_id AND d.valid_flag=1)
            """,(rs,i)->rs.getString(1)+"."+(rs.getBoolean(6)?rs.getString(4)+"."+rs.getString(5):"*")
                +"."+rs.getString(2)+"."+rs.getString(3),project));
        return candidates.stream().filter(d->{
            ReaderTarget target;
            try {
                target=target(Long.valueOf(d.source()));
            } catch (RuntimeException unavailable) {
                return false;
            }
            String scope=d.source()+"."+target.database()+"."+target.schema();
            return d.definition().tables().stream().noneMatch(t->t.fields().stream().anyMatch(f->{
                String field=("."+t.name()+"."+f.name()).toLowerCase(Locale.ROOT);
                return restricted.contains(scope+field) || restricted.contains(d.source()+".*"+field);
            }));
        }).toList();
    }

    Scope resolve(Long actor, Long project, Long source, String root, String selection, boolean saved) {
        if (selection==null || selection.length()>16000) throw denied();
        Selection selected=parse(selection,Selection.class);
        Dataset dataset=list(actor,project).stream().filter(d->d.id().equals(selected.datasetId())
                && d.source().equals(String.valueOf(source))).findFirst().orElseThrow(ObservationScope::denied);
        return bind(project,dataset,root,selected,saved);
    }

    static Scope bind(Long project, Dataset dataset, String root, Selection selected, boolean saved) {
        Definition def=dataset.definition();
        Map<String,Field> allowed=validate(def);
        Table fact=def.tables().stream().filter(t->t.name().equals(root)).findFirst().orElseThrow(ObservationScope::denied);
        Set<String> used=new LinkedHashSet<>(List.of(root));
        List<Edge> joins=new ArrayList<>();
        List<Map<String,String>> dims=new ArrayList<>();
        if (selected.joins()==null || selected.joins().size()>5 || selected.fields()==null
                || selected.fields().isEmpty() || selected.fields().size()>64) throw denied();
        for (String id : selected.joins()) {
            Edge edge=def.edges().stream().filter(e->e.id().equals(id)).findFirst().orElseThrow(ObservationScope::denied);
            if (!used.contains(edge.from()) || !used.add(edge.to())) throw denied();
            joins.add(edge);
            Table table=def.tables().stream().filter(t->t.name().equals(edge.to())).findFirst().orElseThrow();
            dims.add(Map.of("tableName",table.name(),"tableComment",table.label()));
        }
        Map<String,Field> fields=new LinkedHashMap<>();
        for (String name : selected.fields()) {
            Field field=allowed.get(name);
            if (field==null || !used.contains(name.split("[.]")[0]) || fields.put(name,field)!=null) throw denied();
        }
        String revision;
        try {
            byte[] bytes=JSON.writeValueAsBytes(List.of(project,dataset,root,selected.fields(),selected.joins()));
            revision=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) { throw denied(); }
        if (saved && !revision.equals(selected.revision())) throw denied();
        String binding=json(new Selection(dataset.id(),selected.fields(),selected.joins(),revision));
        return new Scope(fact,fields,joins,binding,json(dims));
    }

    record ReaderTarget(String database,String schema,boolean dm) {}

    ReaderTarget target(Long source) {
        String prefix="QDATA_AI_SOURCE_"+source+"_";
        String url=env.getProperty(prefix+"URL","");
        if (url.startsWith("jdbc:dm://")) {
            String schema=env.getProperty(prefix+"SCHEMA","");
            String database=env.getProperty(prefix+"DATABASE",schema);
            identifier(schema);
            identifier(database);
            return new ReaderTarget(database.toLowerCase(Locale.ROOT),schema.toLowerCase(Locale.ROOT),true);
        }
        String database=ObservationScope.database(url);
        return new ReaderTarget(database,database,false);
    }

    Connection open(Long source) throws SQLException {
        ReaderTarget target=target(source);
        String prefix="QDATA_AI_SOURCE_"+source+"_";
        String url=env.getProperty(prefix+"URL",""), reader=env.getProperty(prefix+"USER","");
        String password=env.getProperty(prefix+"PASSWORD","");
        if (url.toLowerCase(Locale.ROOT).contains("allowmultiqueries") || reader.isBlank()
                || Set.of("ROOT","SYSDBA","SYS","SYSAUDITOR","SYSSSO").contains(reader.toUpperCase(Locale.ROOT))
                || password.isBlank()) throw denied();
        Connection db=ObservationScope.connect(url,reader,password);
        try {
            String actual=target.dm()?db.getSchema():db.getCatalog();
            if(!target.schema().equalsIgnoreCase(actual)) throw denied();
            return db;
        } catch (SQLException | RuntimeException ex) {
            db.close();
            throw ex;
        }
    }
}
