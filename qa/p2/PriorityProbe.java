import java.util.*;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.*;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.DesensitizationPolicy;

import tech.qiantong.qdata.module.dg.controller.admin.desensitizeRules.vo.DgDesensitizeRuleRespVO;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.DgDataCategoryDO;
import tech.qiantong.qdata.module.dg.dal.mapper.desensitizeRules.*;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.impl.DgDesensitizeRuleServiceImpl;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class PriorityProbe {
    static void imports() {
        var service = new DgDesensitizeRuleServiceImpl();
        var category = new DgDataCategoryDO();
        category.setValidFlag(true);
        var categories = mock(DgDataCategoryMapper.class);
        var rules = mock(DgDesensitizeRuleMapper.class);
        var intervals = mock(DgDesensitizeIntervalMapper.class);
        when(categories.selectById(51L)).thenReturn(category);
        setField(service,"dgDataCategoryMapper",categories);
        setField(service,"dgDesensitizeRuleMapper",rules);
        setField(service,"dgDesensitizeIntervalMapper",intervals);
        var row=new DgDesensitizeRuleRespVO();
        row.setName("水文站点标识"); row.setValidFlag(true);
        row.setDataCategoryId(51L); row.setApplicationScene("1,4");
        row.setSortOrder(35L); row.setMaskType("2"); row.setReplaceRule("CUSTOM");
        row.setReplaceContent("****"); row.setIntervalRanges("1-2,5-7");
        service.importDgDesensitizeRule(List.of(row),false,"流域运行组");
        verify(intervals,times(2)).insert(any(DgDesensitizeIntervalDO.class));
        row.setReplaceRule("NULL");
        try {
            service.importDgDesensitizeRule(List.of(row),false,"流域运行组");
            throw new AssertionError("compatibility flag ignored");
        } catch(tech.qiantong.qdata.common.exception.ServiceException expected) {}
        setField(service,"multiple",true);
        service.importDgDesensitizeRule(List.of(row),false,"流域运行组");
        verify(rules,times(2)).insert(any(DgDesensitizeRuleDO.class));
        verifyNoMoreInteractions(intervals);
    }

    static DgDesensitizeRuleDO rule(long id,long rank,String scene,String mode) {
        var r=new DgDesensitizeRuleDO();
        r.setId(id); r.setSortOrder(rank); r.setValidFlag(true); r.setApplicationScene(scene);
        r.setMaskType("2"); r.setReplaceRule(mode); r.setReplaceContent("****");
        var interval=new DgDesensitizeIntervalDO();
        interval.setIntervalNo(1L); interval.setValidFlag(true);
        interval.setStartNum(3L); interval.setEndNum(6L);
        r.setIntervalList(List.of(interval));
        return r;
    }
    public static void main(String[] args) {
        imports();
        var preview=rule(91,10,"1,4","CUSTOM");
        var restricted=rule(93,80,"1","NULL");
        var same=rule(95,80,"1","CUSTOM");
        var rules=List.of(same,preview,restricted);
        Date t=new Date(101);
        restricted.setEffectiveFrom(t);
        restricted.setEffectiveUntil(new Date(102));
        assert DesensitizationPolicy.winner(rules,"1",t)==restricted;
        assert DesensitizationPolicy.winner(rules,"1",new Date(100))==same;
        assert DesensitizationPolicy.winner(rules,"1",new Date(102))==same;
        assert DesensitizationPolicy.winner(rules,"4",t)==preview;
        restricted.setValidFlag(false);
        assert DesensitizationPolicy.winner(rules,"1",t)==same;
        same.setValidFlag(false);
        assert DesensitizationPolicy.winner(rules,"1",t)==preview;
        assert DesensitizationPolicy.mask("ABCDEFGH",preview).equals("AB****GH");
        assert DesensitizationPolicy.mask("青溪北闸监测点位",preview).equals("青溪****点位");
        assert DesensitizationPolicy.mask("123",preview).equals("12****");
        assert DesensitizationPolicy.mask("8",preview).equals("****");
        assert DesensitizationPolicy.mask(null,preview)==null;
        assert DesensitizationPolicy.mask("123",restricted)==null;
        preview.setValidFlag(false);
        assert DesensitizationPolicy.winner(rules,"1",t)==null;
        System.out.println("Priority, scene, window, fallback and value checks passed");
    }
}
