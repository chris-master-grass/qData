package tech.qiantong.qdata.quality.utils.quality.enums;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.utils.qualityDB.ComponentItem;
import tech.qiantong.qdata.quality.utils.qualityDB.ComponentRegistry;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Single-column checks share one predicate for reports and both detail views. */
@Configuration
public class SingleFieldChecks {
    private static final String DAY = "((0[13578]|1[02])-(0[1-9]|[12][0-9]|3[01])"
            + "|(0[469]|11)-(0[1-9]|[12][0-9]|30)|02-(0[1-9]|1[0-9]|2[0-8]))";
    private static final String MULTIPLE_OF_FOUR = "(0[48]|[2468][048]|[13579][26])";
    private static final String LEAP = "([0-9]{2}" + MULTIPLE_OF_FOUR + "|" + MULTIPLE_OF_FOUR + "00)";
    private static final String DATE = "([0-9]{4}-" + DAY + "|" + LEAP + "-02-29)";
    private static final String TIME = " ([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]";

    @Bean("DATE_FORMAT_VALIDATION")
    public QualitySqlGenerator dates() {
        return new Check((rule, dialect, column) -> {
            Object format = rule.getConfig().getOrDefault("format", "YYYY-MM-DD");
            boolean time = "YYYY-MM-DD HH:mm:ss".equals(format);
            if (!time && !"YYYY-MM-DD".equals(format)) throw new IllegalArgumentException("Unsupported date format");
            return "LENGTH(" + column + ")=" + (time ? 19 : 10)
                    + " AND SUBSTR(" + column + ",1,4)<>'0000' AND "
                    + dialect.regex(column, "^" + DATE + (time ? TIME : "") + "$");
        });
    }

    @Bean("REQUIRED_VALIDATION")
    public QualitySqlGenerator required() {
        return new Check((rule, dialect, column) -> dialect.regex(column, "[^[:space:]]"), true);
    }

    @Bean("PLACEHOLDER_VALIDATION")
    public QualitySqlGenerator placeholders() {
        return new Check((rule, dialect, column) -> {
            Object values = rule.getConfig().get("placeholders");
            if (!(values instanceof Collection) || ((Collection<?>) values).isEmpty()
                    || ((Collection<?>) values).size() > 100) throw new IllegalArgumentException("Expected 1-100 placeholders");
            Set<String> literals = new LinkedHashSet<>();
            for (Object value : (Collection<?>) values) {
                if (!(value instanceof String)) throw new IllegalArgumentException("Expected text placeholder");
                String text = ((String) value).trim();
                if (text.isEmpty() || text.length() > 100 || text.contains("\\") || text.indexOf(0) >= 0) {
                    throw new IllegalArgumentException("Invalid placeholder");
                }
                literals.add("'" + text.replace("'", "''") + "'");
            }
            return "TRIM(" + column + ") NOT IN (" + String.join(",", literals) + ")";
        });
    }

    @Bean("SINGLE_UNIQUENESS_VALIDATION")
    public QualitySqlGenerator unique() {
        return new Check((rule, dialect, column) -> {
            // Apply the very same preconditions inside the duplicate set. Exclude SQL NULL
            // from the subquery so NOT IN remains defined for every non-null row.
            String rows = CommonGenerator.generateDataSql(rule, column + " IS NOT NULL");
            return column + " NOT IN (SELECT " + column + " FROM (" + rows
                    + ") checked_rows GROUP BY " + column + " HAVING COUNT(*) > 1)";
        });
    }

    private interface Predicate {
        String valid(QualityRuleEntity rule, ComponentItem dialect, String column);
    }

    private static final class Check implements QualitySqlGenerator {
        private final Predicate predicate;
        private final boolean required;
        private final ComponentRegistry registry = new ComponentRegistry();

        Check(Predicate predicate) { this(predicate, false); }

        Check(Predicate predicate, boolean required) {
            this.predicate = predicate;
            this.required = required;
        }

        private ComponentItem dialect(QualityRuleEntity rule) {
            String type = rule.getDaDatasourceById().getDatasourceType();
            if (!DbType.MYSQL.getDb().equals(type) && !DbType.DM8.getDb().equals(type)) {
                throw new IllegalArgumentException("This check supports MySQL 8 and DM8");
            }
            return registry.getComponentItem(type);
        }

        private String filter(QualityRuleEntity rule, boolean errors) {
            String column = rule.getRuleColumn();
            if (column == null || !column.matches("[\\p{L}_][\\p{L}0-9_]*") || rule.getConfig() == null) {
                throw new IllegalArgumentException("Expected one column and a rule configuration");
            }
            ComponentItem db = dialect(rule);
            boolean allowNull = !required && db.ignoreNullValue(rule);
            // DM may return UNKNOWN for a regex against an empty string.
            return "CASE WHEN " + column + " IS NULL THEN " + (allowNull ? 1 : 0)
                    + " WHEN " + predicate.valid(rule, db, column) + " THEN 1 ELSE 0 END = " + (errors ? 0 : 1);
        }

        @Override public String generateSql(QualityRuleEntity rule) {
            return CommonGenerator.generateSql(rule, filter(rule, true));
        }

        @Override public String generateErrorSql(QualityRuleEntity rule) {
            return CommonGenerator.generateDataSql(rule, filter(rule, true));
        }

        @Override public String generateValidDataSql(QualityRuleEntity rule, int limit, int offset) {
            return dialect(rule).addPagination(CommonGenerator.generateDataSql(rule, filter(rule, false)), limit, offset);
        }
    }
}
