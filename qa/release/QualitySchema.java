import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;

/** Initialize the disposable DM8 business schema with the same daily observations as MySQL. */
class QualitySchema {
    public static void main(String[] args) throws Exception {
        String url="jdbc:dm://127.0.0.1:"+System.getenv("PEER_DM_PORT");
        String password=System.getenv("REPORT_PASSWORD");
        try(Connection admin=DriverManager.getConnection(url,"SYSDBA",System.getenv("SYSDBA_PWD"));
            Statement s=admin.createStatement()) {
            s.execute("CREATE USER QX_WATER IDENTIFIED BY \""+password+"\"");
            s.execute("GRANT CREATE SESSION TO QX_WATER");
            s.execute("CREATE TABLE QX_WATER.station_registry(station_code VARCHAR(16) PRIMARY KEY,district VARCHAR(20),active_flag CHAR(1))");
            s.execute("INSERT INTO QX_WATER.station_registry VALUES ('A','甲区','1'),('B','乙区','1')");
            String daily=Files.readString(Path.of("qa/release/browser/daily.sql"));
            String sql=daily.substring(0,daily.indexOf("INSERT INTO dpp_quality_task"))
                    +daily.substring(daily.indexOf("ALTER TABLE basin.qx_daily"));
            for(String statement:sql.replace("basin.","QX_WATER.").replace("AS CHAR)","AS VARCHAR(9))").split(";")) {
                if(!statement.isBlank()) s.execute(statement);
            }
        }
        try(Connection business=DriverManager.getConnection(url,"QX_WATER",password);
            Statement s=business.createStatement();
            ResultSet rows=s.executeQuery("SELECT COUNT(*) FROM qx_daily")) {
            if(!rows.next()||rows.getInt(1)!=4) throw new AssertionError("Daily rows");
        }
    }
}
