import tech.qiantong.qdata.module.ds.service.api.impl.SqlOrigins;
import com.alibaba.fastjson2.JSONArray;
import java.util.Map;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.ExecuteConfig;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;

public final class OriginsProbe {
    static void reject(String sql) {
        try { SqlOrigins.parse(sql,"basin"); }
        catch(IllegalArgumentException expected) { return; }
        throw new AssertionError("Ambiguous SQL accepted: "+sql);
    }
    private static void wizard() {
        JdbcTemplate db=new JdbcTemplate() {
            @Override @SuppressWarnings("unchecked")
            public <T> List<T> query(String sql,RowMapper<T> mapper,Object... args) {
                assert args.length==1 && Long.valueOf(7).equals(args[0]);
                return List.of((T)new String[]{"PostgreSQL","hydrology","public"});
            }
        };
        var cfg=new ExecuteConfig();
        cfg.setSourceId("7");
        cfg.setApiServiceType("1");
        cfg.setTableName("gauges");
        ResParam field=new ResParam();
        field.setFieldName("district");
        var origins=SqlOrigins.inspect(db,cfg,List.of(field));
        var mapping=JSONArray.parseArray("""
            [{"database":"hydrology","schema":"public","table":"gauges","column":"district","alias":"district"}]
            """);
        assert SqlOrigins.matches(origins,mapping);
        mapping.getJSONObject(0).put("database","archive");
        assert !SqlOrigins.matches(origins,mapping);
        mapping.getJSONObject(0).remove("database");
        assert !SqlOrigins.matches(origins,mapping);
        cfg.setSid("archive");
        try { SqlOrigins.inspect(db,cfg,List.of(field)); throw new AssertionError("Incorrect schema accepted"); }
        catch(IllegalArgumentException expected) { }
        cfg.setSid("public");
        cfg.setApiServiceType("2");
        cfg.setSqlText("SELECT district FROM archive.gauges");
        assert SqlOrigins.inspect(db,cfg,List.of(field)).get("district").equals(
                Map.of("database","hydrology","schema","archive","table","gauges","column","district"));
        System.out.println("P1-FIX-46 OK wizard and SQL database/schema separation, forged or missing scope rejected");
    }
    public static void main(String[] args) {
        wizard();
        String joins=" FROM gauges g JOIN events e ON e.id=g.id";
        Map<String,Map<String,String>> refs=SqlOrigins.parse("SELECT g.id AS station_id,e.id AS event_id"+joins,"basin");
        assert refs.get("event_id").get("table").equals("events");
        assert refs.get("station_id").get("table").equals("gauges");
        String nested="SELECT q.depth*100 AS cm FROM (SELECT AVG(r.level_m) AS depth FROM basin.readings r) q";
        refs=SqlOrigins.parse(nested,"other");
        JSONArray mapping=JSONArray.parseArray("[{\"schema\":\"basin\",\"table\":\"readings\",\"column\":\"level_m\",\"alias\":\"cm\"}]");
        assert SqlOrigins.matches(refs,mapping);
        mapping.getJSONObject(0).put("column","depth");
        assert !SqlOrigins.matches(refs,mapping);
        assert SqlOrigins.parse("SELECT CAST(DATE(obs_date) AS CHAR) AS stat_date, AVG(water_level_m) AS avg_water_level "+
                "FROM hydrology.hyd_water_level WHERE obs_date >= CURDATE() - INTERVAL 29 DAY "+
                "${ AND station_code = :station_code } GROUP BY station_code,stat_date","basin").get("stat_date").get("column").equals("obs_date");
        reject("SELECT id"+joins);
        reject("SELECT g.id,e.id"+joins);
        reject("SELECT g.id + e.id AS mixed"+joins);
        reject("SELECT * FROM readings");
        reject("SELECT (SELECT MAX(level_m) FROM readings) AS x FROM gauges");
        reject("SELECT id FROM gauges UNION SELECT id FROM events");
        reject("SELECT id FROM gauges; SELECT id FROM events");
        reject("SELECT q.missing FROM (SELECT id FROM gauges) q");
        reject("SELECT id FROM gauges ${ UNION SELECT id FROM events }");
        System.out.println("P1-FIX-32 OK projections, joins, nested aliases, aggregates, mismatched sources and 9 refused cases");
    }
}
