package tech.qiantong.qdata.module.ds.service.api.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.*;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import net.sf.jsqlparser.expression.*;
import net.sf.jsqlparser.expression.operators.arithmetic.*;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.select.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.ExecuteConfig;

/** One policy entry can represent exactly one physical field. Reject ambiguous projections. */
public final class SqlOrigins {
    private final String database;
    private SqlOrigins(String database) { this.database=database; }

    public static Map<String,Map<String,String>> inspect(JdbcTemplate db, ExecuteConfig config,
                                                          List<ResParam> fields) {
        if(config==null || config.getSourceId()==null || !config.getSourceId().matches("[1-9][0-9]{0,17}")) throw invalid();
        List<String[]> sources=db.query("SELECT datasource_type,datasource_config->>'$.dbname',datasource_config->>'$.sid' "+
                "FROM da_datasource WHERE id=? AND del_flag=0 AND valid_flag=1",
                (rs,i)->new String[]{rs.getString(1),rs.getString(2),rs.getString(3)},Long.valueOf(config.getSourceId()));
        if(sources.size()!=1) throw invalid();
        String[] source=sources.get(0);
        String database=name(source[1]);
        boolean split=Set.of("postgresql","kingbase8","sqlserver","sql_server").contains(source[0].toLowerCase(Locale.ROOT));
        String schema=split ? name(source[2]) : database;
        Map<String,Map<String,String>> result=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if("2".equals(config.getApiServiceType())) {
            result.putAll(parse(config.getSqlText(),schema));
        } else if("1".equals(config.getApiServiceType())) {
            if(conflicts(config.getDbType(),source[0]) || conflicts(config.getDbName(),database)
                    || split && conflicts(config.getSid(),schema) || fields==null) throw invalid();
            String table=name(config.getTableName());
            for(ResParam param:fields) {
                if(param==null) throw invalid();
                String column=name(param.getFieldName());
                if(result.put(column,Map.of("schema",schema,"table",table,"column",column))!=null) throw invalid();
            }
        } else throw invalid();
        if(split) result.replaceAll((alias,origin)->{
            Map<String,String> qualified=new HashMap<>(origin);
            qualified.put("database",database);
            return qualified;
        });
        return result;
    }

    private static boolean conflicts(String value,String expected) {
        return value!=null && !value.isBlank() && !expected.equals(value);
    }

