package tech.qiantong.qdata.ai.core.service.impl;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.MapPropertySource;
import static tech.qiantong.qdata.ai.core.service.impl.AnalysisCatalog.*;

public class AnalysisDialectProbe {
    private static final LocalDate TODAY=LocalDate.of(2026,12,26);
    static JSONObject run(Connection db,Scope scope,boolean dm,String json) throws Exception {
        return AnalysisQuery.compile(scope,json,null,TODAY,dm).execute(db);
    }
    static void check(boolean dm) throws Exception {
        String url="jdbc:"+(dm?"dm":"mysql")+"://127.0.0.1:"+System.getenv(dm?"PEER_DM_PORT":"PEER_MY_PORT")
                +(dm?"":"/basin?useSSL=false&allowPublicKeyRetrieval=true");
        String pwd=System.getenv("REPORT_PASSWORD");
        try(Connection admin=DriverManager.getConnection(url,dm?"SYSDBA":"root",System.getenv(dm?"SYSDBA_PWD":"MYSQL_ROOT_PASSWORD"));
            Statement s=admin.createStatement()) {
            String table=dm?"QX_REPORT.\"gauge\"":"gauge";
            String q=dm?"\"":"`";
            if(dm) {
                s.execute("CREATE USER QX_REPORT IDENTIFIED BY \""+pwd+"\"");
                s.execute("GRANT CREATE SESSION TO QX_REPORT");
            } else s.execute("CREATE USER 'QX_REPORT'@'%' IDENTIFIED BY '"+pwd+"'");
            s.execute(("CREATE TABLE "+table+" (#site# VARCHAR(12), #observed# DATE, #depth# DECIMAL(8,2), #warning# DECIMAL(8,2))").replace("#",q));
            for(String values:List.of("'QX-1','2025-11-01',3,4","'QX-1','2026-11-01',6,4",
                    "'QX-1','2026-11-03',2,4","'QX-2','2026-11-03',5,4","'QX-2','2026-11-04',NULL,4"))
                s.execute("INSERT INTO "+table+" VALUES ("+values+")");
            if(!dm) s.execute("GRANT SELECT ON basin.gauge TO 'QX_REPORT'@'%'");
        }
        StandardEnvironment env=new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("reader",Map.of(
                "QDATA_AI_SOURCE_7_URL",url,"QDATA_AI_SOURCE_7_USER","QX_REPORT",
                "QDATA_AI_SOURCE_7_PASSWORD",pwd,"QDATA_AI_SOURCE_7_SCHEMA","QX_REPORT")));
        AnalysisCatalog catalog=new AnalysisCatalog(null,env);
        Table fact=new Table("gauge","水情观测",List.of(new Field("site","站点","text","dimension"),
                new Field("observed","日期","date"),new Field("depth","水位","number","metric"),
                new Field("warning","警戒水位","number")));
        Scope scope=bind(1L,new Dataset("7","青溪水情","7","测站",new Definition(List.of(fact),List.of())),
                "gauge",new Selection("7",List.of("gauge.site","gauge.observed","gauge.depth","gauge.warning"),List.of(),null),false);
        try(Connection db=catalog.open(7L)) {
            JSONObject raw=run(db,scope,dm,"""
                    {"detail":["gauge.site","gauge.observed","gauge.depth"],"by":1,"order":"DESC","limit":1,
                     "filters":[{"field":"gauge.depth","op":"GT_FIELD","value":"gauge.warning"}]}
                    """);
            assert raw.getBooleanValue("truncated") && raw.getJSONObject("detailData").getJSONArray("list")
                    .getJSONObject(0).getString("g0").equals("QX-2");
            JSONObject rates=run(db,scope,dm,"""
                {"metrics":[{"op":"RATIO","left":{"op":"COUNT","field":"gauge.depth","when":{"field":"gauge.depth","op":"GT_FIELD","value":"gauge.warning"}},
                 "right":{"op":"COUNT","field":"gauge.depth"},"percent":true},
                 {"op":"DIFF","left":{"op":"MAX","field":"gauge.depth"},"right":{"op":"MIN","field":"gauge.depth"}},
                 {"op":"RATIO","left":{"op":"SUM","field":"gauge.depth"},"right":{"op":"COUNT","field":"gauge.depth","when":{"field":"gauge.depth","op":"LT","value":0}}}]}
                """).getJSONObject("detailData").getJSONArray("list").getJSONObject(0);
            assert rates.getDoubleValue("m0")==50 && rates.getDoubleValue("m1")==4 && rates.get("m2")==null : rates;
            JSONObject trend=run(db,scope,dm,"""
                {"window":{"field":"gauge.observed","start":"2026-11-01","end":"2026-11-04"},"grain":"DAY","groups":["gauge.site"],
                "metrics":[{"op":"AVG","field":"gauge.depth"}],"compare":"YEAR","growth":true}
                """);
            var chart=trend.getJSONObject("chatData");
            assert trend.getIntValue("dataType")==2 && chart.getJSONArray("titles").size()==4;
            assert chart.getJSONArray("yAxisDataArr").getJSONArray(0).size()==4
                    && chart.getJSONArray("yAxisDataArr").getJSONArray(0).get(1)==null;
            assert trend.getJSONObject("detailData").getJSONArray("list").getJSONObject(0).getDoubleValue("rate0")==100;
            String grouped="""
                {"window":{"field":"gauge.observed","start":"2026-11-01","end":"2026-11-30"},"grain":"MONTH",
                 "filters":[{"field":"gauge.site","op":"EQ","value":"QX-1"}],"metrics":[{"op":"AVG","field":"gauge.depth"}],
                 "compare":"YEAR","growth":true}
                """;
            JSONObject month=run(db,scope,dm,grouped).getJSONObject("detailData").getJSONArray("list").getJSONObject(0);
            assert month.getDoubleValue("m0")==4 && month.getDoubleValue("p0")==3 && month.getDoubleValue("rate0")==33.3333 : month;
            JSONObject drill=AnalysisQuery.compile(scope,"""
                {"detail":["gauge.site","gauge.depth"],"order":"ASC","by":1}
                """,grouped,TODAY,dm).execute(db);
            var filtered=drill.getJSONObject("detailData").getJSONArray("list");
            assert filtered.size()==2 && filtered.getJSONObject(0).getDoubleValue("g1")==2
                    && filtered.getJSONObject(1).getDoubleValue("g1")==6;
            JSONObject missing=run(db,scope,dm,"""
                {"detail":["gauge.depth"],"filters":[{"field":"gauge.observed","op":"EQ","value":"2026-11-04"}]}
                """);
            assert missing.getJSONObject("detailData").getJSONArray("list").getJSONObject(0).get("g0")==null;
            for(String bad:List.of("{\"detail\":[\"gauge.hidden\"]}","{\"detail\":[\"gauge.depth\"],\"order\":\"SQL\"}",
                    "{\"metrics\":[{\"op\":\"COUNT\",\"field\":\"gauge.site\"}],\"groups\":[\"gauge.depth\"]}",
                    "{\"metrics\":[{\"op\":\"RATIO\",\"left\":{},\"right\":{}}]}")) {
                try { AnalysisQuery.compile(scope,bad,null,TODAY,dm); throw new AssertionError(bad); }
                catch(tech.qiantong.qdata.common.exception.ServiceException expected) {}
            }
            System.out.println((dm?"DM8":"MySQL")+" OK raw details, filters, ordering, truncation, 50%, difference 4, zero divisor, 100% growth, 4 series, monthly growth, follow-up drilldown, nulls and invalid inputs");
        }
    }
    public static void main(String[] args) throws Exception { check(false); check(true); }
}
