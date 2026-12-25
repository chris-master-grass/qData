package tech.qiantong.qdata.quality.utils.quality.enums;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.utils.qualityDB.ComponentRegistry;
import tech.qiantong.qdata.quality.utils.qualityDB.ComponentItem;

/** Legacy reference views and explicit key mappings on the task connection. */
@Configuration
public class ReferenceChecks {
    @Bean("MEDIAN_DISTANCE") public QualitySqlGenerator median() { return new Check(Kind.MEDIAN); }
    @Bean("ACTIVE_REFERENCE") public QualitySqlGenerator master() { return new Check(Kind.MASTER); }
    @Bean("DAILY_RECONCILE") public QualitySqlGenerator daily() { return new Check(Kind.DAILY); }
    @Bean("PARENT_EXISTS") public QualitySqlGenerator parent() { return new Check(Kind.PARENT); }

    private enum Kind { MEDIAN, MASTER, DAILY, PARENT }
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
        private String threshold(QualityRuleEntity rule) {
            String value=String.valueOf(rule.getConfig().get("threshold"));
            if(!value.matches("[0-9]{1,12}([.][0-9]{1,8})?")) throw new IllegalArgumentException("Invalid tolerance");
            return new BigDecimal(value).toPlainString();
        }
        private String number(ComponentItem db,String col) {
            return "(CASE WHEN "+db.regex(col,"^[+-]?[0-9]{1,20}([.][0-9]{1,12})?$")+
                    " THEN CAST("+col+" AS DECIMAL(32,12)) END)";
        }
        private String identifier(Object name) {
            if (!(name instanceof String) || !name.toString().matches("[a-zA-Z_\\p{L}][a-zA-Z0-9_\\p{L}]{0,127}"))
                throw new IllegalArgumentException("Invalid reference identifier");
            return name.toString();
        }

        // Count eligible peers before comparing. A duplicate must never multiply an input row.
        private String reference(QualityRuleEntity rule, ComponentItem db, String[] fields) {
            Map<String,Object> options=rule.getConfig();
            String table=identifier(options.get("referenceTable"));
            int count=fields.length-(kind==Kind.DAILY?1:0);
            String[] keys=String.valueOf(options.getOrDefault("referenceKeys","")).split(",",-1);
            if (count<1 || keys.length!=count) throw new IllegalArgumentException("Incomplete reference keys");
            Set<String> used=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            StringJoiner join=new StringJoiner(" AND "), missing=new StringJoiner(" OR ");
            for(int i=0;i<count;i++) {
                if(!used.add(identifier(keys[i]))) throw new IllegalArgumentException("Duplicate reference key");
                join.add("peer_data."+keys[i]+"="+fields[i]);
                missing.add(fields[i]+" IS NULL");
            }
            if(options.containsKey("activeColumn") || options.containsKey("activeValue")) {
                String active=identifier(options.get("activeColumn"));
                Object value=options.get("activeValue");
                if(!(value instanceof String) || !value.toString().matches("[\\p{L}0-9_ .-]{1,64}"))
                    throw new IllegalArgumentException("Invalid active value");
                join.add("peer_data."+active+"='"+value+"'");
            }
            String absent=String.valueOf(options.getOrDefault("onMissing","ERROR"));
            String duplicates=String.valueOf(options.getOrDefault("onDuplicate","ERROR"));
            if(!Arrays.asList("ERROR","IGNORE").contains(absent) || !Arrays.asList("ERROR","ANY").contains(duplicates))
                throw new IllegalArgumentException("Invalid reference policy");
            String peer=" FROM "+table+" peer_data WHERE "+join;
            String result="WHEN "+missing+" THEN '"+(kind==Kind.PARENT && Boolean.TRUE.equals(options.get("allowNull"))?
                    "OK":"MISSING_KEY")+"' WHEN NOT EXISTS (SELECT 1"+peer+") THEN '"+
                    ("IGNORE".equals(absent)?"OK":"NO_COUNTERPART")+"' ";
            if("ERROR".equals(duplicates)) result+="WHEN (SELECT COUNT(*)"+peer+")>1 THEN 'DUPLICATE_COUNTERPART' ";
            if(kind==Kind.DAILY) {
                String source=fields[count], target="peer_data."+identifier(options.get("referenceValue"));
                String comparison=String.valueOf(options.getOrDefault("comparison","NUMBER"));
                if("NUMBER".equals(comparison)) {
                    source=number(db,source);
                    target=number(db,target);
                } else if(!"EXACT".equals(comparison)) throw new IllegalArgumentException("Invalid comparison");
                String same="NUMBER".equals(comparison)?"ABS("+source+"-"+target+")<="+threshold(rule):source+"="+target;
                result+="WHEN "+source+" IS NULL OR NOT EXISTS (SELECT 1"+peer+" AND "+target+" IS NOT NULL) THEN 'INVALID_VALUE' "+
                        "WHEN NOT EXISTS (SELECT 1"+peer+" AND "+same+") THEN 'MISMATCH' ";
            }
            return result;
        }

