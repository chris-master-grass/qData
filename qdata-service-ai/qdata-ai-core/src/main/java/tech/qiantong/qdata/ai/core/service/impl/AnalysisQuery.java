package tech.qiantong.qdata.ai.core.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.sql.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import static tech.qiantong.qdata.ai.core.service.impl.AnalysisCatalog.*;
import static tech.qiantong.qdata.ai.core.service.impl.ObservationScope.denied;

/** Compiles an allowlisted aggregate plan. Model strings never become SQL fragments. */
final class AnalysisQuery {
    private static final Map<String,String> OPS=Map.of("AVG","平均","MAX","最高","MIN","最低",
            "SUM","合计","COUNT","计数","DISTINCT","去重计数");
    private static final Map<String,String> TESTS=Map.of("EQ","=","GT",">","GE",">=","LT","<","LE","<=","NE","<>");
    private final Scope scope;
    private final ObjectNode plan;
    private final List<Object> args=new ArrayList<>();
    private final List<String> groups=new ArrayList<>(), measures=new ArrayList<>(), labels=new ArrayList<>();
    private final List<String> checks=new ArrayList<>();
    private final String sql;
    private final int limit;
    private final boolean time, region, share, comparison;

    static String prompt(Scope scope, String prior, LocalDate today) {
        return """
            你是统计计划生成器。只返回一个严格 JSON 对象，禁止 SQL、解释、附加属性。字段必须使用下列完整表名.列名。
            metrics 必需，1-4 项 [{"field":"表.列","op":"AVG"}]，可选 AVG MAX MIN SUM COUNT DISTINCT(去重计数)。
            groups 为分类字段数组，最多3项。window 可选 {"field":"表.日期","start":"yyyy-MM-dd","end":"yyyy-MM-dd"}
            闭区间，最近N天含今天用 days 正整数替代 start 和 end。grain 为 DAY MONTH YEAR，生成时间序列需有 window。
            filters 为数组，每项 {"field":"表.列","op":"EQ","value":"值"}，支持 EQ NE GT GE LT LE，数值用数字，
            IN NOT_IN 的 value 用数组，GT_FIELD 与另一数值字段比较，ABOVE_AVG 高于所选字段全表历史均值时不传 value。
            排名 order 为 ASC 或 DESC，by 为指标下标从0开始，limit 为1至500。占比 share 为 true。
            compare 为 YEAR 同比或 PREVIOUS 上一周期，需 window。无关问题返回 {}。
            若是追问只返回需要替换的属性，null 表示去除该条件，新问题加 reset:true。不要传入历史结果。
            """+"今天="+today+"。可用字段="+json(scope.fields())+"。已选关联表="
                +json(scope.joins().stream().map(Edge::to).toList())+"。上次计划="+prior;
    }

    private static void keys(JsonNode n,String... options) {
        if (!n.isObject()) throw denied();
        Set<String> allowed=Set.of(options);
        n.fieldNames().forEachRemaining(k->{ if (!allowed.contains(k)) throw denied(); });
    }

    private static int integer(JsonNode n,String key,int fallback,int max) {
        if (!n.has(key)) return fallback;
        if (!n.get(key).isInt() || n.get(key).intValue()<0 || n.get(key).intValue()>max) throw denied();
        return n.get(key).intValue();
    }

    private static String id(String name) { return "`"+name+"`"; }
    private static String col(String table, String field) { return id(table)+"."+id(field); }
    private String field(String full) {
        Field f=scope.fields().get(full);
        if (f==null) throw denied();
        return col(full.split("[.]")[0],f.name());
    }

    private static String text(JsonNode node) {
        if (!node.isTextual() || node.textValue().isBlank() || node.textValue().length()>128) throw denied();
        return node.textValue();
    }

    private String bind(Field field,JsonNode value) {
        switch (field.type()) {
            case "number" -> {
                if (!value.isNumber() || !Double.isFinite(value.asDouble())) throw denied();
                args.add(value.decimalValue());
            }
            case "date" -> args.add(java.sql.Date.valueOf(LocalDate.parse(text(value))));
            default -> args.add(text(value));
        }
        return "?";
    }

    private String filter(JsonNode n) {
        keys(n,"field","op","value");
        String full=text(n.path("field")), column=field(full), op=text(n.path("op"));
        Field f=scope.fields().get(full);
        JsonNode v=n.path("value");
        if (TESTS.containsKey(op)) return column+" "+TESTS.get(op)+" "+bind(f,v);
        if (op.equals("IN") || op.equals("NOT_IN")) {
            if (!v.isArray() || v.isEmpty() || v.size()>50) throw denied();
            StringJoiner list=new StringJoiner(",");
            for (JsonNode item:v) list.add(bind(f,item));
            return column+(op.equals("IN") ? " IN (" : " NOT IN (")+list+")";
        }
        if (!f.type().equals("number")) throw denied();
        if (op.equals("GT_FIELD")) {
            String right=field(text(v));
            if (!scope.fields().get(text(v)).type().equals("number")) throw denied();
            return column+" > "+right;
        }
        if (op.equals("ABOVE_AVG") && v.isMissingNode())
            return column+" > (SELECT AVG("+id(f.name())+") FROM "+id(full.split("[.]")[0])+")";
        throw denied();
    }