    public static Map<String,Map<String,String>> parse(String sql,String database) {
        try {
            // The query engine only substitutes optional parameter predicates.
            String query=sql.replaceAll("(?i)\\$\\{\\s*AND\\s+[\\w.]+\\s*(?:=|<>|>=?|<=?|LIKE)\\s*:\\w+\\s*}"," ");
            if(query.contains("${") || query.contains("/*") || query.contains("--") || query.contains("#")) throw invalid();
            Select select=(Select)CCJSqlParserUtil.parse(query);
            if(select.getWithItemsList()!=null && !select.getWithItemsList().isEmpty()) throw invalid();
            return new SqlOrigins(database).project(select.getSelectBody());
        } catch (Exception e) {
            throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("无法唯一识别 SQL 字段来源，请显式列出字段及表别名，复杂表达式请改用已审核视图");
    }

    private static String name(String raw) {
        if(raw==null) throw invalid();
        if(raw.startsWith("`") && raw.endsWith("`") && raw.length()>1) raw=raw.substring(1,raw.length()-1);
        if(!raw.matches("[a-zA-Z_\\p{L}][a-zA-Z0-9_\\p{L}]*"))throw invalid();
        return raw;
    }

    private interface Source { Map<String,String> resolve(String field); }

    private void bind(FromItem item, Map<String,Source> sources) {
        String alias=item.getAlias()==null?null:name(item.getAlias().getName());
        if(item.getAlias()!=null && item.getAlias().getAliasColumns()!=null) throw invalid();
        Source source;
        if(item instanceof Table) {
            Table table=(Table)item;
            if(table.getDatabase()!=null && table.getDatabase().getDatabaseName()!=null)throw invalid();
            String schema=name(table.getSchemaName()==null?database:table.getSchemaName());
            String physical=name(table.getName());
            if(alias==null)alias=physical;
            source=field->Map.of("schema",schema,"table",physical,"column",field);
        } else if(item instanceof SubSelect && alias!=null) {
            SubSelect sub=(SubSelect)item;
            if(sub.getWithItemsList()!=null && !sub.getWithItemsList().isEmpty())throw invalid();
            Map<String,Map<String,String>> outputs=project(sub.getSelectBody());
            source=outputs::get;
        } else throw invalid();
        if(sources.put(alias,source)!=null)throw invalid();
    }

    private Map<String,Map<String,String>> project(SelectBody body) {
        if(!(body instanceof PlainSelect))throw invalid();
        PlainSelect query=(PlainSelect)body;
        Map<String,Source> sources=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        bind(query.getFromItem(),sources);
        if(query.getJoins()!=null)for(Join join:query.getJoins())bind(join.getRightItem(),sources);
        Map<String,Map<String,String>> outputs=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(SelectItem entry:query.getSelectItems()) {
            if(!(entry instanceof SelectExpressionItem))throw invalid();
            SelectExpressionItem item=(SelectExpressionItem)entry;
            Expression expr=item.getExpression();
            String alias=name(item.getAlias()!=null?item.getAlias().getName():
                    expr instanceof Column?((Column)expr).getColumnName():null);
            Set<Map<String,String>> refs=new HashSet<>();
            collect(expr,sources,refs);
            if(refs.size()!=1 || outputs.put(alias,refs.iterator().next())!=null)throw invalid();
        }
        return outputs;
    }

    private void collect(Expression expr,Map<String,Source> sources,Set<Map<String,String>> refs) {
        if(expr instanceof Column) {
            Column column=(Column)expr;
            Table qualifier=column.getTable();
            if(qualifier!=null && qualifier.getSchemaName()!=null)throw invalid();
            Source source=qualifier!=null && qualifier.getName()!=null?sources.get(name(qualifier.getName())):
                    sources.size()==1?sources.values().iterator().next():null;
            Map<String,String> origin=source==null?null:source.resolve(name(column.getColumnName()));
            if(origin==null)throw invalid();
            refs.add(origin);
        } else if(expr instanceof Function) {
            Function fn=(Function)expr;
            if(!Arrays.asList("DATE","AVG","SUM","MIN","MAX","COUNT","ROUND","ABS","UPPER","LOWER","COALESCE","TRIM")
                    .contains(fn.getName().toUpperCase(Locale.ROOT)) || fn.getParameters()==null)throw invalid();
            for(Expression arg:fn.getParameters().getExpressions()) collect(arg,sources,refs);
        } else if(expr instanceof CastExpression)collect(((CastExpression)expr).getLeftExpression(),sources,refs);
        else if(expr instanceof Parenthesis)collect(((Parenthesis)expr).getExpression(),sources,refs);
        else if(expr instanceof SignedExpression)collect(((SignedExpression)expr).getExpression(),sources,refs);
        else if(expr instanceof Addition || expr instanceof Subtraction || expr instanceof Division || expr instanceof Multiplication) {
            BinaryExpression binary=(BinaryExpression)expr;
            collect(binary.getLeftExpression(),sources,refs);
            collect(binary.getRightExpression(),sources,refs);
        } else if(!(expr instanceof LongValue || expr instanceof DoubleValue || expr instanceof StringValue || expr instanceof NullValue))
            throw invalid();
    }

    public static boolean matches(Map<String,Map<String,String>> origins,JSONArray mapping) {
        if(mapping==null || origins.isEmpty() || origins.size()!=mapping.size())return false;
        Set<String> seen=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(int i=0;i<mapping.size();i++) {
            JSONObject row=mapping.getJSONObject(i);
            String alias=row.getString("alias");
            if(alias==null || !seen.add(alias))return false;
            Map<String,String> origin=origins.get(alias);
            if(origin==null)return false;
            if(row.containsKey("database") && !origin.getOrDefault("database",origin.get("schema")).equals(row.getString("database")))return false;
            for(String key:origin.keySet()) if(!origin.get(key).equals(row.getString(key)))return false;
        }
        return true;
    }
}
