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

package tech.qiantong.qdata.module.att.service.client.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import tech.qiantong.qdata.module.att.controller.admin.client.vo.AttClientApiRelPageReqVO;
import tech.qiantong.qdata.module.att.controller.admin.client.vo.AttClientApiRelRespVO;
import tech.qiantong.qdata.module.att.controller.admin.client.vo.AttClientApiRelSaveReqVO;
import tech.qiantong.qdata.module.att.dal.dataobject.client.AttClientApiRelDO;
import tech.qiantong.qdata.module.att.dal.mapper.client.AttClientApiRelMapper;
import tech.qiantong.qdata.module.att.service.client.IAttClientApiRelService;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
/**
 * App API Service Relation service layer processing
 *
 * @author FXB
 * @date 2025-08-21
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AttClientApiRelServiceImpl  extends ServiceImpl<AttClientApiRelMapper,AttClientApiRelDO> implements IAttClientApiRelService {
    @Resource
    private AttClientApiRelMapper attClientApiRelMapper;

    @Override
    public PageResult<AttClientApiRelDO> getAttClientApiRelPage(AttClientApiRelPageReqVO pageReqVO) {
        return attClientApiRelMapper.selectPage(pageReqVO);
    }

    @Override
    public Long createAttClientApiRel(AttClientApiRelSaveReqVO createReqVO) {
        if (createReqVO.getId() != null) {
            throw new ServiceException("新增授权不能指定记录 ID");
        }
        if (createReqVO.getStatus() == null) {
            createReqVO.setStatus("1");
        }
        validateGrant(createReqVO);
        Long count = attClientApiRelMapper.selectCount(Wrappers.<AttClientApiRelDO>lambdaQuery()
                .eq(AttClientApiRelDO::getClientId, createReqVO.getClientId())
                .eq(AttClientApiRelDO::getApiId, createReqVO.getApiId()));
        if (count > 0) {
            throw new ServiceException("该应用已有此 API 的授权记录，请编辑原记录");
        }
        AttClientApiRelDO grant = BeanUtils.toBean(createReqVO, AttClientApiRelDO.class);
        attClientApiRelMapper.insert(grant);
        return grant.getId();
    }

    @Override
    public int updateAttClientApiRel(AttClientApiRelSaveReqVO request) {
        if (request.getId() == null) {
            throw new ServiceException("请选择要修改的授权记录");
        }
        validateGrant(request);
        // Bind changes to the original pair. Explicit nulls clear dates when switching to permanent.
        AttClientApiRelDO audit = new AttClientApiRelDO();
        audit.setUpdateBy(request.getUpdateBy());
        audit.setUpdatorId(request.getUpdatorId());
        audit.setUpdateTime(request.getUpdateTime());
        int updated = attClientApiRelMapper.update(audit, Wrappers.<AttClientApiRelDO>lambdaUpdate()
                .eq(AttClientApiRelDO::getId, request.getId())
                .eq(AttClientApiRelDO::getClientId, request.getClientId())
                .eq(AttClientApiRelDO::getApiId, request.getApiId())
                .set(AttClientApiRelDO::getPvFlag, request.getPvFlag())
                .set(AttClientApiRelDO::getStartTime, request.getStartTime())
                .set(AttClientApiRelDO::getEndTime, request.getEndTime())
                .set(AttClientApiRelDO::getStatus, request.getStatus())
                .set(AttClientApiRelDO::getRemark, request.getRemark()));
        if (updated != 1) {
            throw new ServiceException("授权记录不存在或应用与 API 不匹配");
        }
        return updated;
    }

    private void validateGrant(AttClientApiRelSaveReqVO request) {
        if (request.getClientId() == null || request.getApiId() == null) {
            throw new ServiceException("请选择应用和 API 服务");
        }
        if (!"0".equals(request.getStatus()) && !"1".equals(request.getStatus())) {
            throw new ServiceException("授权状态必须为开启或关闭");
        }
        if ("1".equals(request.getPvFlag())) {
            request.setStartTime(null);
            request.setEndTime(null);
        } else if (!"0".equals(request.getPvFlag()) || request.getStartTime() == null
                || request.getEndTime() == null || request.getStartTime().after(request.getEndTime())) {
            throw new ServiceException("请设置有效的授权日期范围，结束日期不能早于开始日期");
        }
        if (attClientApiRelMapper.lockActiveClient(request.getClientId()) == null) {
            throw new ServiceException("应用不存在或已停用");
        }
        if ((request.getId() == null || "1".equals(request.getStatus()))
                && attClientApiRelMapper.countPublishedApi(request.getApiId()) != 1) {
            throw new ServiceException("请选择有效且已上线的 API 服务");
        }
    }

    @Override
    public int removeAttClientApiRel(Collection<Long> idList) {
        // Batch delete App API Service Relation
        return attClientApiRelMapper.deleteBatchIds(idList);
    }

    @Override
    public AttClientApiRelDO getAttClientApiRelById(Long id) {
        return attClientApiRelMapper.selectById(id);
    }

    @Override
    public List<AttClientApiRelDO> getAttClientApiRelList() {
        return attClientApiRelMapper.selectList();
    }

    @Override
    public Map<Long, AttClientApiRelDO> getAttClientApiRelMap() {
        List<AttClientApiRelDO> attClientApiRelList = attClientApiRelMapper.selectList();
        return attClientApiRelList.stream()
                .collect(Collectors.toMap(
                        AttClientApiRelDO::getId,
                        attClientApiRelDO -> attClientApiRelDO,
                        // Keep existing value
                        (existing, replacement) -> existing
                ));
    }


        /**
         * Import App API Service Relation data
         *
         *  importExcelList App API Service Relation data list
         * @param isUpdateSupport Whether to support update; if already exists, update the data
         * @param operName Operator
         * @return Result
         */
        @Override
        public String importAttClientApiRel(List<AttClientApiRelRespVO> importExcelList, boolean isUpdateSupport, String operName) {
            if (StringUtils.isNull(importExcelList) || importExcelList.size() == 0) {
                throw new ServiceException("att.error.import.empty", "Import data cannot be empty!");
            }

            int successNum = 0;
            int failureNum = 0;
            List<String> successMessages = new ArrayList<>();
            List<String> failureMessages = new ArrayList<>();

            for (AttClientApiRelRespVO respVO : importExcelList) {
                try {
                    AttClientApiRelDO attClientApiRelDO = BeanUtils.toBean(respVO, AttClientApiRelDO.class);
                    Long attClientApiRelId = respVO.getId();
                    if (isUpdateSupport) {
                        if (attClientApiRelId != null) {
                            AttClientApiRelDO existingAttClientApiRel = attClientApiRelMapper.selectById(attClientApiRelId);
                            if (existingAttClientApiRel != null) {
                                attClientApiRelMapper.updateById(attClientApiRelDO);
                                successNum++;
                                successMessages.add(MessageUtils.messageWithFallback("att.import.update.success",
                                        "Data update successful, ID {0} {1} record.", attClientApiRelId, MessageUtils.messageWithFallback("att.entity.application.api.relation", "Application API service relation")));
                            } else {
                                failureNum++;
                                failureMessages.add(MessageUtils.messageWithFallback("att.import.update.fail",
                                        "Data update failed, ID {0} {1} record does not exist.", attClientApiRelId, MessageUtils.messageWithFallback("att.entity.application.api.relation", "Application API service relation")));
                            }
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("att.import.update.id.missing",
                                    "Data update failed, record ID does not exist."));
                        }
                    } else {
                        QueryWrapper<AttClientApiRelDO> queryWrapper = new QueryWrapper<>();
                        queryWrapper.eq("id", attClientApiRelId);
                        AttClientApiRelDO existingAttClientApiRel = attClientApiRelMapper.selectOne(queryWrapper);
                        if (existingAttClientApiRel == null) {
                            attClientApiRelMapper.insert(attClientApiRelDO);
                            successNum++;
                            successMessages.add(MessageUtils.messageWithFallback("att.import.insert.success",
                                    "Data insert successful, ID {0} {1} record.", attClientApiRelId, MessageUtils.messageWithFallback("att.entity.application.api.relation", "Application API service relation")));
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("att.import.insert.fail",
                                    "Data insert failed, ID {0} {1} record already exists.", attClientApiRelId, MessageUtils.messageWithFallback("att.entity.application.api.relation", "Application API service relation")));
                        }
                    }
                } catch (Exception e) {
                    failureNum++;
                    String errorMsg = MessageUtils.messageWithFallback("att.import.error.detail",
                "Data import failed, error: {0}", e.getMessage());
                    failureMessages.add(errorMsg);
                    log.error(errorMsg, e);
                }
            }
            StringBuilder resultMsg = new StringBuilder();
            if (failureNum > 0) {
                String failureDetails = String.join("<br/>", failureMessages);
                resultMsg.append(MessageUtils.messageWithFallback("att.import.result.fail",
                        "Import failed! {0} records have incorrect format, errors:<br/>{1}",
                        failureNum, failureDetails));
                throw new ServiceException("att.error.import.fail", resultMsg.toString(), resultMsg.toString());
            } else {
                resultMsg.append(MessageUtils.messageWithFallback("att.import.result.success",
                        "Congratulations! All data imported successfully! Total: {0} records.", successNum));
            }
            return resultMsg.toString();
        }
}