    private String from() {
        StringBuilder from=new StringBuilder(" FROM "+id(scope.root().name()));
        for (Edge e:scope.joins()) {
            String on=e.keys().stream().map(k->col(e.from(),k.left())+" = "+col(e.to(),k.right()))
                    .collect(Collectors.joining(" AND "));
            String group=e.keys().stream().map(k->id(k.right())).collect(Collectors.joining(","));
            checks.add("SELECT 1 FROM "+id(e.to())+" GROUP BY "+group+" HAVING COUNT(*)>1 LIMIT 1");
            from.append(" LEFT JOIN ").append(id(e.to())).append(" ON ").append(on);
        }
        return from.toString();
    }

    static AnalysisQuery compile(Scope scope,String raw,String prior,LocalDate today) {
        try {
            JsonNode next=JSON.readTree(raw);
            keys(next,"metrics","groups","window","grain","filters","limit","order","by","share","compare","reset");
            if (next.isEmpty() || next.has("reset") && !next.get("reset").isBoolean()) throw denied();
            ObjectNode merged=prior==null || next.path("reset").asBoolean() ? JSON.createObjectNode() : (ObjectNode)JSON.readTree(prior);
            next.fields().forEachRemaining(e->{
                if (e.getValue().isNull()) merged.remove(e.getKey());
                else if (!e.getKey().equals("reset")) merged.set(e.getKey(),e.getValue());
            });
            return new AnalysisQuery(scope,merged,today);
        } catch (Exception ex) { throw denied(); }
    }

    private AnalysisQuery(Scope scope,ObjectNode plan,LocalDate today) {
        this.scope=scope;
        this.plan=plan;
        limit=integer(plan,"limit",500,500);
        if (limit==0 || plan.has("share") && !plan.get("share").isBoolean()) throw denied();
        share=plan.path("share").asBoolean();
        time=plan.has("grain");
        comparison=plan.has("compare");
        List<String> dimensions=new ArrayList<>(), metrics=new ArrayList<>();
        String date=null, shift=null;
        LocalDate start=null,end=null,prevStart=null,prevEnd=null;
        if (plan.has("window")) {
            JsonNode w=plan.get("window");
            keys(w,"field","start","end","days");
            String name=text(w.path("field"));
            date=field(name);
            if (!scope.fields().get(name).type().equals("date")) throw denied();
            if (w.has("days")) {
                int days=integer(w,"days",0,366);
                if (w.size()!=2 || days==0) throw denied();
                start=today.minusDays(days-1);
                end=today;
                plan.set("window",JSON.createObjectNode().put("field",name).put("start",start.toString()).put("end",end.toString()));
            } else {
                start=LocalDate.parse(text(w.path("start")));
                end=LocalDate.parse(text(w.path("end")));
            }
            long days=ChronoUnit.DAYS.between(start,end)+1;
            if (days<1 || days>3660 || start.getYear()<1900 || end.isAfter(today)) throw denied();
            if (comparison) {
                switch (text(plan.get("compare"))) {
                    case "YEAR" -> {
                        prevStart=start.minusYears(1); prevEnd=end.minusYears(1); shift="1 YEAR";
                    }
                    case "PREVIOUS" -> {
                        prevEnd=start.minusDays(1);
                        if (start.getDayOfMonth()==1 && end.plusDays(1).getDayOfMonth()==1) {
                            long months=ChronoUnit.MONTHS.between(start,end.plusDays(1));
                            prevStart=start.minusMonths(months); shift=months+" MONTH";
                        } else { prevStart=start.minusDays(days); shift=days+" DAY"; }
                    }
                    default -> throw denied();
                }
            }
        } else if (time || comparison) throw denied();
        if (time) {
            String format=switch(text(plan.path("grain"))) {
                case "DAY" -> "%Y-%m-%d";
                case "MONTH" -> "%Y-%m";
                case "YEAR" -> "%Y";
                default -> throw denied();
            };
            dimensions.add("DATE_FORMAT("+date+",'"+format+"')");
            labels.add("日期");
        }
        boolean regional=false;
        for (JsonNode item:array("groups",3)) {
            String name=text(item),column=field(name);
            if (dimensions.contains(column)) throw denied();
            dimensions.add(column);
            labels.add(scope.fields().get(name).label());
            regional|=scope.fields().get(name).type().equals("region");
        }
        region=regional;
        for (int i=0;i<dimensions.size();i++) groups.add("g"+i);
        for (JsonNode m:array("metrics",4)) {
            keys(m,"field","op");
            String name=text(m.path("field")), column=field(name), op=text(m.path("op"));
            Field f=scope.fields().get(name);
            if (!OPS.containsKey(op) || !f.type().equals("number") && !Set.of("COUNT","DISTINCT").contains(op)) throw denied();
            String expr=op.equals("DISTINCT") ? "COUNT(DISTINCT "+column+")" : op+"("+column+")";
            if (metrics.contains(expr)) throw denied();
            measures.add("m"+metrics.size());
            metrics.add(expr);
            labels.add(OPS.get(op)+f.label());
        }
        if (metrics.isEmpty()) throw denied();
        String from=from();
        String current=aggregate(dimensions,metrics,from,date,start,end);
        String query="SELECT c.*";
        String join="";
        if (comparison) {
            // Keep daily buckets distinct. MySQL clamps month-end and leap-day arithmetic.
            boolean daily=time && "DAY".equals(plan.path("grain").asText());
            if (time && !daily) dimensions.set(0,dimensions.get(0).replace(date,"DATE_ADD("+date+", INTERVAL "+shift+")"));
            String previous=aggregate(dimensions,metrics,from,date,prevStart,prevEnd);
            List<String> conditions=new ArrayList<>();
            for (String g:groups) {
                if (daily && g.equals("g0")) {
                    String prior="DATE_SUB(c.g0, INTERVAL "+shift+")";
                    conditions.add("p.g0 = "+prior);
                    conditions.add("DATE_ADD("+prior+", INTERVAL "+shift+") = c.g0");
                } else conditions.add("c."+g+" <=> p."+g);
            }
            join=" LEFT JOIN ("+previous+") p ON "+(conditions.isEmpty()?"1=1":String.join(" AND ",conditions));
            for (int i=0;i<metrics.size();i++) {
                query+=", p.m"+i+" AS p"+i;
                measures.add("p"+i);
                labels.add((plan.get("compare").asText().equals("YEAR")?"去年同期":"上期")+labels.get(groups.size()+i));
            }
        }
        List<String> order=new ArrayList<>();
        if (plan.has("order")) {
            String direction=text(plan.get("order"));
            if (!Set.of("ASC","DESC").contains(direction)) throw denied();
            order.add("c.m"+integer(plan,"by",0,metrics.size()-1)+" "+direction);
        } else if (plan.has("by")) throw denied();
        groups.forEach(g->order.add("c."+g));
        sql=query+" FROM ("+current+") c"+join+(order.isEmpty()?"":" ORDER BY "+String.join(",",order))+" LIMIT "+(limit+1);
    }

