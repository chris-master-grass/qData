import java.util.*;
import tech.qiantong.qdata.quality.utils.quality.enums.ReferenceChecks;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;

class ReferenceProbe {
    static final QualityRuleEntity rule = new QualityRuleEntity();
    static String dual;
    static String rows(String cols,String... items) {
        StringJoiner data=new StringJoiner(" UNION ALL ","(",")");
        String[] names=cols.split(",");
        for(String row:items) {
            StringJoiner values=new StringJoiner(",","SELECT ",dual);
            String[] cells=row.split(",");
            for(int i=0;i<names.length;i++) values.add(cells[i]+" AS "+names[i]);
            data.add(values.toString());
        }
        return data.toString();
    }
    static void test(String name,QualitySqlGenerator g,String cols,String... data) {
        rule.setRuleColumn(cols);
        rule.setTableName(rows("RID,"+cols,data)+" observations");
        String parent=rows("station_code,active_flag","'A','1'","'B','0'");
        String daily=rows("station_code,stat_date,avg_level","'A',1,3.0","'B',1,8.0","'A',2,4.0","'A',2,4.1");
        String sql="SELECT 'S_"+name+"',totalCount,errorCount FROM ("+g.generateSql(rule)+") s;\n"+
                "SELECT 'V_"+name+"',RID FROM ("+g.generateValidDataSql(rule,100,0)+") v;\n"+
                "SELECT 'E_"+name+"',RID,DQ_REASON FROM ("+g.generateErrorSql(rule)+") e;";
        System.out.println(sql.replace("dq_station_registry",parent).replace("dq_water_daily",daily+" daily_ref"));
    }
    public static void main(String[] args) {
        var source=new DaDatasourceDO();
        source.setDatasourceType(args[0]);rule.setDaDatasourceById(source);
        dual=args[0].equals("DM8")?" FROM DUAL":"";
        rule.setConfig(new HashMap<>());
        var checks=new ReferenceChecks();
        rule.getConfig().put("threshold","20");
        test("M",checks.median(),"LEVEL_M","1,9","2,10","3,11","4,100");
        test("R",checks.master(),"CODE_ID","1,'A'","2,'B'","3,'C'");
        rule.getConfig().put("threshold","0.05");
        test("D",checks.daily(),"CODE_ID,DAY_NO,LEVEL_M","1,'A',1,3","2,'B',1,8.06","3,'C',1,4","4,'A',1,3.05","5,'A',2,4");
        test("P",checks.parent(),"CODE_ID","1,'A'","2,'B'","3,'C'","4,NULL");
        rule.getConfig().put("allowNull",true);
        test("N",checks.parent(),"CODE_ID","1,NULL","2,'A'");
    }
}
