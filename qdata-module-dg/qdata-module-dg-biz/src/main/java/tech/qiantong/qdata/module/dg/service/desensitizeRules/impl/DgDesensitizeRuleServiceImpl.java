/*
 * Copyright © 2025-present Jiangsu Qiantong Technology Co., Ltd.
 *
 * This file is part of qData Data Middle Platform (Open Source Edition).
 *
 * qData is licensed under Apache License 2.0 with additional qData terms.
 * You may use qData for commercial purposes, but you may not remove, hide,
 * modify, or replace the qData logo, copyright notices, license notices,
 * or attribution information without a separate commercial license.
 *
 * White-label use, OEM distribution, rebranding, or presenting qData as
 * another product requires separate commercial authorization from
 * Jiangsu Qiantong Technology Co., Ltd.
 *
 * Business License: https://community.qdata.tech/business/policy.html
 * See the LICENSE file in the project root for full license information.
 */

package tech.qiantong.qdata.module.dg.service.desensitizeRules.impl;

import tech.qiantong.qdata.module.dg.service.desensitizeRules.DesensitizationPolicy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.extern.slf4j.Slf4j;
import javax.annotation.Resource;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.module.dg.controller.admin.desensitizeRules.vo.DgDesensitizeRulePageReqVO;
import tech.qiantong.qdata.module.dg.controller.admin.desensitizeRules.vo.DgDesensitizeRuleRespVO;
import tech.qiantong.qdata.module.dg.controller.admin.desensitizeRules.vo.DgDesensitizeRuleSaveReqVO;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.DgDataCategoryDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeIntervalDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.DgDesensitizeRuleDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeUserRelDO;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategoryCat.DgDataCategoryCatMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.desensitizeRules.DgDesensitizeIntervalMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.desensitizeRules.DgDesensitizeRuleMapper;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.IDgDesensitizeRuleService;
/**
 * Desensitization Rule Service - Business Layer Processing
 *
 * @author qdata
 * @date 2026-04-10
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class DgDesensitizeRuleServiceImpl  extends ServiceImpl<DgDesensitizeRuleMapper,DgDesensitizeRuleDO> implements IDgDesensitizeRuleService {
    @org.springframework.beans.factory.annotation.Value("${qdata.mask.multiple:false}")
    private boolean multiple;

    @Resource
    private DgDesensitizeRuleMapper dgDesensitizeRuleMapper;

    @Resource
    private DgDesensitizeIntervalMapper dgDesensitizeIntervalMapper;

    @Resource
    private DgDataCategoryMapper dgDataCategoryMapper;


    @Override
    public PageResult<DgDesensitizeRuleDO> getDgDesensitizeRulePage(DgDesensitizeRulePageReqVO pageReqVO) {
        PageResult<DgDesensitizeRuleDO> page = dgDesensitizeRuleMapper.selectPage(pageReqVO);
        if (!page.getRows().isEmpty() && java.util.Objects.equals(pageReqVO.getPageSize(), tech.qiantong.qdata.common.core.page.PageParam.PAGE_SIZE_NONE)) {
            List<Long> ids = page.getRows().stream().map(DgDesensitizeRuleDO::getId).collect(Collectors.toList());
            Map<Long,List<DgDesensitizeIntervalDO>> intervals = dgDesensitizeIntervalMapper.selectList(
                    Wrappers.lambdaQuery(DgDesensitizeIntervalDO.class)
                            .in(DgDesensitizeIntervalDO::getDesensitizeRuleId, ids)
                            .orderByAsc(DgDesensitizeIntervalDO::getIntervalNo)).stream()
                    .collect(Collectors.groupingBy(DgDesensitizeIntervalDO::getDesensitizeRuleId));
            page.getRows().forEach(row -> row.setIntervalList(intervals.get(row.getId())));
        }
        return page;
    }

    @Override
    public Long createDgDesensitizeRule(DgDesensitizeRuleSaveReqVO request) {
        DgDesensitizeRuleDO record = BeanUtils.toBean(request, DgDesensitizeRuleDO.class);
        record.setId(null);
        validate(record);
        if (!multiple && dgDesensitizeRuleMapper.selectCount(new LambdaQueryWrapper<DgDesensitizeRuleDO>()
                .eq(DgDesensitizeRuleDO::getDataCategoryId, record.getDataCategoryId())) > 0) {
            throw new ServiceException("dg.error.duplicate.category", "该分类已存在配置");
        }
        dgDesensitizeRuleMapper.insert(record);
        saveIntervalList(record);
        return record.getId();
    }

    @Override
    public int updateDgDesensitizeRule(DgDesensitizeRuleSaveReqVO request) {
        DgDesensitizeRuleDO old = request.getId() == null ? null : getDgDesensitizeRuleById(request.getId());
        if (old == null || request.getValidFlag() == null) {
            throw new ServiceException("dg.policy.invalid", "配置不存在或缺少启用状态");
        }
        // The list switch only sends id and validFlag. Never merge other fields on that path.
        if (request.getDataCategoryId() == null && request.getIntervalList() == null && request.getName() == null) {
            if (request.getValidFlag()) validate(old);
            DgDesensitizeRuleDO status = new DgDesensitizeRuleDO();
            status.setId(old.getId());
            status.setValidFlag(request.getValidFlag());
            return dgDesensitizeRuleMapper.updateById(status);
        }
        if (!old.getDataCategoryId().equals(request.getDataCategoryId())) {
            throw new ServiceException("dg.policy.category", "不允许切换数据分类");
        }
        DgDesensitizeRuleDO record = BeanUtils.toBean(request, DgDesensitizeRuleDO.class);
        validate(record);
        int updated = dgDesensitizeRuleMapper.updateById(record);
        if (updated == 1 && (record.getEffectiveFrom() == null || record.getEffectiveUntil() == null)) {
            dgDesensitizeRuleMapper.update(null, Wrappers.lambdaUpdate(DgDesensitizeRuleDO.class)
                    .eq(DgDesensitizeRuleDO::getId, record.getId())
                    .set(record.getEffectiveFrom() == null, DgDesensitizeRuleDO::getEffectiveFrom, null)
                    .set(record.getEffectiveUntil() == null, DgDesensitizeRuleDO::getEffectiveUntil, null));
        }
        if (updated == 1) {
            dgDesensitizeIntervalMapper.delete(new LambdaQueryWrapper<DgDesensitizeIntervalDO>()
                    .eq(DgDesensitizeIntervalDO::getDesensitizeRuleId, record.getId()));
            saveIntervalList(record);
        }
        return updated;
    }

    private void validate(DgDesensitizeRuleDO record) {
        DgDataCategoryDO category = record.getDataCategoryId() == null ? null
                : dgDataCategoryMapper.selectById(record.getDataCategoryId());
        if (category == null || !Boolean.TRUE.equals(category.getValidFlag())
                || StringUtils.isBlank(record.getName()) || record.getValidFlag() == null) {
            throw new ServiceException("dg.policy.invalid", "请填写名称、有效分类及启用状态");
        }

        if (!multiple && ("NULL".equals(record.getReplaceRule()) || record.getEffectiveFrom() != null
                || record.getEffectiveUntil() != null)) {
            throw new ServiceException("dg.policy.upgrade", "请在完成规则升级后设置置空或有效期");
        }
        if (record.getSortOrder() == null) record.setSortOrder(0L);
        if (record.getSortOrder() < 0 || record.getSortOrder() > 2147483647L)
            throw new ServiceException("dg.policy.priority", "权重超出范围");
        if ("NULL".equals(record.getReplaceRule())) {
            record.setIntervalList(java.util.Collections.emptyList());
            record.setReplaceContent("");
        }
        if (record.getIntervalList() != null) {
            for (DgDesensitizeIntervalDO interval : record.getIntervalList()) {
                if (interval != null && interval.getValidFlag() == null) interval.setValidFlag(true);
            }
        }
        if (!DesensitizationPolicy.validDefinition(record)) {
            throw new ServiceException("dg.rule.invalid", "请检查场景、有效期和替换区间，结束时间须晚于开始时间");
        }
    }

    private void saveIntervalList(DgDesensitizeRuleDO record) {
        for (DgDesensitizeIntervalDO interval : record.getIntervalList()) {
            DgDesensitizeIntervalDO item = new DgDesensitizeIntervalDO();
            item.setDesensitizeRuleId(record.getId());
            item.setIntervalNo(interval.getIntervalNo());
            item.setStartNum(interval.getStartNum());
            item.setEndNum(interval.getEndNum());
            item.setValidFlag(true);
            dgDesensitizeIntervalMapper.insert(item);
        }
    }

    @Override
    public int removeDgDesensitizeRule(Collection<Long> idList) {
        if (idList == null || idList.isEmpty() || dgDesensitizeRuleMapper.selectCount(
                new LambdaQueryWrapper<DgDesensitizeRuleDO>().in(DgDesensitizeRuleDO::getId, idList)
                        .eq(DgDesensitizeRuleDO::getValidFlag, true)) > 0) {
            throw new ServiceException("dg.policy.remove", "请先选择并停用配置，再执行删除");
        }
        // Batch delete desensitization rules and interval data
        dgDesensitizeIntervalMapper.delete(
                Wrappers.lambdaQuery(DgDesensitizeIntervalDO.class)
                        .in(DgDesensitizeIntervalDO::getDesensitizeRuleId, idList)
        );
        //dgDesensitizeIntervalMapper.delete(new QueryWrapper<DgDesensitizeIntervalDO>().in("desensitize_id", idList));
        return dgDesensitizeRuleMapper.deleteBatchIds(idList);
    }
    @Override
    public DgDesensitizeRuleDO getDgDesensitizeRuleById(Long id) {
        DgDesensitizeRuleDO rule = dgDesensitizeRuleMapper.selectById(id);
        if (rule == null) return null;
        // Convert the category ID in the rule to category name
        if(rule.getDataCategoryId() != null){
            DgDataCategoryDO dgDataCategoryDO = dgDataCategoryMapper.selectById(rule.getDataCategoryId());
            if(dgDataCategoryDO!=null) {
                rule.setDataCategoryName(dgDataCategoryDO.getName());
            }
        }
        // Query interval list by desensitization rule ID and store in DgDesensitizeRuleDO
        rule.setIntervalList(dgDesensitizeIntervalMapper.selectList(new LambdaQueryWrapper<DgDesensitizeIntervalDO>().eq(DgDesensitizeIntervalDO::getDesensitizeRuleId, id)
                    .orderByAsc(DgDesensitizeIntervalDO::getIntervalNo)));
        return rule;
    }

    @Override
    public DgDesensitizeRuleDO resolveRule(Long dataCategoryId, String scene) {
        DgDataCategoryDO category = dgDataCategoryMapper.selectById(dataCategoryId);
        if (category == null || !Boolean.TRUE.equals(category.getValidFlag())) return null;
        DgDesensitizeRuleDO rule = DesensitizationPolicy.winner(dgDesensitizeRuleMapper.selectList(
                Wrappers.lambdaQuery(DgDesensitizeRuleDO.class)
                    .eq(DgDesensitizeRuleDO::getDataCategoryId, dataCategoryId)
                    .eq(DgDesensitizeRuleDO::getValidFlag, true)), scene, new java.util.Date());
        if(rule!=null){
            rule.setIntervalList(dgDesensitizeIntervalMapper.selectList(new LambdaQueryWrapper<DgDesensitizeIntervalDO>().eq(DgDesensitizeIntervalDO::getDesensitizeRuleId, rule.getId())
                    .orderByAsc(DgDesensitizeIntervalDO::getIntervalNo)));
        }
        return rule;
    }

    @Override
    public List<DgDesensitizeRuleDO> getDgDesensitizeRuleList() {
        return dgDesensitizeRuleMapper.selectList();
    }

    @Override
    public Map<Long, DgDesensitizeRuleDO> getDgDesensitizeRuleMap() {
        List<DgDesensitizeRuleDO> dgDesensitizeRuleList = dgDesensitizeRuleMapper.selectList();
        return dgDesensitizeRuleList.stream()
                .collect(Collectors.toMap(
                        DgDesensitizeRuleDO::getId,
                        dgDesensitizeRuleDO -> dgDesensitizeRuleDO,
                        // Keep existing values
                        (existing, replacement) -> existing
                ));
    }


        /**
         * Import desensitize rule data
         *
         * @param importExcelList Desensitize rule data list
         * @param isUpdateSupport Whether to update support, if already exists, update the data
         * @param operName        Operator user
         * @return Result
         */
        @Override
        public String importDgDesensitizeRule(List<DgDesensitizeRuleRespVO> importExcelList, boolean isUpdateSupport, String operName) {
            if (StringUtils.isNull(importExcelList) || importExcelList.size() == 0) {
                throw new ServiceException("dg.error.import.empty", "Imported data cannot be empty!");
            }

            for (DgDesensitizeRuleRespVO item : importExcelList) {
                DgDesensitizeRuleSaveReqVO request = BeanUtils.toBean(item, DgDesensitizeRuleSaveReqVO.class);
                if ("CUSTOM".equals(request.getReplaceRule()) && StringUtils.isNotBlank(item.getIntervalRanges())) {
                    List<DgDesensitizeIntervalDO> ranges = new ArrayList<>();
                    for (String segment : item.getIntervalRanges().split(",", -1)) {
                        if (!segment.trim().matches("[0-9]{1,9}-[0-9]{1,9}"))
                            throw new ServiceException("dg.rule.interval", "区间格式应为 3-6 或 1-2,5-7");
                        String[] bounds = segment.trim().split("-");
                        DgDesensitizeIntervalDO range = new DgDesensitizeIntervalDO();
                        range.setIntervalNo(1L + ranges.size());
                        range.setStartNum(Long.valueOf(bounds[0]));
                        range.setEndNum(Long.valueOf(bounds[1]));
                        ranges.add(range);
                    }
                    request.setIntervalList(ranges);
                }
                request.setUpdateBy(operName);
                if (isUpdateSupport && item.getId() != null) {
                    if (updateDgDesensitizeRule(request) != 1) throw new ServiceException("dg.policy.invalid", "导入更新失败");
                } else {
                    request.setCreateBy(operName);
                    createDgDesensitizeRule(request);
                }
            }
            return "已导入 " + importExcelList.size() + " 条规则";
        }

    @Override
    public Long getCountByCategoryIds(Collection<Long> idList) {
        return baseMapper.selectCount(Wrappers
                .lambdaQuery(DgDesensitizeRuleDO.class)
                .in(DgDesensitizeRuleDO::getDataCategoryId, idList));
    }
}
