package tech.qiantong.qdata.module.dg.service.desensitizeRules;

import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeIntervalDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeRuleDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeWhitelistDO;

import java.time.LocalDate;
import java.time.ZoneId;

/** Asset display masking. Positions are one-based, inclusive Unicode code points. */
public final class DesensitizationPolicy {
    public static final String PREVIEW = "1";
    // 2 and 3 are reserved for query and data service.
    public static final String EXPORT = "4";
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private DesensitizationPolicy() {}

    public static boolean validDefinition(DgDesensitizeRuleDO rule) {
        if (rule == null || !"2".equals(rule.getMaskType()) || !"CUSTOM".equals(rule.getReplaceRule())
                || rule.getApplicationScene() == null || !rule.getApplicationScene().matches("1|4|1,4|4,1")
                || rule.getReplaceContent() == null || rule.getReplaceContent().trim().isEmpty()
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
        return validDefinition(rule) && Boolean.TRUE.equals(rule.getValidFlag())
                && (PREVIEW.equals(scene) || EXPORT.equals(scene))
                && rule.getApplicationScene().contains(scene);
    }

    public static boolean allowsPlaintext(DgDesensitizeWhitelistDO entry, Long categoryId, Long userId, LocalDate today) {
        if (entry == null || entry.getId() == null || userId == null || !Boolean.TRUE.equals(entry.getValidFlag())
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
