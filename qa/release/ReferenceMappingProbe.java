import java.util.*;
import java.sql.*;
import tech.qiantong.qdata.quality.utils.quality.enums.ReferenceChecks;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;

public class ReferenceMappingProbe {
    public static void main(String[] args) throws SQLException {
        if (Arrays.equals(args,new String[]{"--live"})) {
            exerciseDatabase();
            return;
        }
        for(String db:List.of("MySql","DM8")) {
            var source=new DaDatasourceDO();
            source.setDatasourceType(db);
            var rule=new QualityRuleEntity();
            rule.setDaDatasourceById(source);
            rule.setTableName("gate_log");
            rule.setRuleColumn("station_id,gate_no,state_code");
            var checks=new ReferenceChecks();
            Map<String,Object> config=new HashMap<>();
            config.put("referenceTable","gate_directory");
            config.put("referenceKeys","site,gate_id");
            config.put("referenceValue","status_code");
            config.put("activeColumn","flag");
            config.put("activeValue","生效");
            config.put("comparison","EXACT");
            rule.setConfig(config);
            String query=checks.daily().generateSql(rule);
            assert query.contains("peer_data.gate_id=src.gate_no") && query.contains("src.state_code=peer_data.status_code");
            rule.setRuleColumn("station_id,gate_no");
            assert checks.master().generateErrorSql(rule).contains("peer_data.flag='生效'");
            config.put("allowNull",true);
            assert checks.parent().generateValidDataSql(rule,10,0).contains("src.gate_no IS NULL THEN 'OK'");
            for(String[] pair:new String[][]{{"referenceTable","other.db"},{"activeValue","' OR 1=1"},
                    {"referenceKeys","site,site"},{"referenceKeys","site"},{"onMissing","X"},{"onDuplicate","X"}}) {
                Object old=config.put(pair[0],pair[1]);
                try {
                    checks.master().generateSql(rule);
                    throw new AssertionError("Invalid reference configuration accepted");
                } catch (IllegalArgumentException expected) { config.put(pair[0],old); }
            }
            System.out.println(db+" reference mapping, exact comparison, null handling and validation OK");
        }
    }
    static void check(Statement s,String key,String sql,int errors)throws SQLException{
        try(ResultSet r=s.executeQuery(sql)){
            if(!r.next()||r.getInt(1)!=6||r.getInt(2)!=errors)throw new AssertionError(key+" expected 6 rows, "+errors+" exceptions");
            System.out.println(key+" total=6 errors="+errors+" OK");
        }
    }

    // Ports and one-use credentials are provisioned by reference_live.py.
    private static void exerciseDatabase() throws SQLException {
        for (String db:List.of("DM8","MySql")) {
            boolean dm=db.equals("DM8");
            int port=Integer.parseInt(System.getenv(dm?"PEER_DM_PORT":"PEER_MY_PORT"));
            String url=dm?"jdbc:dm://127.0.0.1:"+port:
                    "jdbc:mysql://127.0.0.1:"+port+"/basin?allowPublicKeyRetrieval=true&useSSL=false";
            String password=System.getenv(dm?"SYSDBA_PWD":"MYSQL_ROOT_PASSWORD");
            try (Connection c=DriverManager.getConnection(url,dm?"SYSDBA":"root",password);
                 Statement s=c.createStatement()) {
                s.execute("CREATE TABLE gate_log(station_id INT,gate_no INT,state_code VARCHAR(20),reading DECIMAL(8,3))");
                s.execute("CREATE TABLE gate_directory(site INT,gate_id INT,status_code VARCHAR(20),target_m DECIMAL(8,3),flag VARCHAR(20))");
                for(String row:List.of("1,1,'OPEN',2.01","1,2,'CLOSED',1","1,3,'OPEN',3","2,1,'CLOSED',2","2,2,'CLOSED',2","2,NULL,'OPEN',2"))
                    s.execute("INSERT INTO gate_log VALUES("+row+")");
                for(String row:List.of("1,1,'OPEN',2,'ACTIVE'","1,1,'CLOSED',3,'ARCHIVE'","1,2,'CLOSED',1,'ACTIVE'","1,2,'OPEN',2,'ACTIVE'","1,3,'OPEN',3,'ARCHIVE'","2,1,'OPEN',1,'ACTIVE'","2,2,'CLOSED',2,'ACTIVE'"))
                    s.execute("INSERT INTO gate_directory VALUES("+row+")");
                var source=new DaDatasourceDO();
                source.setDatasourceType(db);
                var rule=new QualityRuleEntity();
                rule.setDaDatasourceById(source);
                rule.setTableName("gate_log");
                var checks=new ReferenceChecks();
                Map<String,Object> cfg=new HashMap<>(Map.of("referenceTable","gate_directory","referenceKeys","site,gate_id","referenceValue","status_code","activeColumn","flag","activeValue","ACTIVE","comparison","EXACT"));
                rule.setConfig(cfg);
                rule.setRuleColumn("station_id,gate_no,state_code");
                check(s,db+" exact",checks.daily().generateSql(rule),4);
                rule.setRuleColumn("station_id,gate_no,reading");
                cfg.put("comparison","NUMBER"); cfg.put("threshold","0.05"); cfg.put("referenceValue","target_m");
                check(s,db+" numeric",checks.daily().generateSql(rule),4);
                cfg.put("onDuplicate","ANY");cfg.put("onMissing","IGNORE");
                check(s,db+" tolerant",checks.daily().generateSql(rule),2);
                rule.setRuleColumn("station_id,gate_no");
                cfg.remove("onDuplicate");cfg.remove("onMissing");
                check(s,db+" master",checks.master().generateSql(rule),3);
                cfg.put("allowNull",true);
                check(s,db+" parent",checks.parent().generateSql(rule),2);
                s.execute("DROP TABLE gate_log");s.execute("DROP TABLE gate_directory");
            }
        }
    }
}
