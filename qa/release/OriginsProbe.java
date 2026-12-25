import tech.qiantong.qdata.module.ds.service.api.impl.SqlOrigins;
import com.alibaba.fastjson2.JSONArray;
import java.util.Map;

public final class OriginsProbe {
    static void reject(String sql) {
        try { SqlOrigins.parse(sql,"basin"); }
        catch(IllegalArgumentException expected) { return; }
        throw new AssertionError("Ambiguous SQL accepted: "+sql);
    }
    public static void main(String[] args) {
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
