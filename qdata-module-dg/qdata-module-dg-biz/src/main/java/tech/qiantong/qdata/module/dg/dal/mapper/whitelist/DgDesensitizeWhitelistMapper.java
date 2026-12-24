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

package tech.qiantong.qdata.module.dg.dal.mapper.whitelist;

import org.apache.commons.lang3.StringUtils;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeUserRelDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.DgDesensitizeWhitelistDO;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.module.dg.controller.admin.whitelist.vo.DgDesensitizeWhitelistPageReqVO;
import tech.qiantong.qdata.mybatis.core.mapper.BaseMapperX;
import tech.qiantong.qdata.mybatis.core.query.MPJLambdaWrapperX;

/**
 * Desensitization Whitelist Mapper Interface
 *
 * @author qdata
 * @date 2026-04-09
 */
public interface DgDesensitizeWhitelistMapper extends BaseMapperX<DgDesensitizeWhitelistDO> {

    @Select("SELECT user_name FROM system_user WHERE user_id=#{id} AND status='0' AND del_flag='0'")
    String activeAccount(@Param("id") Long id);

    @Select("SELECT r.* FROM dg_desensitize_user_rel r JOIN system_user u ON u.user_id=r.user_id "
            + "WHERE r.desensitize_id=#{id} AND r.valid_flag='1' AND r.del_flag='0' "
            + "AND u.status='0' AND u.del_flag='0'")
    List<DgDesensitizeUserRelDO> activeUsers(@Param("id") Long id);

    default PageResult<DgDesensitizeWhitelistDO> selectPage(DgDesensitizeWhitelistPageReqVO reqVO) {
        MPJLambdaWrapperX<DgDesensitizeWhitelistDO> lambdaWrapper = new MPJLambdaWrapperX<>();
        lambdaWrapper.selectAll(DgDesensitizeWhitelistDO.class)
                .select("t2.NAME AS dataCategoryName")
                .leftJoin("DG_DATA_CATEGORY t2 ON t.DATA_CATEGORY_ID =t2.ID  AND t2.DEL_FLAG = '0'")
                .like(StringUtils.isNotBlank(reqVO.getName()), DgDesensitizeWhitelistDO::getName, reqVO.getName())
                .eq(reqVO.getDataCategoryId() != null, DgDesensitizeWhitelistDO::getDataCategoryId, reqVO.getDataCategoryId())
                // Query by ValidFlag
                .eq(reqVO.getValidFlag() != null, DgDesensitizeWhitelistDO::getValidFlag, reqVO.getValidFlag())
                .orderBy(true, "asc".equalsIgnoreCase(reqVO.getIsAsc()),
                        "id".equals(reqVO.getOrderByColumn()) ? DgDesensitizeWhitelistDO::getId
                                : "update_time".equals(reqVO.getOrderByColumn()) ? DgDesensitizeWhitelistDO::getUpdateTime
                                : DgDesensitizeWhitelistDO::getCreateTime);
        // Build dynamic query conditions
        return selectJoinPage(reqVO, DgDesensitizeWhitelistDO.class, lambdaWrapper);

    }




}
