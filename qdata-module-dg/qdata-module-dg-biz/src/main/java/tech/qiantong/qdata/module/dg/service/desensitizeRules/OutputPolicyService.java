package tech.qiantong.qdata.module.dg.service.desensitizeRules;

import java.time.LocalDate;
import java.util.*;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.DgDataCategoryDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataLevel.DgDataLevelDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeRuleDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeWhitelistDO;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.dataLevel.DgDataLevelMapper;
import tech.qiantong.qdata.module.dg.service.whitelist.IDgDesensitizeWhitelistService;

/** Resolve once. The returned function contains no database calls and does not mutate source rows. */
@Service
public class OutputPolicyService {
    private final DgDataCategoryMapper categories;
    private final DgDataLevelMapper levels;
    private final IDgDesensitizeRuleService rules;
    private final IDgDesensitizeWhitelistService exemptions;
    public OutputPolicyService(DgDataCategoryMapper categories, DgDataLevelMapper levels,
            IDgDesensitizeRuleService rules, IDgDesensitizeWhitelistService exemptions) {
        this.categories=categories;
        this.levels=levels;
        this.rules=rules;
        this.exemptions=exemptions;
    }

    @Transactional(readOnly=true)
    public UnaryOperator<Map<String,Object>> resolve(Long client, Long user, String scene,
            Set<String> columns, Map<String,Long> sensitive) {
        if ((client==null)==(user==null) || (client==null?user:client)<=0 ||
                !Arrays.asList("1","3","4").contains(scene) || client!=null && !"3".equals(scene) ||
                columns==null || columns.isEmpty() || sensitive==null || !columns.containsAll(sensitive.keySet())) return null;
        Set<String> expected=new LinkedHashSet<>(columns);
        Map<Long,DgDesensitizeRuleDO> decisions=new HashMap<>();
        for(Long id:new HashSet<>(sensitive.values())) {
            if (id==null) return null;
            DgDataCategoryDO c=categories.selectById(id);
            if(c==null || !Boolean.TRUE.equals(c.getValidFlag()) || c.getDataLevelId()==null) return null;
            DgDataLevelDO level=levels.selectById(c.getDataLevelId());
            if(level==null || !Boolean.TRUE.equals(level.getValidFlag()) || level.getShortName()==null ||
                    !level.getShortName().matches("L[1-4]")) return null;
            DgDesensitizeRuleDO rule=rules.resolveRule(id,scene);
            if(!DesensitizationPolicy.applies(rule,scene) || !id.equals(rule.getDataCategoryId())) return null;
            if("1".equals(scene) && user!=null) {
                DgDesensitizeWhitelistDO entry=exemptions.getDgDesensitizeWhitelistByCategoryId(id);
                if(entry!=null && Boolean.TRUE.equals(entry.getPreviewApproved()) &&
                        DesensitizationPolicy.allowsPlaintext(entry,id,user,LocalDate.now(DesensitizationPolicy.ZONE))) continue;
            }
            decisions.put(id,rule);
        }
        Map<String,DgDesensitizeRuleDO> masks=new LinkedHashMap<>();
        sensitive.forEach((field,id)->{ if(decisions.containsKey(id)) masks.put(field,decisions.get(id)); });
        return input -> {
            if(input==null || !expected.equals(input.keySet())) return null;
            Map<String,Object> output=new LinkedHashMap<>(input);
            masks.forEach((field,rule)-> {
                Object value=input.get(field);
                output.put(field,value==null ? null : DesensitizationPolicy.mask(value.toString(),rule));
            });
            return output;
        };
    }
}
