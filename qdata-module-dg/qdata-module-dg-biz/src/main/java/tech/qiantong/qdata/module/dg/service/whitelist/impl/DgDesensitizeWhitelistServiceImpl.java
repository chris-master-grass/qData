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

package tech.qiantong.qdata.module.dg.service.whitelist.impl;

import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.DgDataCategoryDO;
import java.util.*;
import java.util.stream.Collectors;

import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import javax.annotation.Resource;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.module.dg.controller.admin.whitelist.vo.DgDesensitizeWhitelistPageReqVO;
import tech.qiantong.qdata.module.dg.controller.admin.whitelist.vo.DgDesensitizeWhitelistRespVO;
import tech.qiantong.qdata.module.dg.controller.admin.whitelist.vo.DgDesensitizeWhitelistSaveReqVO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeUserRelDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeWhitelistDO;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.whitelist.DgDesensitizeUserRelMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.whitelist.DgDesensitizeWhitelistMapper;
import tech.qiantong.qdata.module.dg.service.whitelist.IDgDesensitizeWhitelistService;
/**
 * Desensitize Whitelist Service Business Layer Processing
 *
 * @author qdata
 * @date 2026-04-09
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class DgDesensitizeWhitelistServiceImpl  extends ServiceImpl<DgDesensitizeWhitelistMapper,DgDesensitizeWhitelistDO> implements IDgDesensitizeWhitelistService {
    @Resource
    private DgDesensitizeWhitelistMapper dgDesensitizeWhitelistMapper;

    @Resource
    private DgDesensitizeUserRelMapper dgDesensitizeUserRelMapper;

    @Resource
    private DgDataCategoryMapper dgDataCategoryMapper;

    @Override
    public PageResult<DgDesensitizeWhitelistDO> getDgDesensitizeWhitelistPage(DgDesensitizeWhitelistPageReqVO pageReqVO) {
        PageResult<DgDesensitizeWhitelistDO> pageResult = dgDesensitizeWhitelistMapper.selectPage(pageReqVO);
        // Query user collection by desensitize whitelist ID and store in DgDesensitizeWhitelistDO
        pageResult.getRows().forEach(item -> {
            item.setUserList(dgDesensitizeUserRelMapper.selectList(new LambdaQueryWrapper<DgDesensitizeUserRelDO>().eq(DgDesensitizeUserRelDO::getDesensitizeId, item.getId())));
        });
        return pageResult;
    }

    @Override
    public Long createDgDesensitizeWhitelist(DgDesensitizeWhitelistSaveReqVO request) {
        DgDesensitizeWhitelistDO record = BeanUtils.toBean(request, DgDesensitizeWhitelistDO.class);
        record.setId(null);
        validate(record);
        if (dgDesensitizeWhitelistMapper.selectCount(new LambdaQueryWrapper<DgDesensitizeWhitelistDO>()
                .eq(DgDesensitizeWhitelistDO::getDataCategoryId, record.getDataCategoryId())) > 0) {
            throw new ServiceException("dg.error.duplicate.category", "该分类已存在配置");
        }
        dgDesensitizeWhitelistMapper.insert(record);
        saveUserList(record);
        return record.getId();
    }

    @Override
    public int updateDgDesensitizeWhitelist(DgDesensitizeWhitelistSaveReqVO request) {
        DgDesensitizeWhitelistDO old = request.getId() == null ? null : getDgDesensitizeWhitelistById(request.getId());
        if (old == null || request.getValidFlag() == null) {
            throw new ServiceException("dg.policy.invalid", "配置不存在或缺少启用状态");
        }
        // The list switch only sends id and validFlag. Never merge other fields on that path.
        if (request.getDataCategoryId() == null && request.getUserList() == null && request.getName() == null) {
            if (request.getValidFlag()) validate(old);
            DgDesensitizeWhitelistDO status = new DgDesensitizeWhitelistDO();
            status.setId(old.getId());
            status.setValidFlag(request.getValidFlag());
            return dgDesensitizeWhitelistMapper.updateById(status);
        }
        if (!old.getDataCategoryId().equals(request.getDataCategoryId())) {
            throw new ServiceException("dg.policy.category", "不允许切换数据分类");
        }
        DgDesensitizeWhitelistDO record = BeanUtils.toBean(request, DgDesensitizeWhitelistDO.class);
        validate(record);
        int updated = dgDesensitizeWhitelistMapper.updateById(record);
        if (updated == 1) {
            dgDesensitizeUserRelMapper.delete(new LambdaQueryWrapper<DgDesensitizeUserRelDO>()
                    .eq(DgDesensitizeUserRelDO::getDesensitizeId, record.getId()));
            saveUserList(record);
        }
        return updated;
    }

    private void validate(DgDesensitizeWhitelistDO record) {
        record.setPreviewApproved(Boolean.TRUE.equals(record.getPreviewApproved()));
        DgDataCategoryDO category = record.getDataCategoryId() == null ? null
                : dgDataCategoryMapper.selectById(record.getDataCategoryId());
        if (category == null || !Boolean.TRUE.equals(category.getValidFlag())
                || StringUtils.isBlank(record.getName()) || record.getValidFlag() == null) {
            throw new ServiceException("dg.policy.invalid", "请填写名称、有效分类及启用状态");
        }

        if (!"1".equals(record.getEffectiveCategory()) || record.getStartTime() == null
                || record.getEndTime() == null || record.getEndTime().before(record.getStartTime())
                || record.getUserList() == null || record.getUserList().isEmpty()) {
            throw new ServiceException("dg.whitelist.invalid", "请指定白名单用户和有效日期范围");
        }
        Set<Long> ids = new HashSet<>();
        for (DgDesensitizeUserRelDO user : record.getUserList()) {
            if (user == null || user.getUserId() == null || !ids.add(user.getUserId())
                    || !"1".equals(user.getEffectiveCategory()) || Boolean.FALSE.equals(user.getValidFlag())) {
                throw new ServiceException("dg.whitelist.user", "白名单仅支持有效且不重复的用户");
            }
            String account = dgDesensitizeWhitelistMapper.activeAccount(user.getUserId());
            if (account == null) {
                throw new ServiceException("dg.whitelist.user", "白名单用户不存在或已停用");
            }
            user.setUserName(account);
        }
    }

    private void saveUserList(DgDesensitizeWhitelistDO record) {
        for (DgDesensitizeUserRelDO user : record.getUserList()) {
            DgDesensitizeUserRelDO item = new DgDesensitizeUserRelDO();
            item.setDesensitizeId(record.getId());
            item.setDesensitizeName(record.getName());
            item.setUserId(user.getUserId());
            item.setUserName(user.getUserName());
            item.setEffectiveCategory("1");
            item.setValidFlag(true);
            dgDesensitizeUserRelMapper.insert(item);
        }
    }

    @Override
    public int removeDgDesensitizeWhitelist(Collection<Long> idList) {
        if (idList == null || idList.isEmpty() || dgDesensitizeWhitelistMapper.selectCount(
                new LambdaQueryWrapper<DgDesensitizeWhitelistDO>().in(DgDesensitizeWhitelistDO::getId, idList)
                        .eq(DgDesensitizeWhitelistDO::getValidFlag, true)) > 0) {
            throw new ServiceException("dg.policy.remove", "请先选择并停用配置，再执行删除");
        }
        // First delete the old user collection
        dgDesensitizeUserRelMapper.delete(new LambdaQueryWrapper<DgDesensitizeUserRelDO>().in(DgDesensitizeUserRelDO::getDesensitizeId, idList));
        // Batch delete desensitize whitelist
        return dgDesensitizeWhitelistMapper.deleteBatchIds(idList);
    }

    @Override
    public DgDesensitizeWhitelistDO getDgDesensitizeWhitelistById(Long id) {
        // Query user collection by desensitize whitelist ID and store in DgDesensitizeWhitelistDO
        DgDesensitizeWhitelistDO dgDesensitizeWhitelistDO = dgDesensitizeWhitelistMapper.selectById(id);

        // Convert category ID in dgDesensitizeWhitelistDO to category name
        if (dgDesensitizeWhitelistDO != null && dgDesensitizeWhitelistDO.getDataCategoryId()!=null) {
            DgDataCategoryDO category = dgDataCategoryMapper.selectById(dgDesensitizeWhitelistDO.getDataCategoryId());
            if (category != null) dgDesensitizeWhitelistDO.setDataCategoryName(category.getName());
        }

        if (dgDesensitizeWhitelistDO != null) {
            // Query user collection by desensitize whitelist ID and store in DgDesensitizeWhitelistDO
            dgDesensitizeWhitelistDO.setUserList(dgDesensitizeUserRelMapper.selectList(new LambdaQueryWrapper<DgDesensitizeUserRelDO>().eq(DgDesensitizeUserRelDO::getDesensitizeId, id)));
        }
        return dgDesensitizeWhitelistDO;
    }

    @Override
    public DgDesensitizeWhitelistDO getDgDesensitizeWhitelistByCategoryId(Long categoryId) {
        // Query user collection by desensitize whitelist ID and store in DgDesensitizeWhitelistDO
        DgDesensitizeWhitelistDO dgDesensitizeWhitelistDO = dgDesensitizeWhitelistMapper.selectOne(new LambdaQueryWrapper<DgDesensitizeWhitelistDO>().eq(DgDesensitizeWhitelistDO::getDataCategoryId, categoryId));

        if (dgDesensitizeWhitelistDO != null) {
            // Query user collection by desensitize whitelist ID and store in DgDesensitizeWhitelistDO
            dgDesensitizeWhitelistDO.setUserList(dgDesensitizeWhitelistMapper.activeUsers(dgDesensitizeWhitelistDO.getId()));
        }
        return dgDesensitizeWhitelistDO;
    }


    @Override
    public List<DgDesensitizeWhitelistDO> getDgDesensitizeWhitelistList() {
        return dgDesensitizeWhitelistMapper.selectList();
    }

    @Override
    public Map<Long, DgDesensitizeWhitelistDO> getDgDesensitizeWhitelistMap() {
        List<DgDesensitizeWhitelistDO> dgDesensitizeWhitelistList = dgDesensitizeWhitelistMapper.selectList();
        return dgDesensitizeWhitelistList.stream()
                .collect(Collectors.toMap(
                        DgDesensitizeWhitelistDO::getId,
                        dgDesensitizeWhitelistDO -> dgDesensitizeWhitelistDO,
                        // Keep existing values
                        (existing, replacement) -> existing
                ));
    }


        /**
         * Import desensitize whitelist data
         *
         * @param importExcelList Desensitize whitelist data list
         * @param isUpdateSupport Whether to update support, if already exists, update the data
         * @param operName        Operator user
         * @return Result
         */
        @Override
        public String importDgDesensitizeWhitelist(List<DgDesensitizeWhitelistRespVO> importExcelList, boolean isUpdateSupport, String operName) {
            if (StringUtils.isNull(importExcelList) || importExcelList.size() == 0) {
                throw new ServiceException("dg.error.import.empty", "Import data cannot be empty!");
            }

            int successNum = 0;
            int failureNum = 0;
            List<String> successMessages = new ArrayList<>();
            List<String> failureMessages = new ArrayList<>();

            for (DgDesensitizeWhitelistRespVO respVO : importExcelList) {
                try {
                    DgDesensitizeWhitelistDO dgDesensitizeWhitelistDO = BeanUtils.toBean(respVO, DgDesensitizeWhitelistDO.class);
                    Long dgDesensitizeWhitelistId = respVO.getId();
                    if (isUpdateSupport) {
                        if (dgDesensitizeWhitelistId != null) {
                            DgDesensitizeWhitelistDO existingDgDesensitizeWhitelist = dgDesensitizeWhitelistMapper.selectById(dgDesensitizeWhitelistId);
                            if (existingDgDesensitizeWhitelist != null) {
                                dgDesensitizeWhitelistMapper.updateById(dgDesensitizeWhitelistDO);
                                successNum++;
                                successMessages.add(MessageUtils.messageWithFallback("dg.import.update.success",
                                        "Data update successful, Desensitize Whitelist record with ID " + dgDesensitizeWhitelistId + ".", dgDesensitizeWhitelistId, "Desensitize Whitelist"));
                            } else {
                                failureNum++;
                                failureMessages.add(MessageUtils.messageWithFallback("dg.import.update.fail",
                                        "Data update failed, Desensitize Whitelist record with ID " + dgDesensitizeWhitelistId + " does not exist.", dgDesensitizeWhitelistId, "Desensitize Whitelist"));
                            }
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dg.import.update.id.missing",
                                    "Data update failed, the ID of a record does not exist."));
                        }
                    } else {
                        QueryWrapper<DgDesensitizeWhitelistDO> queryWrapper = new QueryWrapper<>();
                        queryWrapper.eq("id", dgDesensitizeWhitelistId);
                        DgDesensitizeWhitelistDO existingDgDesensitizeWhitelist = dgDesensitizeWhitelistMapper.selectOne(queryWrapper);
                        if (existingDgDesensitizeWhitelist == null) {
                            dgDesensitizeWhitelistMapper.insert(dgDesensitizeWhitelistDO);
                            successNum++;
                            successMessages.add(MessageUtils.messageWithFallback("dg.import.insert.success",
                                    "Data insert successful, Desensitize Whitelist record with ID " + dgDesensitizeWhitelistId + ".", dgDesensitizeWhitelistId, "Desensitize Whitelist"));
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dg.import.insert.fail",
                                    "Data insert failed, Desensitize Whitelist record with ID " + dgDesensitizeWhitelistId + " already exists.", dgDesensitizeWhitelistId, "Desensitize Whitelist"));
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
                        "Sorry, import failed! A total of " + failureNum + " records have incorrect format. Errors as follows:<br/>" + failureDetails,
                        failureNum, failureDetails));
                throw new ServiceException("dg.error.import.fail", resultMsg.toString(), resultMsg.toString());
            } else {
                resultMsg.append(MessageUtils.messageWithFallback("dg.import.result.success",
                        "Congratulations, all data has been imported successfully! A total of " + successNum + " records.", successNum));
            }
            return resultMsg.toString();
        }
}