    private JsonNode array(String name,int max) {
        JsonNode array=plan.has(name)?plan.get(name):JSON.createArrayNode();
        if (!array.isArray() || array.size()>max) throw denied();
        return array;
    }

    private String aggregate(List<String> dims,List<String> metrics,String from,String date,LocalDate start,LocalDate end) {
        List<String> select=new ArrayList<>(), where=new ArrayList<>();
        for (int i=0;i<dims.size();i++) select.add(dims.get(i)+" AS g"+i);
        for (int i=0;i<metrics.size();i++) select.add(metrics.get(i)+" AS m"+i);
        if (date!=null) {
            where.add(date+" >= ? AND "+date+" < ?");
            args.add(java.sql.Date.valueOf(start));
            args.add(java.sql.Date.valueOf(end.plusDays(1)));
        }
        for (JsonNode n:array("filters",10)) where.add(filter(n));
        return "SELECT "+String.join(", ",select)+from+(where.isEmpty()?"":" WHERE "+String.join(" AND ",where))
                +(groups.isEmpty()?"":" GROUP BY "+String.join(",",groups));
    }

    JSONObject execute(Connection db) throws SQLException {
        db.setReadOnly(true);
        db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        db.setAutoCommit(false);
        if (!db.isReadOnly()) throw denied();
        List<Map<String,Object>> rows=new ArrayList<>();
        boolean truncated=false;
        try {
            // Check dimension cardinality and aggregate against the same snapshot.
            for (String check:checks) try (PreparedStatement s=db.prepareStatement(check)) {
                s.setQueryTimeout(3);
                try (ResultSet rs=s.executeQuery()) { if (rs.next()) throw denied(); }
            }
            try (PreparedStatement s=db.prepareStatement(sql)) {
                s.setQueryTimeout(15);
                s.setMaxRows(limit+1);
                for (int i=0;i<args.size();i++) s.setObject(i+1,args.get(i));
                try (ResultSet rs=s.executeQuery()) {
                    while (rs.next()) {
                        if (rows.size()==limit) { truncated=true; break; }
                        Map<String,Object> row=new LinkedHashMap<>();
                        for (String g:groups) row.put(g,Objects.toString(rs.getString(g),"未登记"));
                        for (String m:measures) row.put(m,rs.getBigDecimal(m));
                        rows.add(row);
                    }
                }
            }
        } finally { db.rollback(); }
        List<String> columns=new ArrayList<>(groups);
        columns.addAll(measures);
        JSONObject result=JSONObject.of("success",true,"type","1","selectColumn",columns,
                "selectColumnDescription",labels,"measure",measures);
        result.put("truncated",truncated);
        result.put("plan",json(plan));
        result.put("sql",sql+(args.isEmpty()?"":"\n-- 绑定参数 "+json(args.stream().map(Object::toString).toList())));
        result.put("detailData",Map.of("label",labels,"list",rows));
        AnalysisReport.describe(result,rows,groups,measures,labels,time && groups.size()==1 && !plan.has("order"),
                region,share,comparison);
        return result;
    }
}
