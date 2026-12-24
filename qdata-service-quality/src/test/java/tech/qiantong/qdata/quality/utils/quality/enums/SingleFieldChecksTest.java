package tech.qiantong.qdata.quality.utils.quality.enums;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerateFactory;

import static org.junit.jupiter.api.Assertions.*;

class SingleFieldChecksTest {
    private final SingleFieldChecks checks = new SingleFieldChecks();
    private final QualityRuleEntity rule = new QualityRuleEntity();

    SingleFieldChecksTest() {
        DaDatasourceDO ds = new DaDatasourceDO();
        ds.setDatasourceType("MySql");
        rule.setDaDatasourceById(ds);
        rule.setTableName("sample_rows");
        rule.setRuleColumn("VAL_TXT");
        rule.setConfig(new HashMap<>());
    }

    @Test void factoryCanResolveAllFourMigrationKeys() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
                SingleFieldChecks.class, QualitySqlGenerateFactory.class)) {
            QualitySqlGenerateFactory factory = context.getBean(QualitySqlGenerateFactory.class);
            rule.getConfig().put("placeholders", Collections.singletonList("N/A"));
            for (String key : Arrays.asList("DATE_FORMAT_VALIDATION", "REQUIRED_VALIDATION",
                    "PLACEHOLDER_VALIDATION", "SINGLE_UNIQUENESS_VALIDATION")) {
                assertTrue(factory.getGenerator(key).generateSql(rule).contains("errorCount"));
            }
        }
    }

    @Test void invalidParametersAreRejected() {
        rule.getConfig().put("format", "MM/YY");
        assertThrows(IllegalArgumentException.class, () -> checks.dates().generateSql(rule));
        assertThrows(IllegalArgumentException.class, () -> checks.placeholders().generateSql(rule));
        rule.getConfig().put("placeholders", Arrays.asList(" ", "YES"));
        assertThrows(IllegalArgumentException.class, () -> checks.placeholders().generateSql(rule));
        rule.setRuleColumn("A,B");
        assertThrows(IllegalArgumentException.class, () -> checks.unique().generateSql(rule));
        rule.setRuleColumn("A");
        rule.getDaDatasourceById().setDatasourceType("other");
        assertThrows(IllegalArgumentException.class, () -> checks.required().generateSql(rule));
    }

    @Test void duplicateSetRespectsTheSameFilterAsTheReport() {
        rule.setWhereClause("RID > 1");
        String sql = checks.unique().generateSql(rule);
        assertNotEquals(sql.indexOf("RID > 1"), sql.lastIndexOf("RID > 1"));
        assertTrue(sql.contains("VAL_TXT IS NOT NULL"));
    }
}
