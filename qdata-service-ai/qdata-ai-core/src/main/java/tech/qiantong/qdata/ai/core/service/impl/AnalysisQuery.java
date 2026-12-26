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

/** Compiles an validated detail or aggregate plan. Model strings never become SQL fragments. */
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
    private final boolean dm, detail;
    private LocalDate firstDay,lastDay;
    private final boolean time, region, share, comparison;

    static String prompt(Scope scope, String prior, LocalDate today) {
        return """
            你是统计计划生成器。只返回一个严格 JSON 对象，禁止 SQL、解释、附加属性。字段必须使用下列完整表名.列名。
            明细与聚合二选一。原始明细用 detail 字段数组，最多32项，order 按 by 列下标排序；明细可用 window 和 filters。
            聚合 metrics 1-4 项 [{"field":"表.列","op":"AVG"}]，可选 AVG MAX MIN SUM COUNT DISTINCT(去重计数)。
            指标可有 when 条件（格式同 filters 一项），例如 COUNT 加 when 计算条件计数。
            计算指标 {"op":"RATIO","left":{"field":"表.列","op":"SUM"},"right":{"field":"表.列","op":"SUM"},"percent":true}。
            差值用 DIFF，不带 percent。compare 时可加 growth:true 计算增长率。metric 专作指标，dimension 为维度（可计数）。
            各分类随时间变化使用 grain 和 groups 同时指定，不按指标排名。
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

    private String id(String name) {
        String quote=dm ? "\"" : "`";
        return quote+name+quote;
    }
    private String col(String table, String field) { return id(table)+"."+id(field); }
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
        return compile(scope,raw,prior,today,false);
    }

    static AnalysisQuery compile(Scope scope,String raw,String prior,LocalDate today,boolean dm) {
        try {
            JsonNode next=JSON.readTree(raw);
            keys(next,"detail","growth","metrics","groups","window","grain","filters","limit","order","by","share","compare","reset");
            if (next.isEmpty() || next.has("reset") && !next.get("reset").isBoolean()) throw denied();
            ObjectNode merged=prior==null || next.path("reset").asBoolean() ? JSON.createObjectNode() : (ObjectNode)JSON.readTree(prior);
            if(next.hasNonNull("detail") && !merged.has("detail"))
                merged.remove(List.of("metrics","groups","grain","share","compare","growth","order","by","limit"));
            if(next.hasNonNull("metrics") && merged.has("detail"))
                merged.remove(List.of("detail","order","by","limit"));
            next.fields().forEachRemaining(e->{
                if (e.getValue().isNull()) merged.remove(e.getKey());
                else if (!e.getKey().equals("reset")) merged.set(e.getKey(),e.getValue());
            });
            return new AnalysisQuery(scope,merged,today,dm);
        } catch (Exception ex) { throw denied(); }
    }

    private record Metric(String expression,String label) {}

    private Metric aggregateMetric(JsonNode m) {
        keys(m,"field","op","when");
        String name=text(m.path("field")), column=field(name), op=text(m.path("op"));
        Field f=scope.fields().get(name);
        if(!OPS.containsKey(op) || (!f.type().equals("number") || "dimension".equals(f.usage()))
                && !Set.of("COUNT","DISTINCT").contains(op)) throw denied();
        if(m.has("when")) column="CASE WHEN "+filter(m.get("when"))+" THEN "+column+" END";
        String expression=op.equals("DISTINCT")?"COUNT(DISTINCT "+column+")":op+"("+column+")";
        return new Metric(expression,(m.has("when")?"符合条件的":"")+OPS.get(op)+f.label());
    }

    private Metric metric(JsonNode m) {
        String op=text(m.path("op"));
        if(!op.equals("RATIO") && !op.equals("DIFF")) return aggregateMetric(m);
        keys(m,"op","left","right","percent");
        Metric a=aggregateMetric(m.path("left")), b=aggregateMetric(m.path("right"));
        if(m.has("percent") && (!op.equals("RATIO") || !m.get("percent").isBoolean())) throw denied();
        if(op.equals("DIFF")) return new Metric("("+a.expression()+" - "+b.expression()+")",a.label()+" − "+b.label());
        boolean pct=m.path("percent").asBoolean();
        return new Metric("("+a.expression()+(pct?" * 100.0":" * 1.0")+" / NULLIF("+b.expression()+",0))",
                a.label()+" / "+b.label()+(pct?"（%）":""));
    }

    private String shifted(String date,String shift,boolean back) {
        if(!dm) return (back?"DATE_SUB(":"DATE_ADD(")+date+", INTERVAL "+shift+")";
        String[] parts=shift.split(" ");
        return "DATEADD("+parts[1]+","+(back?"-":"")+parts[0]+","+date+")";
    }

    private AnalysisQuery(Scope scope,ObjectNode plan,LocalDate today,boolean dm) {
        this.dm=dm;
        detail=plan.has("detail");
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
        firstDay=start;
        lastDay=end;
        if(plan.has("growth") && (!comparison || !plan.get("growth").isBoolean())) throw denied();
        if(detail) {
            if(comparison || time || plan.has("groups") || plan.has("metrics") || plan.has("share")) throw denied();
            region=false;
            for(JsonNode projection:array("detail",32)) {
                String name=text(projection), column=field(name);
                if(dimensions.contains(column)) throw denied();
                dimensions.add(column);
                labels.add(scope.fields().get(name).label());
            }
            if(dimensions.isEmpty()) throw denied();
            String query=aggregate(dimensions,List.of(),from(),date,start,end);
            if(plan.has("order")) {
                String direction=text(plan.path("order"));
                if(!Set.of("ASC","DESC").contains(direction)) throw denied();
                query+=" ORDER BY g"+integer(plan,"by",0,dimensions.size()-1)+" "+direction;
            } else if(plan.has("by")) throw denied();
            for(int i=0;i<dimensions.size();i++) groups.add("g"+i);
            sql=query+" LIMIT "+(limit+1);
            return;
        }
        if (time) {
            String format=switch(text(plan.path("grain"))) {
                case "DAY" -> "%Y-%m-%d";
                case "MONTH" -> "%Y-%m";
                case "YEAR" -> "%Y";
                default -> throw denied();
            };
            if(dm) format=format.replace("%Y","YYYY").replace("%m","MM").replace("%d","DD");
            dimensions.add((dm?"TO_CHAR(":"DATE_FORMAT(")+date+",'"+format+"')");
            labels.add("日期");
        }
        boolean regional=false;
        for (JsonNode item:array("groups",3)) {
            String name=text(item),column=field(name);
            if (dimensions.contains(column) || "metric".equals(scope.fields().get(name).usage())) throw denied();
            dimensions.add(column);
            labels.add(scope.fields().get(name).label());
            regional|=scope.fields().get(name).type().equals("region");
        }
        region=regional;
        for (int i=0;i<dimensions.size();i++) groups.add("g"+i);
        Set<JsonNode> definitions=new HashSet<>();
        for (JsonNode m:array("metrics",4)) {
            if(!definitions.add(m)) throw denied();
            Metric metric=metric(m);
            measures.add("m"+metrics.size());
            metrics.add(metric.expression());
            labels.add(metric.label());
        }
        // Placeholders in SELECT (conditional metrics) precede the date and WHERE parameters.
        List<Object> metricArgs=List.copyOf(args);
        if (metrics.isEmpty()) throw denied();
        String from=from();
        String current=aggregate(dimensions,metrics,from,date,start,end);
        String query="SELECT c.*";
        String join="";
        if (comparison) {
            // Keep daily buckets distinct. MySQL clamps month-end and leap-day arithmetic.
            boolean daily=time && "DAY".equals(plan.path("grain").asText());
            if (time && !daily) dimensions.set(0,dimensions.get(0).replace(date,shifted(date,shift,false)));
            args.addAll(metricArgs);
            String previous=aggregate(dimensions,metrics,from,date,prevStart,prevEnd);
            List<String> conditions=new ArrayList<>();
            for (String g:groups) {
                if (daily && g.equals("g0")) {
                    String present=dm?"TO_DATE(c.g0,'YYYY-MM-DD')":"c.g0";
                    String prior=shifted(present,shift,true);
                    conditions.add((dm?"TO_DATE(p.g0,'YYYY-MM-DD')":"p.g0")+" = "+prior);
                    conditions.add(shifted(prior,shift,false)+" = "+present);
                } else conditions.add("(c."+g+" = p."+g+" OR (c."+g+" IS NULL AND p."+g+" IS NULL))");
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
                +(groups.isEmpty()?"":" GROUP BY "+String.join(",",dm?dims:groups));
    }

    JSONObject execute(Connection db) throws SQLException {
        db.setReadOnly(true);
        if(!dm) db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        db.setAutoCommit(false);
        if (!db.isReadOnly()) throw denied();
        List<Map<String,Object>> rows=new ArrayList<>();
        boolean truncated=false;
        try {
            if(dm) try(Statement tx=db.createStatement()) { tx.execute("SET TRANSACTION READ ONLY"); }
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
                        int pos=0;
                        for (String g:groups) {
                            int index=++pos;
                            if(detail) {
                                String key=plan.get("detail").get(index-1).asText();
                                row.put(g,"number".equals(scope.fields().get(key).type())?rs.getBigDecimal(index):rs.getString(index));
                            } else row.put(g,Objects.toString(rs.getString(index),"未登记"));
                        }
                        for (String m:measures) row.put(m,rs.getBigDecimal(++pos));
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
        if(detail) {
            result.put("rawDetail",true);
            result.put("msg","返回 "+rows.size()+" 条明细"+(truncated?"，已达到本次查询上限":""));
            return result;
        }
        boolean trend=time && !plan.has("order");
        AnalysisReport.describe(result,rows,groups,measures,labels,trend && groups.size()==1,region,share,comparison);
        if(trend && groups.size()>1)
            AnalysisReport.timeline(result,rows,groups,measures,labels,firstDay,lastDay,plan.get("grain").asText());
        if(plan.path("growth").asBoolean()) {
            for(int i=0;i<measures.size()/2;i++) {
                String key="rate"+i;
                columns.add(key);
                labels.add(labels.get(groups.size()+i)+"增长率（%）");
                for(var row:rows) {
                    var a=(java.math.BigDecimal)row.get("m"+i);
                    var b=(java.math.BigDecimal)row.get("p"+i);
                    row.put(key,a==null || b==null || b.signum()==0?null:a.subtract(b).movePointRight(2)
                            .divide(b.abs(),4,java.math.RoundingMode.HALF_UP));
                }
            }
        }
        return result;
    }
}
