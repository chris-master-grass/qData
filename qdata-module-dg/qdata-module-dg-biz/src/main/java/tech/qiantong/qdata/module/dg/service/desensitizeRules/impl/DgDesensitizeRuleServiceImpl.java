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
    @Resource
    private DgDesensitizeRuleMapper dgDesensitizeRuleMapper;

    @Resource
    private DgDesensitizeIntervalMapper dgDesensitizeIntervalMapper;

    @Resource
    private DgDataCategoryMapper dgDataCategoryMapper;


    @Override
    public PageResult<DgDesensitizeRuleDO> getDgDesensitizeRulePage(DgDesensitizeRulePageReqVO pageReqVO) {
        return dgDesensitizeRuleMapper.selectPage(pageReqVO);
    }

    @Override
    public Long createDgDesensitizeRule(DgDesensitizeRuleSaveReqVO request) {
        DgDesensitizeRuleDO record = BeanUtils.toBean(request, DgDesensitizeRuleDO.class);
        record.setId(null);
        validate(record);
        if (dgDesensitizeRuleMapper.selectCount(new LambdaQueryWrapper<DgDesensitizeRuleDO>()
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

        if (record.getIntervalList() != null) {
            for (DgDesensitizeIntervalDO interval : record.getIntervalList()) {
                if (interval != null && interval.getValidFlag() == null) interval.setValidFlag(true);
            }
        }
        if (!DesensitizationPolicy.validDefinition(record)) {
            throw new ServiceException("dg.rule.invalid", "请选择有效场景和自定义掩码，区间从 1 开始且须按顺序、不重叠");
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
    public DgDesensitizeRuleDO getDgDesensitizeRuleByDataCategoryId(Long dataCategoryId) {
        DgDataCategoryDO category = dgDataCategoryMapper.selectById(dataCategoryId);
        if (category == null || !Boolean.TRUE.equals(category.getValidFlag())) return null;
        DgDesensitizeRuleDO rule = dgDesensitizeRuleMapper.selectOne(new LambdaQueryWrapper<DgDesensitizeRuleDO>().eq(DgDesensitizeRuleDO::getDataCategoryId, dataCategoryId));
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

            int successNum = 0;
            int failureNum = 0;
            List<String> successMessages = new ArrayList<>();
            List<String> failureMessages = new ArrayList<>();

            for (DgDesensitizeRuleRespVO respVO : importExcelList) {
                try {
                    DgDesensitizeRuleDO dgDesensitizeRuleDO = BeanUtils.toBean(respVO, DgDesensitizeRuleDO.class);
                    Long dgDesensitizeRuleId = respVO.getId();
                    if (isUpdateSupport) {
                        if (dgDesensitizeRuleId != null) {
                            DgDesensitizeRuleDO existingDgDesensitizeRule = dgDesensitizeRuleMapper.selectById(dgDesensitizeRuleId);
                            if (existingDgDesensitizeRule != null) {
                                dgDesensitizeRuleMapper.updateById(dgDesensitizeRuleDO);
                                successNum++;
                                successMessages.add(MessageUtils.messageWithFallback("dg.import.update.success",
                                        "Data updated successfully, desensitization rule record with ID " + dgDesensitizeRuleId + ".", dgDesensitizeRuleId, "Desensitization Rule"));
                            } else {
                                failureNum++;
                                failureMessages.add(MessageUtils.messageWithFallback("dg.import.update.fail",
                                        "Data update failed, desensitization rule record with ID " + dgDesensitizeRuleId + " does not exist.", dgDesensitizeRuleId, "Desensitization Rule"));
                            }
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dg.import.update.id.missing",
                                    "Data update failed, a record's ID does not exist."));
                        }
                    } else {
                        QueryWrapper<DgDesensitizeRuleDO> queryWrapper = new QueryWrapper<>();
                        queryWrapper.eq("id", dgDesensitizeRuleId);
                        DgDesensitizeRuleDO existingDgDesensitizeRule = dgDesensitizeRuleMapper.selectOne(queryWrapper);
                        if (existingDgDesensitizeRule == null) {
                            dgDesensitizeRuleMapper.insert(dgDesensitizeRuleDO);
                            successNum++;
                            successMessages.add(MessageUtils.messageWithFallback("dg.import.insert.success",
                                    "Data inserted successfully, desensitization rule record with ID " + dgDesensitizeRuleId + ".", dgDesensitizeRuleId, "Desensitization Rule"));
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dg.import.insert.fail",
                                    "Data insertion failed, desensitization rule record with ID " + dgDesensitizeRuleId + " already exists.", dgDesensitizeRuleId, "Desensitization Rule"));
                        }
                    }
                } catch (Exception e) {
                    failureNum++;
                    String errorMsg = MessageUtils.messageWithFallback("dg.import.error.detail",
                "Data import failed, error message: " + e.getMessage(), e.getMessage());
                    failureMessages.add(errorMsg);
                    log.error(errorMsg, e);
                }
            }
            StringBuilder resultMsg = new StringBuilder();
            if (failureNum > 0) {
                String failureDetails = String.join("<br/>", failureMessages);
                resultMsg.append(MessageUtils.messageWithFallback("dg.import.result.fail",
                        "Sorry, import failed! A total of " + failureNum + " records have incorrect format, errors as follows:<br/>" + failureDetails,
                        failureNum, failureDetails));
                throw new ServiceException("dg.error.import.fail", resultMsg.toString(), resultMsg.toString());
            } else {
                resultMsg.append(MessageUtils.messageWithFallback("dg.import.result.success",
                        "Congratulations, all data imported successfully! Total: " + successNum + " records.", successNum));
            }
            return resultMsg.toString();
        }

    @Override
    public Long getCountByCategoryIds(Collection<Long> idList) {
        return baseMapper.selectCount(Wrappers
                .lambdaQuery(DgDesensitizeRuleDO.class)
                .in(DgDesensitizeRuleDO::getDataCategoryId, idList));
    }
}
