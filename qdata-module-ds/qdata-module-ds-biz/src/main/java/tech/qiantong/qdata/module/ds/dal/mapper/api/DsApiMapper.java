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

package tech.qiantong.qdata.module.ds.dal.mapper.api;

import com.github.yulichang.wrapper.MPJLambdaWrapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.module.ds.controller.admin.api.vo.DsApiPageReqVO;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.mybatis.core.mapper.BaseMapperX;

import java.time.LocalDate;
import java.util.Arrays;

/**
 * API service mapper interface
 *
 * @author lhs
 * @date 2025-02-12
 */
public interface DsApiMapper extends BaseMapperX<DsApiDO> {

    // Grants are mutable even while a route and its OAuth token remain valid.
    // Both grant dates are calendar dates, including the last day.
    @Options(useCache = false)
    @Select("SELECT a.ID, a.LIMIT_JSON AS limitJson FROM DS_API a " +
            "JOIN ATT_CLIENT_API_REL g ON g.API_ID = a.ID " +
            "JOIN ATT_CLIENT c ON c.ID = g.CLIENT_ID " +
            "WHERE a.ID = #{apiId} AND c.ID = #{clientId} " +
            "AND a.DEL_FLAG = '0' AND a.VALID_FLAG = '1' AND a.STATUS = '1' " +
            "AND c.DEL_FLAG = '0' AND c.VALID_FLAG = '1' " +
            "AND g.DEL_FLAG = '0' AND g.VALID_FLAG = '1' AND g.STATUS = '1' " +
            "AND (g.PV_FLAG = '1' OR (g.PV_FLAG = '0' AND #{today} BETWEEN g.START_TIME AND g.END_TIME))")
    DsApiDO activeGrant(@Param("clientId") Long clientId, @Param("apiId") Long apiId,
                        @Param("today") LocalDate today);

    default PageResult<DsApiDO> selectPage(DsApiPageReqVO reqVO) {
        // Defines sortable fields to prevent SQL injection; values must match database column names.
        MPJLambdaWrapper<DsApiDO> lambdaWrapper = new MPJLambdaWrapper();
        lambdaWrapper.selectAll(DsApiDO.class)
                .select("t2.NAME AS catName")
                .select("CASE WHEN t.api_service_type IN ('1','2') AND 1 <> (SELECT COUNT(*) "
                        + "FROM ds_output_review r WHERE r.api_id=t.id AND r.enabled=1 AND r.reviewer_id>0 "
                        + "AND r.approved_at<=NOW() AND BINARY t.api_version=BINARY r.api_version "
                        + "AND BINARY t.config_json=BINARY r.config_snapshot "
                        + "AND BINARY COALESCE(t.req_params,'[]')=BINARY r.request_snapshot "
                        + "AND BINARY t.res_params=BINARY r.response_snapshot "
                        + "AND CAST(r.source_id AS CHAR)=JSON_UNQUOTE(JSON_EXTRACT("
                        + "IF(JSON_VALID(t.config_json),t.config_json,'{}'),'$.sourceId'))) "
                        + "THEN 1 ELSE 0 END AS missingReview")
                .leftJoin("ATT_API_CAT t2 on t.CAT_CODE = t2.CODE AND t2.DEL_FLAG = '0'")
                .between(reqVO.getParamByKey("beginCreateTime") != null && reqVO.getParamByKey("endCreateTime") != null,
                        DsApiDO::getCreateTime,
                        reqVO.getParamByKey("beginCreateTime"),
                        reqVO.getParamByKey("endCreateTime"))
                .like(StringUtils.isNotBlank(reqVO.getName()),DsApiDO::getName, reqVO.getName())
                .in(reqVO.getApiIdList() != null && !reqVO.getApiIdList().isEmpty(),DsApiDO::getId,reqVO.getApiIdList())
                .in(reqVO.getCatIds() != null && !reqVO.getCatIds().isEmpty(),DsApiDO::getCatId,reqVO.getCatIds())
                .likeRight(StringUtils.isNotBlank(reqVO.getCatCode()), DsApiDO::getCatCode, reqVO.getCatCode())
                .eq(StringUtils.isNotBlank(reqVO.getStatus()),DsApiDO::getStatus, reqVO.getStatus())
                .orderByStr(StringUtils.isNotBlank(reqVO.getOrderByColumn()), StringUtils.equals("asc", reqVO.getIsAsc()), StringUtils.isNotBlank(reqVO.getOrderByColumn()) ? Arrays.asList(reqVO.getOrderByColumn().split(",")) : null);
        return selectJoinPage(reqVO, DsApiDO.class, lambdaWrapper);
    }
}
