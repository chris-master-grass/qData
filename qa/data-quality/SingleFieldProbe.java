import java.util.*;
import tech.qiantong.qdata.quality.utils.quality.enums.SingleFieldChecks;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;

/** Emit SELECT-only probes. Each query uses a derived table, never business records. */
class SingleFieldProbe {
    static final QualityRuleEntity rule = new QualityRuleEntity();
    static void check(String key, QualitySqlGenerator generator, String... values) {
        StringJoiner rows = new StringJoiner(" UNION ALL ", "(", ") sample_rows");
        boolean dm = rule.getDaDatasourceById().getDatasourceType().equals("DM8");
        for (int i = 0; i < values.length; i++) {
            rows.add("SELECT " + (i+1) + " AS RID, " + values[i] + " AS VAL_TXT" + (dm ? " FROM DUAL" : ""));
        }
        rule.setTableName(rows.toString());
        System.out.println("SELECT 'S_" + key + "',totalCount,errorCount FROM (" + generator.generateSql(rule) + ") result_rows;");
        System.out.println("SELECT 'V_" + key + "',RID FROM (" + generator.generateValidDataSql(rule,100,0) + ") result_rows;");
        System.out.println("SELECT 'E_" + key + "',RID FROM (" + generator.generateErrorSql(rule) + ") result_rows;");
    }
    public static void main(String[] args) {
        var ds = new DaDatasourceDO();
        ds.setDatasourceType(args[0]);
        rule.setDaDatasourceById(ds);
        rule.setRuleColumn("VAL_TXT");
        rule.setConfig(new HashMap<>());
        var checks = new SingleFieldChecks();
        check("DATE", checks.dates(), "'2024-02-29'", "'2025-02-29'", "'1900-02-29'", "'2000-02-29'", "'2024-04-31'", "NULL");
        rule.getConfig().put("format", "YYYY-MM-DD HH:mm:ss");
        check("TIME", checks.dates(), "'2024-02-29 23:59:59'", "'2024-02-29 24:00:00'");
        rule.getConfig().put("ignoreNullValue",true);
        check("REQ", checks.required(), "NULL", "''", "'   '", "'0'", "'X'");
        check("ZERO", checks.required(), "0", "NULL");
        rule.getConfig().put("placeholders",List.of("N/A","未知","A'B"));
        check("BAD", checks.placeholders(), "'N/A'", "'未知'", "'正常'", "'A''B'", "NULL");
        check("UNIQ", checks.unique(), "'A'", "'A'", "'B'", "NULL", "NULL");
        rule.getConfig().put("ignoreNullValue",false);
        rule.setWhereClause("RID > 1");
        check("SCOPE", checks.unique(), "'A'", "'A'", "'B'", "NULL");
        rule.getConfig().put("placeholders",List.of());
        try {
            checks.placeholders().generateSql(rule);
            throw new AssertionError("empty config accepted");
        } catch (IllegalArgumentException expected) { }
    }
}
