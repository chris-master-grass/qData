import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.Map;
import tech.qiantong.qdata.common.database.constants.DbQueryProperty;

/** Probe local registered readers. Never log credentials or SQL errors containing connection details. */
class ProjectConnections {
    static void reader() throws SQLException {
        try(var db=DriverManager.getConnection(System.getenv("QDATA_AI_SOURCE_7_URL"),
                System.getenv("QDATA_AI_SOURCE_7_USER"),System.getenv("QDATA_AI_SOURCE_7_PASSWORD"));
            var s=db.createStatement()) {
            try(var r=s.executeQuery("SELECT COUNT(*),AVG(w.water_level_m) FROM hyd_water_level w "+
                        "JOIN hyd_station s USING(station_code) WHERE w.obs_date='2025-06-01'")) {
                if(!r.next() || r.getLong(1)!=999 || Math.abs(r.getDouble(2)-100.2295035)>1e-7)
                    throw new IllegalStateException("Unexpected reader result");
            }
            try {
                s.executeQuery("SELECT trace_id FROM hyd_water_level LIMIT 0");
                throw new IllegalStateException("Unexpected column access");
            } catch(SQLException e) {
                if(e.getErrorCode()!=1143 && e.getErrorCode()!=1142) throw e;
            }
            System.out.println("FIX-39 reader join matched and restricted column denied");
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length==1 && "reader".equals(args[0])) {
            try { reader(); }
            catch(SQLException ex) {
                System.err.println("Reader connection error "+ex.getErrorCode());
                System.exit(1);
            }
            return;
        }
        Map<Integer,String> targets=Map.of(1,"ODS.ODS_HYD_WATER_LEVEL",2,"DWD.DWD_WATER_LEVEL_CLEAN_STD",
            3,"DWS.DWS_WATER_LEVEL_DAILY_AGG",4,"ADS.ADS_BASIN_WATER_MONTH_REPORT_WIDE_FULL",
            7,"hydrology.hyd_water_level",8,"WATER_TP.STATION");
        var input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        int count=0;
        for(String line;(line=input.readLine())!=null;) {
            var parts=line.split("\\t",2);
            int id=Integer.parseInt(parts[0]);
            if(!targets.containsKey(id)) throw new IllegalArgumentException();
            boolean mysql=id==7;
            var source=new DbQueryProperty(mysql?"MySql":"DM8","127.0.0.1",mysql?3306L:15236L,parts[1]);
            String url=mysql?"jdbc:mysql://127.0.0.1:3306/hydrology?useSSL=false&allowPublicKeyRetrieval=true":"jdbc:dm://127.0.0.1:15236";
            try(var db=DriverManager.getConnection(url,source.getUsername(),source.getPassword());
                var s=db.createStatement();var r=s.executeQuery("SELECT COUNT(*) FROM "+targets.get(id))) {
                r.next();
                System.out.println("Source "+id+" "+targets.get(id)+" "+r.getLong(1));
                count++;
            } catch(SQLException ex) {
                System.out.println("Source "+id+" connection error "+ex.getErrorCode());
            }
        }
        if(count!=targets.size()) System.exit(1);
    }
}
