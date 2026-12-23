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

package tech.qiantong.qdata.module.dg.service.dataLevel.impl;

import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.DgDataCategoryDO;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
import tech.qiantong.qdata.module.dg.controller.admin.dataLevel.vo.DgDataLevelPageReqVO;
import tech.qiantong.qdata.module.dg.controller.admin.dataLevel.vo.DgDataLevelRespVO;
import tech.qiantong.qdata.module.dg.controller.admin.dataLevel.vo.DgDataLevelSaveReqVO;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataLevel.DgDataLevelDO;
import tech.qiantong.qdata.module.dg.dal.mapper.dataLevel.DgDataLevelMapper;
import tech.qiantong.qdata.module.dg.service.dataLevel.IDgDataLevelService;
/**
 * Data Level Service Business Layer Processing
 *
 * @author qdata
 * @date 2026-04-03
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class DgDataLevelServiceImpl  extends ServiceImpl<DgDataLevelMapper,DgDataLevelDO> implements IDgDataLevelService {
    @Resource
    private DgDataLevelMapper dgDataLevelMapper;
    @Resource
    private DgDataCategoryMapper categoryMapper;

    private void requireUnused(Collection<Long> ids) {
        if (categoryMapper.selectCount(new LambdaQueryWrapper<DgDataCategoryDO>()
                .in(DgDataCategoryDO::getDataLevelId, ids)) > 0) {
            throw new ServiceException("分级已被数据分类引用，不能停用或删除");
        }
    }

    private void validateLevel(DgDataLevelDO level) {
        Long rank = level.getSensitiveLevel();
        if (rank == null || rank < 1 || rank > 100 || StringUtils.isBlank(level.getName())
                || level.getShortName() == null || !level.getShortName().matches("[a-zA-Z0-9_]{2,10}")) {
            throw new ServiceException("请填写分级名称、2 至 10 位字母数字或下划线简称及 1 至 100 的敏感度");
        }
        if (dgDataLevelMapper.selectCount(new LambdaQueryWrapper<DgDataLevelDO>()
                .ne(level.getId() != null, DgDataLevelDO::getId, level.getId())
                .and(q -> q.eq(DgDataLevelDO::getSensitiveLevel, rank)
                        .or().eq(DgDataLevelDO::getShortName, level.getShortName()))) > 0) {
            throw new ServiceException("敏感度和分级简称不能重复");
        }
        if (level.getId() != null && Boolean.FALSE.equals(level.getValidFlag())) {
            requireUnused(java.util.Collections.singletonList(level.getId()));
        }
    }

    @Override
    public PageResult<DgDataLevelDO> getDgDataLevelPage(DgDataLevelPageReqVO pageReqVO) {
        return dgDataLevelMapper.selectPage(pageReqVO);
    }

    @Override
    public Long createDgDataLevel(DgDataLevelSaveReqVO createReqVO) {
        DgDataLevelDO dictType = BeanUtils.toBean(createReqVO, DgDataLevelDO.class);
        dictType.setId(null);
        validateLevel(dictType);
        dgDataLevelMapper.insert(dictType);
        return dictType.getId();
    }

    @Override
    public int updateDgDataLevel(DgDataLevelSaveReqVO updateReqVO) {
        DgDataLevelDO updateObj = BeanUtils.toBean(updateReqVO, DgDataLevelDO.class);
        validateLevel(updateObj);
        return dgDataLevelMapper.updateById(updateObj);
    }
    @Override
    public int removeDgDataLevel(Collection<Long> idList) {
        // Batch delete data levels
        requireUnused(idList);
        return dgDataLevelMapper.deleteBatchIds(idList);
    }

    @Override
    public DgDataLevelDO getDgDataLevelById(Long id) {
        return dgDataLevelMapper.selectById(id);
    }

    @Override
    public List<DgDataLevelDO> getDgDataLevelList() {
        return dgDataLevelMapper.selectList();
    }

    @Override
    public Map<Long, DgDataLevelDO> getDgDataLevelMap() {
        List<DgDataLevelDO> dgDataLevelList = dgDataLevelMapper.selectList();
        return dgDataLevelList.stream()
                .collect(Collectors.toMap(
                        DgDataLevelDO::getId,
                        dgDataLevelDO -> dgDataLevelDO,
                        // Keep existing value
                        (existing, replacement) -> existing
                ));
    }


        /**
         * Import data level data
         *
         * @param importExcelList Data level data list
         * @param isUpdateSupport Whether to update support, if exists then update data
         * @param operName Operator user
         * @return Result
         */
        @Override
        public String importDgDataLevel(List<DgDataLevelRespVO> importExcelList, boolean isUpdateSupport, String operName) {
            if (StringUtils.isNull(importExcelList) || importExcelList.size() == 0) {
                throw new ServiceException("dg.error.import.empty", "Import data cannot be empty!");
            }

            int successNum = 0;
            int failureNum = 0;
            List<String> successMessages = new ArrayList<>();
            List<String> failureMessages = new ArrayList<>();

            for (DgDataLevelRespVO respVO : importExcelList) {
                try {
                    DgDataLevelDO dgDataLevelDO = BeanUtils.toBean(respVO, DgDataLevelDO.class);
                    Long dgDataLevelId = respVO.getId();
                    if (isUpdateSupport) {
                        if (dgDataLevelId != null) {
                            DgDataLevelDO existingDgDataLevel = dgDataLevelMapper.selectById(dgDataLevelId);
                            if (existingDgDataLevel != null) {
                                validateLevel(dgDataLevelDO);
                                dgDataLevelMapper.updateById(dgDataLevelDO);
                                successNum++;
                                successMessages.add(MessageUtils.messageWithFallback("dg.import.update.success",
                                        "Data update successful, ID {0} {1} record.", dgDataLevelId, MessageUtils.messageWithFallback("dg.entity.data.level", "Data level")));
                            } else {
                                failureNum++;
                                failureMessages.add(MessageUtils.messageWithFallback("dg.import.update.fail",
                                        "Data update failed, ID {0} {1} record does not exist.", dgDataLevelId, MessageUtils.messageWithFallback("dg.entity.data.level", "Data level")));
                            }
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dg.import.update.id.missing",
                                    "Data update failed, record ID does not exist."));
                        }
                    } else {
                        QueryWrapper<DgDataLevelDO> queryWrapper = new QueryWrapper<>();
                        queryWrapper.eq("id", dgDataLevelId);
                        DgDataLevelDO existingDgDataLevel = dgDataLevelMapper.selectOne(queryWrapper);
                        if (existingDgDataLevel == null) {
                            dgDataLevelDO.setId(null);
                            validateLevel(dgDataLevelDO);
                            dgDataLevelMapper.insert(dgDataLevelDO);
                            successNum++;
                            successMessages.add(MessageUtils.messageWithFallback("dg.import.insert.success",
                                    "Data insert successful, ID {0} {1} record.", dgDataLevelId, MessageUtils.messageWithFallback("dg.entity.data.level", "Data level")));
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dg.import.insert.fail",
                                    "Data insert failed, ID {0} {1} record already exists.", dgDataLevelId, MessageUtils.messageWithFallback("dg.entity.data.level", "Data level")));
                        }
                    }
                } catch (Exception e) {
                    failureNum++;
                    String errorMsg = MessageUtils.messageWithFallback("dg.import.error.detail",
                            "Data import failed, error: {0}", e.getMessage());
                    failureMessages.add(errorMsg);
                    log.error(errorMsg, e);
                }
            }
            StringBuilder resultMsg = new StringBuilder();
            if (failureNum > 0) {
                String failureDetails = String.join("<br/>", failureMessages);
                resultMsg.append(MessageUtils.messageWithFallback("dg.import.result.fail",
                        "Import failed! {0} records have incorrect format, errors:<br/>{1}",
                        failureNum, failureDetails));
                throw new ServiceException("dg.error.import.fail", resultMsg.toString(), resultMsg.toString());
            } else {
                resultMsg.append(MessageUtils.messageWithFallback("dg.import.result.success",
                        "Congratulations! All data imported successfully! Total: {0} records.", successNum));
            }
            return resultMsg.toString();
        }

    @Override
    public List<DgDataLevelDO> getDgDataLevelListAll(DgDataLevelPageReqVO dgDataLevel) {
        return dgDataLevelMapper.selectList(new LambdaQueryWrapper<DgDataLevelDO>()
                .eq(DgDataLevelDO::getValidFlag, true).orderByAsc(DgDataLevelDO::getSensitiveLevel));
    }
}
