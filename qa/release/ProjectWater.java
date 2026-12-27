import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** Bounded business copy for the three water APIs, never an external endpoint. */
class ProjectWater {
    record Table(String name,String columns,String types,int rows,String order) {
        String select() { return "SELECT "+columns+" FROM "+name+" ORDER BY "+order; }
    }
    static final List<Table> TABLES=List.of(
        new Table("WATER_TP.STATION","STATION_ID,STATION_CODE,STATION_NAME,BASIN_CODE,RIVER_NAME,STATUS",
            "NUMBER(19),VARCHAR(128),VARCHAR(512),VARCHAR(128),VARCHAR(512),NUMBER(2)",504,"STATION_ID"),
        new Table("DWS.DWS_WATER_LEVEL_DAILY_AGG","STAT_DATE,STATION_ID,STATION_CODE,AVG_LEVEL,P95_LEVEL,MAX_LEVEL,MIN_LEVEL",
            "VARCHAR(64),VARCHAR(64),VARCHAR(128),VARCHAR(64),VARCHAR(64),VARCHAR(64),VARCHAR(64)",500,
            "STAT_DATE DESC,STATION_CODE,STATION_ID"));

    static byte[] capture(Connection db) throws Exception {
        var buffer=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(buffer);var statement=db.createStatement()) {
            for(Table table:TABLES) {
                try(var rows=statement.executeQuery(table.select())) {
                    int n=0;
                    while(rows.next()) {
                        for(int i=1;i<=rows.getMetaData().getColumnCount();i++) {
                            String value=rows.getString(i);
                            out.writeBoolean(value!=null);
                            if(value!=null) out.writeUTF(value);
                        }
                        n++;
                    }
                    if(n!=table.rows) throw new IllegalStateException("Unexpected row count "+table.name);
                }
            }
        }
        return buffer.toByteArray();
    }

    static void restore(Connection db,byte[] bytes) throws Exception {
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes));var statement=db.createStatement()) {
            for(Table table:TABLES) {
                String user=table.name.split("\\.")[0];
                String password=System.getenv("REPORT_PASSWORD");
                statement.execute("CREATE USER "+user+" IDENTIFIED BY \""+password+"\"");
                statement.execute("GRANT CREATE SESSION TO "+user);
                if(user.equals("WATER_TP")) statement.execute("GRANT CREATE VIEW TO "+user);
                var fields=table.columns.split(",");
                var types=table.types.split(",");
                var defs=new ArrayList<String>();
                for(int i=0;i<fields.length;i++) defs.add(fields[i]+" "+types[i]);
                statement.execute("CREATE TABLE "+table.name+"("+String.join(",",defs)+")");
                try(var insert=db.prepareStatement("INSERT INTO "+table.name+" VALUES ("+
                        String.join(",",Collections.nCopies(fields.length,"?"))+")")) {
                    for(int row=0;row<table.rows;row++) {
                        for(int i=1;i<=fields.length;i++) insert.setString(i,in.readBoolean()?in.readUTF():null);
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
            }
            statement.execute("GRANT SELECT ON DWS.DWS_WATER_LEVEL_DAILY_AGG TO WATER_TP WITH GRANT OPTION");
        }
        if(!Arrays.equals(bytes,capture(db))) throw new IllegalStateException("DM8 copy differs");
    }

    static void references(Connection db,boolean apply) throws Exception {
        try(var statement=db.createStatement()) {
            String path="sql/changes/data-quality/reference/";
            try(var r=statement.executeQuery("SELECT COUNT(*) FROM USER_OBJECTS WHERE OBJECT_NAME IN ('DQ_STATION_REGISTRY','DQ_WATER_DAILY')")) {
                r.next();
                int n=r.getInt(1);
                if(n!=0 && n!=2) throw new IllegalStateException("Partial DM8 reference views");
                if(n==0 && !apply) throw new IllegalStateException("Missing DM8 reference views");
                apply=n==0;
            }
            List<String> created=new ArrayList<>();
            try {
                String[] definitions=Files.readString(Path.of(path+"water-dm8.sql")).replaceAll("(?m)^--.*","").split(";");
                for(String definition:definitions) {
                    if(definition.isBlank()) continue;
                    String name=definition.trim().split("\\s+")[2];
                    String expected=definition.substring(definition.indexOf(" AS\n")+4).trim();
                    if(apply) {
                        statement.execute(definition);
                        created.add(name);
                    }
                    try(var r=statement.executeQuery("SELECT COUNT(*) FROM (SELECT * FROM "+name+" MINUS "+expected+") a")) {
                        r.next();
                        if(r.getInt(1)!=0) throw new IllegalStateException("DM8 reference data drift");
                    }
                    try(var r=statement.executeQuery("SELECT COUNT(*) FROM "+name)) {
                        r.next();
                        if(r.getInt(1)!=(name.endsWith("registry")?504:500)) throw new IllegalStateException("DM8 reference count");
                    }
                }
                for(String check:Files.readString(Path.of(path+"check.sql")).replaceAll("(?m)^--.*","").split(";")) {
                    if(check.isBlank()) continue;
                    try(var r=statement.executeQuery(check)) {
                        r.next();
                        if(r.getInt(1)!=0) throw new IllegalStateException("DM8 reference integrity");
                    }
                }
            } catch(Exception ex) {
                for(String view:created) statement.execute("DROP VIEW "+view);
                throw ex;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String mode=args[0];
        Path file=Path.of(args[1],"water.bin");
        boolean copy=mode.equals("restore");
        String port=copy?System.getenv("PEER_DM_PORT"):"15236";
        String url="jdbc:dm://127.0.0.1:"+Integer.parseInt(port);
        if(copy && port.equals("15236")) throw new IllegalArgumentException("Reserved source port");
        try(var db=DriverManager.getConnection(url,copy?"SYSDBA":"WATER_TP",System.getenv(copy?"SYSDBA_PWD":"WATER_PASSWORD"))) {
            switch(mode) {
                case "backup" -> Files.write(file,capture(db),StandardOpenOption.CREATE_NEW);
                case "restore" -> {
                    restore(db,Files.readAllBytes(file));
                    try(var reader=DriverManager.getConnection(url,"WATER_TP",System.getenv("REPORT_PASSWORD"))) {
                        references(reader,true);
                        references(reader,false);
                    }
                }
                case "apply","check" -> {
                    if(!Arrays.equals(Files.readAllBytes(file),capture(db))) throw new IllegalStateException("DM8 source changed");
                    references(db,mode.equals("apply"));
                }
                default -> throw new IllegalArgumentException();
            }
            System.out.println("DM8 "+mode+" OK, 504 stations and 500 daily rows");
        }
    }
}
