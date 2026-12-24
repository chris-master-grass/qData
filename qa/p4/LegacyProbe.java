import java.util.*;
import tech.qiantong.qdata.quality.utils.quality.enums.*;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;

class LegacyProbe {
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
        rule.setRuleColumns(Arrays.asList(names));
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
        var cfg=rule.getConfig();
        cfg.put("ignoreNullValue",false);
        cfg.put("ignoreCase",false);
        cfg.put("regex","^[A-Z][0-9]{2}$");
        probe("CODE",new CharacterValidationGenerator(),"STATION_REF","'B02'","'A-1'","NULL");
        cfg.put("minLength",2);cfg.put("maxLength",4);
        probe("LEN",new LengthValidationGenerator(),"ZONE_REF","'AB'","'12345'","NULL","'XY12'");
        cfg.put("scale",2);cfg.put("skipInteger",true);
        probe("PREC",new DecimalPrecisionGenerator(),"DEPTH_M","'3.25'","'4.256'","'6'","NULL");
        cfg.put("validValues",List.of("OPEN","CLOSED"));
        probe("STATE",new EnumValidationGenerator(),"GATE_STATE","'OPEN'","'VOID'","'CLOSED'","NULL");
        cfg.put("conditions",List.of(Map.of("leftField","START_AT","operator","<=","rightField","END_AT")));
        probe("ORDER",new TimeOrderValidationGenerator(),"START_AT,END_AT","'08:00','09:00'","'10:00','09:00'","'12:00','12:00'","NULL,'10:00'");
        cfg.put("fillStrategy",1);
        probe("PAIR",new GroupFieldCompletenessGenerator(),"EAST_M,NORTH_M","3,5","NULL,5","NULL,NULL","3,NULL");
        cfg.put("minValue",0);cfg.put("maxValue",12);cfg.put("includeBoundary",true);
        probe("RANGE",new NumericRangeValidationGenerator(),"DEPTH_M","0","12","12.1","NULL","-1");
        probe("KEY",new CompositeUniquenessGenerator(),"SITE_ID,OBS_DAY","1,2","1,2","2,2","1,3");
    }
}
