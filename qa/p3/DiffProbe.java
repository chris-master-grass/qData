import java.util.*;
import tech.qiantong.qdata.module.mc.controller.admin.columnLog.vo.McColumnLogRespVO;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.SnapshotDiff;
class DiffProbe {
    static McColumnLogRespVO column(String name,String type,Integer size,String nullable) {
        var c=new McColumnLogRespVO();
        c.setColumnName(name);c.setColumnType(type);c.setColumnLength(size);c.setNullableFlag(nullable);
        return c;
    }
    public static void main(String[] args) {
        var id=column("station_id","BIGINT",null,"1");
        var level=column("water_level","DECIMAL",null,"0");
        level.setColumnPrecision(10);level.setColumnScale(2);level.setDefaultValue("0");
        var a=List.of(id,column("station_name","VARCHAR",50,"0"),column("old_code","VARCHAR",16,"0"));
        var b=List.of(id,column("station_name","VARCHAR",100,"1"),level);
        var changes=SnapshotDiff.compare(a,b);
        assert changes.size()==3 && changes.get(0).get("kind").equals("DELETE") && changes.get(2).get("kind").equals("ADD");
        assert changes.get(1).get("before").equals(Map.of("length",50,"nullable","YES"));
        assert changes.get(1).get("after").equals(Map.of("length",100,"nullable","NO"));
        assert SnapshotDiff.compare(a,a).isEmpty();
        var next=column("water_level","DECIMAL",null,"0");
        next.setColumnPrecision(12);next.setColumnScale(2);next.setDefaultValue("1");next.setColumnComment("校准水位");
        assert SnapshotDiff.compare(List.of(level),List.of(next)).get(0).get("after")
            .equals(Map.of("precision",12,"default","1","comment","校准水位"));
        System.out.println("Diff OK "+changes);
    }
}
