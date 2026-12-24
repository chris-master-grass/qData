package tech.qiantong.qdata.ai.core.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/** Compile a small, closed query language. Model text is never used as SQL or as an identifier. */
public final class ObservationQuery {
    public static final String TABLE = "water_observation";
    static final String INSTRUCTION = """
        仅处理按站点统计指定日期水位的问题。只返回一个 JSON 对象，禁止输出 SQL 或 Markdown。
        例子 {"table":"water_observation","field":"water_level_m","group":"station_code","date":"2026-12-01","operation":"AVG"}
        仅允许 AVG、MIN、MAX。日期为 obs_date，今天用 TODAY。缺少日期、关联其他表、修改数据、
        查询其他字段、要求多条语句或不能确定含义时返回 {}。
        """;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final String op;
    private final LocalDate day;
    private final boolean district;
    private final boolean highest;
    private ObservationQuery(String op, LocalDate day, boolean district, boolean highest) {
        this.op = op; this.day = day; this.district = district; this.highest = highest;
    }

    public static ObservationQuery parse(String text, LocalDate today) {
        return parse(text, today, false);
    }

    static ObservationQuery parse(String text, LocalDate today, boolean allowDistrict) {
        try {
            JsonNode plan = JSON.readTree(text);
            String op = plan.path("operation").asText();
            boolean district = plan.has("dimension");
            boolean highest = plan.has("top");
            if (district && (!allowDistrict || !"district".equals(plan.path("dimension").asText()))
                    || highest && (!plan.path("top").isInt() || plan.path("top").intValue()!=1))
                throw new IllegalArgumentException();
            if (!plan.isObject() || plan.size()!=5+(district?1:0)+(highest?1:0) || !TABLE.equals(plan.path("table").asText())
                    || !"water_level_m".equals(plan.path("field").asText())
                    || !"station_code".equals(plan.path("group").asText())
                    || !Set.of("AVG","MIN","MAX").contains(op)) throw new IllegalArgumentException();
            String date = plan.path("date").asText();
            LocalDate day = "TODAY".equals(date) ? today : LocalDate.parse(date);
            if (day.getYear()<1000 || day.getYear()>9999) throw new IllegalArgumentException();
            return new ObservationQuery(op, day, district, highest);
        } catch (Exception invalid) {
            throw new IllegalArgumentException("无法确认查询范围或日期");
        }
    }

    public JSONObject execute(Connection connection) throws SQLException {
        connection.setReadOnly(true);
        if (!connection.isReadOnly()) throw new SQLException("Read-only connection required");
        String sql = "SELECT station_code, "+op+"(water_level_m) AS level_m FROM water_observation "
                +"WHERE obs_date = ? AND water_level_m IS NOT NULL GROUP BY station_code";
        if (district) {
            sql = "SELECT w.station_code,w.level_m,r.district FROM ("+sql+") w "
                    +"LEFT JOIN station_registry r ON w.station_code=r.station_code AND r.active_flag='1'";
        }
        sql += highest ? " ORDER BY level_m DESC, station_code LIMIT 1" : " ORDER BY station_code LIMIT 501";
        List<Map<String,Object>> rows = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<java.math.BigDecimal> levels = new ArrayList<>();
        boolean truncated = false;
        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setDate(1, java.sql.Date.valueOf(day));
            stmt.setQueryTimeout(15);
            stmt.setMaxRows(501);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    if (rows.size()==500) { truncated = true; break; }
                    Map<String,Object> row = new LinkedHashMap<>();
                    String code = rs.getString(1);
                    java.math.BigDecimal level = rs.getBigDecimal(2);
                    names.add(code);
                    levels.add(level);
                    row.put("station_code",code);
                    row.put("level_m",level);
                    if (district) row.put("district",Objects.toString(rs.getString(3),"未登记"));
                    rows.add(row);
                }
            }
        }
        String label = Map.of("AVG","平均水位","MIN","最低水位","MAX","最高水位").get(op);
        List<String> labels = district ? List.of("站码",label+"（米）","分区") : List.of("站码",label+"（米）");
        JSONObject result = new JSONObject();
        result.put("success",true);
        result.put("day",day.toString());
        result.put("operation",op);
        result.put("type","1");
        result.put("selectColumn",district ? List.of("station_code","level_m","district") : List.of("station_code","level_m"));
        result.put("selectColumnDescription",labels);
        result.put("dimension","station_code");
        result.put("measure",List.of("level_m"));
        result.put("sql",sql.replace("?", "'"+day+"'"));
        result.put("truncated",truncated);
        result.put("detailData",Map.of("label",labels,"list",rows));
        result.put("chatData",Map.of("xAxisData",names,"yAxisDataArr",List.of(levels)));
        StringJoiner summary = new StringJoiner("，");
        for (int i=0; i<Math.min(5,rows.size()); i++) {
            summary.add(names.get(i)+" 站 "+(district ? rows.get(i).get("district")+" " : "")+levels.get(i).stripTrailingZeros().toPlainString()+" 米");
        }
        result.put("msg",rows.isEmpty() ? day+" 暂无观测数据" :
                day+" "+label+"，"+summary+(rows.size()>5 ? "，其余见明细" : "")+(truncated ? "（仅显示前 500 站）" : ""));
        return result;
    }
}
