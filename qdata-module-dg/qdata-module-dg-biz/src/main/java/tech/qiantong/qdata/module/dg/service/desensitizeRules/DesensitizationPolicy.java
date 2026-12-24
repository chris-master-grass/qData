package tech.qiantong.qdata.module.dg.service.desensitizeRules;

import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeIntervalDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeRuleDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeWhitelistDO;

import java.time.LocalDate;
import java.time.ZoneId;

/** Asset display masking. Positions are one-based, inclusive Unicode code points. */
public final class DesensitizationPolicy {
    public static final String PREVIEW = "1";
    // Scene 2 remains reserved for query.
    public static final String API = "3";
    public static final String EXPORT = "4";
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private DesensitizationPolicy() {}

    public static boolean validDefinition(DgDesensitizeRuleDO rule) {
        if (rule == null || !"2".equals(rule.getMaskType()) || (rule.getEffectiveFrom() != null && rule.getEffectiveUntil() != null
                && !rule.getEffectiveFrom().before(rule.getEffectiveUntil()))
                || rule.getApplicationScene() == null || !rule.getApplicationScene().matches("[134](,[134]){0,2}")
                || java.util.Arrays.stream(rule.getApplicationScene().split(",")).distinct().count()!=rule.getApplicationScene().split(",").length
                ) return false;
        if ("NULL".equals(rule.getReplaceRule())) return true;
        if (!"CUSTOM".equals(rule.getReplaceRule()) || rule.getReplaceContent() == null || rule.getReplaceContent().trim().isEmpty()
                || rule.getReplaceContent().length() > 512 || rule.getIntervalList() == null
                || rule.getIntervalList().isEmpty()) {
            return false;
        }
        long last = 0;
        long index = 0;
        for (DgDesensitizeIntervalDO interval : rule.getIntervalList()) {
            if (interval == null || !Boolean.TRUE.equals(interval.getValidFlag())
                    || interval.getIntervalNo() == null || interval.getIntervalNo() != ++index
                    || interval.getStartNum() == null || interval.getEndNum() == null
                    || interval.getStartNum() <= last || interval.getEndNum() < interval.getStartNum()) {
                return false;
            }
            last = interval.getEndNum();
        }
        return true;
    }

    public static boolean applies(DgDesensitizeRuleDO rule, String scene) {
        return active(rule, scene, new java.util.Date()) && validDefinition(rule);
    }

    private static boolean active(DgDesensitizeRuleDO rule, String scene, java.util.Date now) {
        return rule != null && Boolean.TRUE.equals(rule.getValidFlag()) && !Boolean.TRUE.equals(rule.getDelFlag())
                && (rule.getEffectiveFrom() == null || !now.before(rule.getEffectiveFrom()))
                && (rule.getEffectiveUntil() == null || now.before(rule.getEffectiveUntil()))
                && rule.getApplicationScene() != null
                && (PREVIEW.equals(scene) || EXPORT.equals(scene) || API.equals(scene))
                && java.util.Arrays.asList(rule.getApplicationScene().split(",")).contains(scene);
    }

    // Pick before validating intervals. A malformed winning rule must never silently fall through.
    public static DgDesensitizeRuleDO winner(java.util.List<DgDesensitizeRuleDO> rules, String scene, java.util.Date now) {
        return rules.stream().filter(rule -> active(rule, scene, now))
                .min(java.util.Comparator.comparingLong((DgDesensitizeRuleDO rule) ->
                        rule.getSortOrder() == null ? 0L : rule.getSortOrder()).reversed()
                        .thenComparing(DgDesensitizeRuleDO::getId)).orElse(null);
    }

    public static boolean allowsPlaintext(DgDesensitizeWhitelistDO entry, Long categoryId, Long userId, LocalDate today) {
        if (entry == null || entry.getId() == null || Boolean.TRUE.equals(entry.getDelFlag()) || userId == null || !Boolean.TRUE.equals(entry.getValidFlag())
                || !categoryId.equals(entry.getDataCategoryId()) || !"1".equals(entry.getEffectiveCategory())
                || entry.getStartTime() == null || entry.getEndTime() == null || entry.getUserList() == null
                || today.isBefore(entry.getStartTime().toInstant().atZone(ZONE).toLocalDate())
                || today.isAfter(entry.getEndTime().toInstant().atZone(ZONE).toLocalDate())) {
            return false;
        }
        return entry.getUserList().stream().anyMatch(u -> u != null && entry.getId().equals(u.getDesensitizeId())
                && "1".equals(u.getEffectiveCategory()) && Boolean.TRUE.equals(u.getValidFlag())
                && userId.equals(u.getUserId()));
    }

    /** Call only after applies(). A value too short for the first interval is fully masked. */
    public static String mask(String value, DgDesensitizeRuleDO rule) {
        if (value == null || "NULL".equals(rule.getReplaceRule())) return null;
        if (value.isEmpty()) return value;
        int length = value.codePointCount(0, value.length());
        int offset = 0;
        int consumed = 0;
        StringBuilder result = new StringBuilder();
        for (DgDesensitizeIntervalDO interval : rule.getIntervalList()) {
            if (interval.getStartNum() > length) break;
            int start = value.offsetByCodePoints(offset, interval.getStartNum().intValue() - 1 - consumed);
            result.append(value, offset, start).append(rule.getReplaceContent());
            consumed = (int) Math.min(length, interval.getEndNum());
            offset = value.offsetByCodePoints(start, consumed - interval.getStartNum().intValue() + 1);
        }
        return consumed == 0 ? rule.getReplaceContent() : result.append(value, offset, value.length()).toString();
    }
}
