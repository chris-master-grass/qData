// JDK 17. Use the qdata-module-dg-biz runtime classpath. No database or credentials needed.
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeIntervalDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeRuleDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeUserRelDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeWhitelistDO;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.DesensitizationPolicy;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

public class Phase3PolicyTest {
    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    private static DgDesensitizeIntervalDO interval(long number, long start, long end) {
        DgDesensitizeIntervalDO interval = new DgDesensitizeIntervalDO();
        interval.setIntervalNo(number);
        interval.setStartNum(start);
        interval.setEndNum(end);
        interval.setValidFlag(true);
        return interval;
    }

    public static void main(String[] args) {
        DgDesensitizeRuleDO rule = new DgDesensitizeRuleDO();
        rule.setValidFlag(true);
        rule.setApplicationScene("1,4");
        rule.setMaskType("2");
        rule.setReplaceRule("CUSTOM");
        rule.setReplaceContent("***");
        rule.setIntervalList(List.of(interval(1, 2, 3), interval(2, 5, 6)));
        check(DesensitizationPolicy.applies(rule, "1"), "preview");
        check(DesensitizationPolicy.applies(rule, "4"), "export");
        check(!DesensitizationPolicy.applies(rule, "3"), "unconfigured scene");
        check(!DesensitizationPolicy.applies(null, "1"), "missing rule");
        check("A***C***F".equals(DesensitizationPolicy.mask("A😀BCDEF", rule)), "Unicode ranges");
        check("***".equals(DesensitizationPolicy.mask("A", rule)), "short input");
        check("A***".equals(DesensitizationPolicy.mask("AB", rule)), "range beyond end");
        rule.setApplicationScene("1");
        check(!DesensitizationPolicy.applies(rule, "4"), "preview only");
        rule.setValidFlag(false);
        check(!DesensitizationPolicy.applies(rule, "1"), "disabled rule");
        rule.setValidFlag(true);
        rule.setIntervalList(List.of(interval(1, 2, 3), interval(2, 3, 4)));
        check(!DesensitizationPolicy.applies(rule, "1"), "overlap");
        rule.setIntervalList(List.of());
        check(!DesensitizationPolicy.applies(rule, "1"), "missing intervals");

        LocalDate today = LocalDate.of(2026, 12, 23);
        Date day = Date.from(today.atStartOfDay(DesensitizationPolicy.ZONE).toInstant());
        DgDesensitizeWhitelistDO entry = new DgDesensitizeWhitelistDO();
        entry.setId(7L);
        entry.setDataCategoryId(4L);
        entry.setEffectiveCategory("1");
        entry.setValidFlag(true);
        entry.setStartTime(day);
        entry.setEndTime(day);
        DgDesensitizeUserRelDO member = new DgDesensitizeUserRelDO();
        member.setDesensitizeId(7L);
        member.setEffectiveCategory("1");
        member.setUserId(1001L);
        member.setValidFlag(true);
        entry.setUserList(List.of(member));
        check(DesensitizationPolicy.allowsPlaintext(entry, 4L, 1001L, today), "inclusive dates");
        check(!DesensitizationPolicy.allowsPlaintext(entry, 4L, 1001L, today.plusDays(1)), "expired");
        check(!DesensitizationPolicy.allowsPlaintext(entry, 4L, 1001L, today.minusDays(1)), "not started");
        check(!DesensitizationPolicy.allowsPlaintext(entry, 4L, 1002L, today), "different user");
        check(!DesensitizationPolicy.allowsPlaintext(entry, 1L, 1001L, today), "different category");
        member.setEffectiveCategory("2");
        check(!DesensitizationPolicy.allowsPlaintext(entry, 4L, 1001L, today), "role ID collision");
        member.setEffectiveCategory("1");
        member.setValidFlag(false);
        check(!DesensitizationPolicy.allowsPlaintext(entry, 4L, 1001L, today), "disabled member");
        System.out.println("Phase 3 masking and whitelist checks passed");
    }
}
