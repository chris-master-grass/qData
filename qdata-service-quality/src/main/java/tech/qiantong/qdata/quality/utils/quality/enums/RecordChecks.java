package tech.qiantong.qdata.quality.utils.quality.enums;

import java.util.*;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.utils.qualityDB.ComponentItem;
import tech.qiantong.qdata.quality.utils.qualityDB.ComponentRegistry;

/** One ordered field selection is shared by statistics and both detail queries. */
@Configuration
public class RecordChecks {
    @Bean("MUTUALLY_EXCLUSIVE") public QualitySqlGenerator exclusive() { return new Check(Kind.EXCLUSIVE); }
    @Bean("EMPTY_RECORD") public QualitySqlGenerator empty() { return new Check(Kind.EMPTY); }
    @Bean("CONDITIONAL_REQUIRED") public QualitySqlGenerator conditional() { return new Check(Kind.CONDITIONAL); }
    @Bean("ORDERED_NUMBERS") public QualitySqlGenerator ordered() { return new Check(Kind.ORDERED); }

    private enum Kind { EXCLUSIVE, EMPTY, CONDITIONAL, ORDERED }
    private static final class Check implements QualitySqlGenerator {
        private final Kind kind;
        private final ComponentRegistry registry = new ComponentRegistry();
        Check(Kind kind) { this.kind = kind; }

        private ComponentItem dialect(QualityRuleEntity rule) {
            String type = rule.getDaDatasourceById().getDatasourceType();
            if (!DbType.MYSQL.getDb().equals(type) && !DbType.DM8.getDb().equals(type))
                throw new IllegalArgumentException("Only MySQL 8 and DM8 are supported");
            return registry.getComponentItem(type);
        }

        private String filter(QualityRuleEntity rule, boolean errors) {
            ComponentItem db = dialect(rule);
            if (rule.getRuleColumn() == null || rule.getConfig() == null)
                throw new IllegalArgumentException("Select business fields");
            String[] cols = rule.getRuleColumn().split(",", -1);
            Set<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (int i=0; i<cols.length; i++) {
                cols[i] = cols[i].trim();
                if (!cols[i].matches("[a-zA-Z_\\p{L}][a-zA-Z0-9_\\p{L}]*") || !seen.add(cols[i]))
                    throw new IllegalArgumentException("Invalid or duplicate field");
            }
            if (cols.length < 2 || cols.length > 64 || kind == Kind.ORDERED && cols.length != 3
                    || kind == Kind.CONDITIONAL && cols.length != 2)
                throw new IllegalArgumentException("Wrong field count for " + kind);
            String valid;
            if (kind == Kind.ORDERED) {
                // Reject text, missing values and loss of precision before comparing numeric values.
                String[] values = Arrays.stream(cols).map(c -> "(CASE WHEN " +
                        db.regex(c, "^[+-]?[0-9]{1,20}([.][0-9]{1,12})?$") +
                        " THEN CAST(" + c + " AS DECIMAL(32,12)) END)").toArray(String[]::new);
                valid = values[0]+" <= "+values[1]+" AND "+values[1]+" <= "+values[2];
            } else if (kind == Kind.CONDITIONAL) {
                Object expected = rule.getConfig().get("whenValue");
                if (!(expected instanceof String) || ((String) expected).trim().isEmpty()
                        || ((String) expected).length()>100 || ((String) expected).contains("\\")
                        || ((String) expected).indexOf(0)>=0) throw new IllegalArgumentException("Invalid condition");
                valid = cols[0]+" IS NULL OR TRIM("+cols[0]+") <> '"+((String) expected).trim().replace("'","''")
                        +"' OR "+db.regex(cols[1], "[^[:space:]]");
            } else {
                String count = Arrays.stream(cols).map(c -> "CASE WHEN "+db.regex(c,"[^[:space:]]")
                        +" THEN 1 ELSE 0 END").collect(Collectors.joining(" + "));
                valid = "("+count+")"+(kind == Kind.EMPTY ? " >= 1" : " <= 1");
            }
            return "CASE WHEN ("+valid+") THEN 1 ELSE 0 END = "+(errors ? 0 : 1);
        }

        @Override public String generateSql(QualityRuleEntity rule) {
            return CommonGenerator.generateSql(rule,filter(rule,true));
        }
        @Override public String generateErrorSql(QualityRuleEntity rule) {
            return CommonGenerator.generateDataSql(rule,filter(rule,true));
        }
        @Override public String generateValidDataSql(QualityRuleEntity rule, int limit, int offset) {
            return dialect(rule).addPagination(CommonGenerator.generateDataSql(rule,filter(rule,false)),limit,offset);
        }
    }
}
