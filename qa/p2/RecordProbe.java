import java.util.*;
import tech.qiantong.qdata.quality.utils.quality.enums.RecordChecks;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;

class RecordProbe {
    private static final QualityRuleEntity rule = new QualityRuleEntity();
    private static void probe(String key, QualitySqlGenerator check, String columns, String... rows) {
        StringJoiner input = new StringJoiner(" UNION ALL ", "(", ") visits");
        String[] names = columns.split(",");
        int id=0;
        for (String data : rows) {
            String[] values=data.split(",",-1);
            StringBuilder sql = new StringBuilder("SELECT "+(++id)+" AS RID");
            for (int i=0;i<names.length;i++) sql.append(", "+values[i]+" AS "+names[i]);
            if ("DM8".equals(rule.getDaDatasourceById().getDatasourceType())) sql.append(" FROM DUAL");
            input.add(sql);
        }
        rule.setRuleColumn(columns);
        rule.setTableName(input.toString());
        System.out.println("SELECT 'S_"+key+"',totalCount,errorCount FROM ("+check.generateSql(rule)+") r;");
        System.out.println("SELECT 'V_"+key+"',RID FROM ("+check.generateValidDataSql(rule,100,0)+") r;");
        System.out.println("SELECT 'E_"+key+"',RID FROM ("+check.generateErrorSql(rule)+") r;");
    }
    public static void main(String[] args) {
        var source=new DaDatasourceDO();
        source.setDatasourceType(args[0]);
        rule.setDaDatasourceById(source);
        rule.setConfig(new HashMap<>());
        var checks=new RecordChecks();
        probe("CONTACT",checks.exclusive(),"RADIO_CODE,DUTY_MAIL","'HZ-02',NULL","NULL,'north@example.org'",
            "'HZ-02','north@example.org'","'  ',NULL");
        probe("RECORD",checks.empty(),"STATION_CODE,GAUGE_NOTE","NULL,'   '","'ST0060',NULL","'',''","NULL,'0'");
        rule.getConfig().put("whenValue","已完成");
        probe("FINISH",checks.conditional(),"WORK_STATE,END_AT","'已完成','2026-12-01 17:30:00'","'已完成',NULL",
            "'进行中',NULL","'已完成','  '");
        probe("LEVEL",checks.ordered(),"MIN_M,AVG_M,MAX_M","2.0,3.0,4.0","8.0,8.0,8.0","3.8,2.0,4.8",
            "NULL,2.0,3.0","-1.5,-0.4,0.5","3,4,2");
        for(String columns : List.of("MIN_M,MAX_M","A,A,B","A,B,C;")) {
            rule.setRuleColumn(columns);
            try { checks.ordered().generateSql(rule); throw new AssertionError(columns); }
            catch(IllegalArgumentException expected) {}
        }
    }
}