        private String query(QualityRuleEntity rule) {
            ComponentItem db=dialect(rule);
            if(rule.getConfig()==null || rule.getRuleColumn()==null) throw new IllegalArgumentException("Missing rule configuration");
            String[] fields=rule.getRuleColumn().split(",",-1);
            boolean configured=kind!=Kind.MEDIAN && rule.getConfig().containsKey("referenceTable");
            if(configured ? fields.length>(kind==Kind.DAILY?9:8) : fields.length!=(kind==Kind.DAILY?3:1)) throw new IllegalArgumentException("Wrong field count");
            Set<String> seen=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for(int i=0;i<fields.length;i++) {
                String field=fields[i].trim();
                if(!field.matches("[a-zA-Z_\\p{L}][a-zA-Z0-9_\\p{L}]*") || !seen.add(field))
                    throw new IllegalArgumentException("Invalid or duplicate field");
                fields[i]="src."+field;
            }
            String input="("+CommonGenerator.generateDataSql(rule,"1=1")+") src";
            String key=fields[0], join="", reason;
            if(kind==Kind.MEDIAN) {
                String value=number(db,key);
                String values="SELECT "+value+" AS val FROM "+input;
                join=" CROSS JOIN (SELECT AVG(val) AS center_val FROM (SELECT val, ROW_NUMBER() OVER(ORDER BY val) AS rn, "+
                        "COUNT(*) OVER() AS cnt FROM ("+values+") nums WHERE val IS NOT NULL) ranks "+
                        "WHERE 2*rn BETWEEN cnt AND cnt+2) med";
                reason="WHEN "+value+" IS NULL THEN 'INVALID_VALUE' WHEN ABS("+value+"-med.center_val)>"+
                        threshold(rule)+" THEN 'OUTLIER'";
            } else if(configured) {
                reason=reference(rule, db, fields);
            } else if(kind==Kind.DAILY) {
                String value=number(db,fields[2]);
                join=" LEFT JOIN (SELECT station_code,stat_date,MAX(avg_level) AS ref_level,COUNT(*) AS matches_n "+
                        "FROM dq_water_daily GROUP BY station_code,stat_date) peer_data ON peer_data.station_code="+key+
                        " AND peer_data.stat_date="+fields[1];
                reason="WHEN peer_data.matches_n IS NULL THEN 'NO_COUNTERPART' WHEN peer_data.matches_n<>1 THEN 'DUPLICATE_COUNTERPART' "+
                        "WHEN "+value+" IS NULL OR peer_data.ref_level IS NULL THEN 'INVALID_VALUE' WHEN ABS("+value+
                        "-peer_data.ref_level)>"+threshold(rule)+" THEN 'MISMATCH'";
            } else {
                boolean optional=kind==Kind.PARENT && Boolean.TRUE.equals(rule.getConfig().get("allowNull"));
                reason="WHEN "+key+" IS NULL THEN '"+(optional?"OK":"MISSING_KEY")+"' WHEN NOT EXISTS "+
                        "(SELECT 1 FROM dq_station_registry peer_data WHERE peer_data.station_code="+key+
                        (kind==Kind.MASTER?" AND peer_data.active_flag='1'":"")+") THEN 'INVALID_REFERENCE'";
            }
            return "SELECT src.*, CASE "+reason+" ELSE 'OK' END AS DQ_REASON FROM "+input+join;
        }
        @Override
        public String errorReason(java.sql.ResultSet row) throws java.sql.SQLException {
            return row.getString("DQ_REASON");
        }

        public String generateSql(QualityRuleEntity rule) {
            return "SELECT COUNT(*) AS totalCount, COUNT(CASE WHEN DQ_REASON<>'OK' THEN 1 END) AS errorCount FROM ("+query(rule)+") checked_rows";
        }
        public String generateErrorSql(QualityRuleEntity rule) {
            return "SELECT * FROM ("+query(rule)+") checked_rows WHERE DQ_REASON<>'OK'";
        }
        public String generateValidDataSql(QualityRuleEntity rule,int limit,int offset) {
            return dialect(rule).addPagination("SELECT * FROM ("+query(rule)+") checked_rows WHERE DQ_REASON='OK'",limit,offset);
        }
    }
}
