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

package tech.qiantong.qdata.module.dpp.service.etl.impl;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import lombok.extern.slf4j.Slf4j;
import javax.annotation.Resource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.core.text.Convert;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.common.httpClient.HeaderEntity;
import tech.qiantong.qdata.common.httpClient.HttpUtils;
import tech.qiantong.qdata.common.utils.JSONUtils;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.module.da.api.datasource.dto.DaDatasourceRespDTO;
import tech.qiantong.qdata.module.da.api.service.asset.IDaDatasourceApiService;
import tech.qiantong.qdata.module.dpp.controller.admin.etl.vo.*;
import tech.qiantong.qdata.module.dpp.controller.admin.qa.vo.*;
import tech.qiantong.qdata.module.dpp.service.qa.QualityScore;
import tech.qiantong.qdata.module.dpp.dal.dataobject.etl.DppEvaluateLogDO;
import tech.qiantong.qdata.module.dpp.dal.dataobject.etl.DppQualityLogDO;
import tech.qiantong.qdata.module.dpp.dal.dataobject.qa.DppQualityTaskEvaluateDO;
import tech.qiantong.qdata.module.dpp.dal.dataobject.qa.DppQualityTaskObjDO;
import tech.qiantong.qdata.module.dpp.dal.mapper.etl.DppEvaluateLogMapper;
import tech.qiantong.qdata.module.dpp.service.etl.IDppEvaluateLogService;
import tech.qiantong.qdata.module.dpp.service.etl.IDppQualityLogService;
import tech.qiantong.qdata.module.dpp.service.qa.IDppQualityTaskEvaluateService;
import tech.qiantong.qdata.module.dpp.service.qa.IDppQualityTaskObjService;
import tech.qiantong.qdata.mybatis.core.query.LambdaQueryWrapperX;

/**
 * Evaluation Rule Result Service business layer processing
 *
 * @author qdata
 * @date 2025-07-21
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class DppEvaluateLogServiceImpl  extends ServiceImpl<DppEvaluateLogMapper,DppEvaluateLogDO> implements IDppEvaluateLogService {

    @Value("${path.quality_url}")
    private String url;
    @Resource
    private DppEvaluateLogMapper dppEvaluateLogMapper;

    @Resource
    @Lazy
    private IDppQualityLogService dppQualityLogService;
    @Resource
    @Lazy
    private IDppQualityTaskEvaluateService dppQualityTaskEvaluateService;
    @Resource
    @Lazy
    private IDppQualityTaskObjService dppQualityTaskObjService;
    @Resource
    @Lazy
    private IDaDatasourceApiService daDatasourceApiService;

    @Override
    public PageResult<DppEvaluateLogDO> getDppEvaluateLogPage(DppEvaluateLogPageReqVO pageReqVO) {
        return dppEvaluateLogMapper.selectPage(pageReqVO);
    }

    @Override
    public Long createDppEvaluateLog(DppEvaluateLogSaveReqVO createReqVO) {
        DppEvaluateLogDO dictType = BeanUtils.toBean(createReqVO, DppEvaluateLogDO.class);
        dppEvaluateLogMapper.insert(dictType);
        return dictType.getId();
    }

    @Override
    public int updateDppEvaluateLog(DppEvaluateLogSaveReqVO updateReqVO) {
        // Validate

        // Update evaluation rule result
        DppEvaluateLogDO updateObj = BeanUtils.toBean(updateReqVO, DppEvaluateLogDO.class);
        return dppEvaluateLogMapper.updateById(updateObj);
    }
    @Override
    public int removeDppEvaluateLog(Collection<Long> idList) {
        // Batch delete evaluation rule result
        return dppEvaluateLogMapper.deleteBatchIds(idList);
    }

    @Override
    public DppEvaluateLogDO getDppEvaluateLogById(Long id) {
        return dppEvaluateLogMapper.selectById(id);
    }

    @Override
    public List<DppEvaluateLogDO> getDppEvaluateLogList() {
        return dppEvaluateLogMapper.selectList();
    }

    @Override
    public Map<Long, DppEvaluateLogDO> getDppEvaluateLogMap() {
        List<DppEvaluateLogDO> dppEvaluateLogList = dppEvaluateLogMapper.selectList();
        return dppEvaluateLogList.stream()
                .collect(Collectors.toMap(
                        DppEvaluateLogDO::getId,
                        dppEvaluateLogDO -> dppEvaluateLogDO,
                        // Keep existing value
                        (existing, replacement) -> existing
                ));
    }

    @Override
    public Map<String, QualityScore> scoresByLog(Collection<String> logIds) {
        if (logIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<DppEvaluateLogDO> results = dppEvaluateLogMapper.selectList(new LambdaQueryWrapperX<DppEvaluateLogDO>()
                .select(DppEvaluateLogDO::getTaskLogId, DppEvaluateLogDO::getTotal, DppEvaluateLogDO::getProblemTotal)
                .in(DppEvaluateLogDO::getTaskLogId, logIds)
                .eq(DppEvaluateLogDO::getValidFlag, true));
        Map<String, QualityScore> scores = new HashMap<>();
        for (DppEvaluateLogDO result : results) {
            Long total = result.getTotal();
            Long problems = result.getProblemTotal();
            if (total != null && problems != null && total >= 0 && problems >= 0 && problems <= total) {
                scores.computeIfAbsent(result.getTaskLogId(), key -> new QualityScore()).add(total, problems);
            }
        }
        return scores;
    }

    @Override
    public Map<String, Object> sumTotalAndProblemTotalByTaskLogId(String taskLogId) {
        QualityScore score = scoresByLog(Collections.singleton(taskLogId)).getOrDefault(taskLogId, new QualityScore());
        Map<String, Object> summary = new HashMap<>();
        summary.put("total", score.getTotal());
        summary.put("problemTotal", score.getProblems());
        return summary;
    }

    /**
     * Import evaluation rule result data
     *
     * @param importExcelList evaluation rule result data list
     * @param isUpdateSupport whether to support update; if already exists, update the data
     * @param operName operator user
     * @return result
     */
    @Override
    public String importDppEvaluateLog(List<DppEvaluateLogRespVO> importExcelList, boolean isUpdateSupport, String operName) {
        if (StringUtils.isNull(importExcelList) || importExcelList.size() == 0) {
            throw new ServiceException("dpp.error.import.empty", "Import data cannot be empty!");
        }

        int successNum = 0;
        int failureNum = 0;
        List<String> successMessages = new ArrayList<>();
        List<String> failureMessages = new ArrayList<>();

        for (DppEvaluateLogRespVO respVO : importExcelList) {
            try {
                DppEvaluateLogDO dppEvaluateLogDO = BeanUtils.toBean(respVO, DppEvaluateLogDO.class);
                Long dppEvaluateLogId = respVO.getId();
                if (isUpdateSupport) {
                    if (dppEvaluateLogId != null) {
                        DppEvaluateLogDO existingDppEvaluateLog = dppEvaluateLogMapper.selectById(dppEvaluateLogId);
                        if (existingDppEvaluateLog != null) {
                            dppEvaluateLogMapper.updateById(dppEvaluateLogDO);
                            successNum++;
                            successMessages.add(MessageUtils.messageWithFallback("dpp.import.update.success",
                                    "Data update successful, ID {0} {1} record.", dppEvaluateLogId, MessageUtils.messageWithFallback("dpp.entity.evaluation.rule.result", "Evaluation rule result")));
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageWithFallback("dpp.import.update.fail",
                                    "Data update failed, ID {0} {1} record does not exist.", dppEvaluateLogId, MessageUtils.messageWithFallback("dpp.entity.evaluation.rule.result", "Evaluation rule result")));
                        }
                    } else {
                        failureNum++;
                        failureMessages.add(MessageUtils.messageWithFallback("dpp.import.update.id.missing",
                                "Data update failed, record ID does not exist."));
                    }
                } else {
                    QueryWrapper<DppEvaluateLogDO> queryWrapper = new QueryWrapper<>();
                    queryWrapper.eq("id", dppEvaluateLogId);
                    DppEvaluateLogDO existingDppEvaluateLog = dppEvaluateLogMapper.selectOne(queryWrapper);
                    if (existingDppEvaluateLog == null) {
                        dppEvaluateLogMapper.insert(dppEvaluateLogDO);
                        successNum++;
                        successMessages.add(MessageUtils.messageWithFallback("dpp.import.insert.success",
                                "Data insert successful, ID {0} {1} record.", dppEvaluateLogId, MessageUtils.messageWithFallback("dpp.entity.evaluation.rule.result", "Evaluation rule result")));
                    } else {
                        failureNum++;
                        failureMessages.add(MessageUtils.messageWithFallback("dpp.import.insert.fail",
                                "Data insert failed, ID {0} {1} record already exists.", dppEvaluateLogId, MessageUtils.messageWithFallback("dpp.entity.evaluation.rule.result", "Evaluation rule result")));
                    }
                }
            } catch (Exception e) {
                failureNum++;
                String errorMsg = MessageUtils.messageWithFallback("dpp.import.error.detail",
                "Data import failed, error: {0}", e.getMessage());
                failureMessages.add(errorMsg);
                log.error(errorMsg, e);
            }
        }
        StringBuilder resultMsg = new StringBuilder();
        if (failureNum > 0) {
            String failureDetails = String.join("<br/>", failureMessages);
            resultMsg.append(MessageUtils.messageWithFallback("dpp.import.result.fail",
                    "Import failed! {0} records have incorrect format, errors:<br/>{1}",
                    failureNum, failureDetails));
            throw new ServiceException("dpp.error.import.fail", resultMsg.toString(), resultMsg.toString());
        } else {
            resultMsg.append(MessageUtils.messageWithFallback("dpp.import.result.success",
                    "Congratulations! All data imported! Total: {0} records.", successNum));
        }
        return resultMsg.toString();
    }

    @Override
    public List<DppEvaluateLogStatisticsVO> statisticsEvaluateOne(Long id) {
        List<DppEvaluateLogStatisticsVO> dppEvaluateDimStatVOS = dppEvaluateLogMapper.selectDimStatsByTaskLogId(id);
        if(dppEvaluateDimStatVOS.isEmpty()){
            return new ArrayList<>();
        }
        DppQualityLogDO dppQualityLogDO = dppQualityLogService.selectPrevLogByIdWithWrapper(id);
        if(dppQualityLogDO == null){
            for (DppEvaluateLogStatisticsVO vo : dppEvaluateDimStatVOS) {
                vo.setTrendType(3L);
            }
            return dppEvaluateDimStatVOS;
        }
        List<DppEvaluateLogStatisticsVO> prevList = dppEvaluateLogMapper.selectDimStatsByTaskLogId(dppQualityLogDO.getId());
        if(prevList == null || prevList.isEmpty()){
            for (DppEvaluateLogStatisticsVO vo : dppEvaluateDimStatVOS) {
                vo.setTrendType(3L);
            }
            return dppEvaluateDimStatVOS;
        }

        // 4) Previous “problem proportion” baseline keyed by dimension
        Map<String, BigDecimal> prevProportionMap = new HashMap<>(prevList.size() * 2);
        for (DppEvaluateLogStatisticsVO vo : prevList) {
            BigDecimal val = vo.getProportion() == null ? BigDecimal.ZERO : vo.getProportion();
            prevProportionMap.put(String.valueOf(vo.getDimensionType()), val);
        }

        for (DppEvaluateLogStatisticsVO vo : dppEvaluateDimStatVOS) {
            String dim = String.valueOf(vo.getDimensionType());
            BigDecimal curProportion = vo.getProportion() == null ? BigDecimal.ZERO : vo.getProportion();
            BigDecimal prevProportion = prevProportionMap.get(dim);

            if (prevProportion == null) {
                vo.setTrendType(3L);
                continue;
            }

            int cmp = curProportion.compareTo(prevProportion);
            if (cmp > 0) {
                vo.setTrendType(1L);
            } else if (cmp < 0) {
                vo.setTrendType(2L);
            } else {
                vo.setTrendType(3L);
            }
        }
        return dppEvaluateDimStatVOS;
    }

//    @Override
//    public List<DppEvaluateLogStatisticsVO> statisticsEvaluateOne(Long id) {
//            List<DppEvaluateLogStatisticsVO> voList = new ArrayList<>();
//        DppQualityLogDO dppQualityLogById = dppQualityLogService.getDppQualityLogById(id);
//        DppQualityLogPageReqVO dppQualityLogPageReqVO = new DppQualityLogPageReqVO();
//        dppQualityLogPageReqVO.setQualityId(dppQualityLogById.getQualityId());
//        PageResult<DppQualityLogDO> dppQualityLogPage = dppQualityLogService.getDppQualityLogPage(dppQualityLogPageReqVO);
//        List<DppQualityLogDO> rows =  (List<DppQualityLogDO>) dppQualityLogPage.getRows();
//        DppQualityLogPageReqVO old = new DppQualityLogPageReqVO();
//        for (DppQualityLogDO row : rows) {
//            if (row.getCreateTime().getTime() <= dppQualityLogById.getCreateTime().getTime()) {
//                old = BeanUtils.toBean(row , DppQualityLogPageReqVO.class);
//                break;
//            }
//        }
//        // Latest
//        Long problemTotalAll = 0L;
//        List<DppEvaluateLogDO> taskLogId = dppEvaluateLogMapper.selectList("task_log_id", id);
//        Map<String, List<DppEvaluateLogDO>> collect = taskLogId.stream().collect(Collectors.groupingBy(s -> s.getDimensionType()));
//        for (DppEvaluateLogDO aDo : taskLogId) {
//            problemTotalAll += aDo.getProblemTotal();
//        }
//
//        // Previous
//        List<DppEvaluateLogDO> oldTaskLogId = dppEvaluateLogMapper.selectList("task_log_id", old.getId());
//        Map<String, List<DppEvaluateLogDO>> oldCollect = oldTaskLogId.stream().collect(Collectors.groupingBy(s -> s.getDimensionType()));
//        for (DppEvaluateLogDO aDo : oldTaskLogId) {
//
//        }
//        for (Map.Entry<String, List<DppEvaluateLogDO>> entry : collect.entrySet()) {
//            DppEvaluateLogStatisticsVO vo = new DppEvaluateLogStatisticsVO();
//            List<DppEvaluateLogDO> value = entry.getValue();
//            Long problemTotal = 0L;
//            for (DppEvaluateLogDO dppEvaluateLogDO : value) {
//                problemTotal += dppEvaluateLogDO.getProblemTotal();
//            }
//            vo.setDimensionType(entry.getKey());
//            vo.setProblemTotal(problemTotal);
//            vo.setSuccesTotal(Convert.toLong(value.size()));
//            vo.setProportion(BigDecimal.ZERO);
//            if (!problemTotal.equals(0L) && !problemTotalAll.equals(0L)) {
//                BigDecimal bigDecimal = new BigDecimal(problemTotal).divide(new BigDecimal(problemTotalAll) , 5, RoundingMode.HALF_UP);
//                BigDecimal subtract = bigDecimal.multiply(new BigDecimal(100));
//                vo.setProportion(subtract.setScale(2 , RoundingMode.HALF_UP));
//            }
//            List<DppEvaluateLogDO> dppEvaluateLogDOS = oldCollect.get(entry.getKey());
//            Long oldProblemTotal = 0L;
//            if (dppEvaluateLogDOS != null) {
//                for (DppEvaluateLogDO dppEvaluateLogDO : dppEvaluateLogDOS) {
//                    oldProblemTotal += dppEvaluateLogDO.getProblemTotal();
//                }
//                // Trend: 0=down, 1=up
//                if (problemTotal > oldProblemTotal) {
//                    vo.setTrendType(0L);
//                } else {
//                    vo.setTrendType(1L);
//                }
//            }
//
//            voList.add(vo);
//        }
//
//        return voList;
//    }

    @Override
    public JSONObject statisticsEvaluateTow(Long id, Date deDate, Date oldDate, int type) {
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        LocalDate end = deDate == null ? LocalDate.now(zone) : deDate.toInstant().atZone(zone).toLocalDate();
        int days = type == 2 ? 30 : type == 1 ? 15 : 7;
        LocalDate start = end.minusDays(days - 1L);
        Map<LocalDate, QualityScore> daily = new HashMap<>();
        DppQualityLogDO current = dppQualityLogService.getById(id);
        if (current != null && StringUtils.isNotBlank(current.getQualityId())) {
            List<DppQualityLogDO> logs = dppQualityLogService.list(new LambdaQueryWrapperX<DppQualityLogDO>()
                    .eq(DppQualityLogDO::getQualityId, current.getQualityId())
                    .eq(DppQualityLogDO::getSuccessFlag, "0")
                    .eq(DppQualityLogDO::getValidFlag, true)
                    .ge(DppQualityLogDO::getStartTime, Date.from(start.atStartOfDay(zone).toInstant()))
                    .lt(DppQualityLogDO::getStartTime, Date.from(end.plusDays(1).atStartOfDay(zone).toInstant())));
            Map<String, QualityScore> scores = scoresByLog(logs.stream()
                    .map(log -> log.getId().toString()).collect(Collectors.toList()));
            for (DppQualityLogDO log : logs) {
                QualityScore score = scores.get(log.getId().toString());
                if (score != null) {
                    LocalDate day = log.getStartTime().toInstant().atZone(zone).toLocalDate();
                    daily.computeIfAbsent(day, key -> new QualityScore()).add(score.getTotal(), score.getProblems());
                }
            }
        }
        List<String> dates = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            dates.add(day.toString());
            QualityScore score = daily.get(day);
            values.add(score == null ? null : score.percentage());
        }
        JSONObject json = new JSONObject();
        json.put("title", dates);
        json.put("value", values);
        return json;
    }

    public List<DppQualityTaskObjRespVO> buildTaskObjRespList(DppQualityLogDO dppQualityLogById) {
        if (dppQualityLogById == null || dppQualityLogById.getQualityId() == null) {
            return Collections.emptyList();
        }

        DppQualityTaskObjPageReqVO reqVO = new DppQualityTaskObjPageReqVO();
        reqVO.setTaskId(JSONUtils.convertToLong(dppQualityLogById.getQualityId()));

        List<DppQualityTaskObjDO> lists = dppQualityTaskObjService.getDppQualityTaskObjList(reqVO);
        List<DppQualityTaskObjRespVO> result = new ArrayList<>();

        if (CollectionUtils.isNotEmpty(lists)) {
            for (DppQualityTaskObjDO objDO : lists) {
                DppQualityTaskObjRespVO bean = BeanUtils.toBean(objDO, DppQualityTaskObjRespVO.class);

                DaDatasourceRespDTO ds = daDatasourceApiService.getDatasourceById(objDO.getDatasourceId());
                if (ds != null) {
                    bean.setDatasourceType(ds.getDatasourceType());
                    bean.setDatasourceName(ds.getDatasourceName());
                }
                result.add(bean);
            }
        }
        return result;
    }

    @Override
    public List<DppEvaluateLogRespVO> statisticsEvaluateTable(Long id) {
        DppQualityLogDO dppQualityLogById = dppQualityLogService.getDppQualityLogById(id);
        if(dppQualityLogById == null){
            return new ArrayList<>();
        }
        List<DppEvaluateLogDO> taskLogId = dppEvaluateLogMapper.selectList(new LambdaQueryWrapperX<DppEvaluateLogDO>()
                .eq(DppEvaluateLogDO::getTaskLogId, id.toString())
                .eq(DppEvaluateLogDO::getValidFlag, true)
                .orderByAsc(DppEvaluateLogDO::getId));

        if (taskLogId.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, DppQualityTaskObjRespVO> objects = buildTaskObjRespList(dppQualityLogById).stream()
                .collect(Collectors.toMap(DppQualityTaskObjRespVO::getId, Function.identity()));
        Set<Long> ruleIds = taskLogId.stream().map(row -> Convert.toLong(row.getEvaluateId()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, DppQualityTaskEvaluateDO> rules = ruleIds.isEmpty() ? Collections.emptyMap() :
                dppQualityTaskEvaluateService.listByIds(ruleIds).stream()
                        .collect(Collectors.toMap(DppQualityTaskEvaluateDO::getId, Function.identity()));
        List<DppEvaluateLogRespVO> list = new ArrayList<>();
        for (DppEvaluateLogDO dppEvaluateLogDO : taskLogId) {
            DppQualityTaskEvaluateDO rule = rules.get(Convert.toLong(dppEvaluateLogDO.getEvaluateId()));
            DppQualityTaskObjRespVO dppQualityTaskObjRespVO = rule == null ? null : objects.get(rule.getObjId());

            DppEvaluateLogRespVO bean = BeanUtils.toBean(dppEvaluateLogDO, DppEvaluateLogRespVO.class);
            Long total = bean.getTotal();
            Long problemTotal = bean.getProblemTotal();
            bean.setProportion(BigDecimal.ZERO);
            if (total != null && total > 0 && problemTotal != null) {
                BigDecimal bigDecimal = new BigDecimal(problemTotal).divide(new BigDecimal(total) , 5, RoundingMode.HALF_UP);
                BigDecimal subtract = bigDecimal.multiply(new BigDecimal(100));
                bean.setProportion(subtract.setScale(2 , RoundingMode.HALF_UP));
            }

            if (dppQualityTaskObjRespVO != null) {
                bean.setDatasourceName(dppQualityTaskObjRespVO.getDatasourceName());
                bean.setDatasourceType(dppQualityTaskObjRespVO.getDatasourceType());
                bean.setDatasourceId(dppQualityTaskObjRespVO.getDatasourceId());
            }
            list.add(bean);
        }
        return list;
    }

    @Override
    public JSONObject pageErrorData(CheckErrorDataReqDTO checkErrorDataReqDTO) {
        List<HeaderEntity> headers = new ArrayList<>();
        HeaderEntity headerEntity = new HeaderEntity();
        headerEntity.setKey("Content-Type");
        headerEntity.setValue("application/json");
        headers.add(headerEntity);  // Set request headers
        try {
            String fullUrl = url + "/pageErrorData";

            // Convert object to JSON Map and send POST request (RequestBody)
            Map<String, Object> paramMap = JSONObject.parseObject(JSONObject.toJSONString(checkErrorDataReqDTO), Map.class);

            HttpUtils.ResponseObject responseObject = HttpUtils.sendPost(fullUrl, paramMap, headers);

            JSONObject json = JSONObject.parseObject(String.valueOf(responseObject.getBody()));
            JSONObject data = json.getJSONObject("data");
            return data;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public boolean updateErrorData(CheckErrorDataReqDTO checkErrorDataReqDTO) {
        List<HeaderEntity> headers = new ArrayList<>();
        HeaderEntity header = new HeaderEntity();
        header.setKey("Content-Type");
        header.setValue("application/json");
        headers.add(header);

        try {
            String fullUrl = url + "/updateErrorData";
            Map<String, Object> paramMap = JSONObject.parseObject(JSONObject.toJSONString(checkErrorDataReqDTO), Map.class);

            // Send POST request (with JSON request body)
            HttpUtils.ResponseObject responseObject = HttpUtils.sendPost(fullUrl, paramMap, headers);

            JSONObject result = JSONObject.parseObject(String.valueOf(responseObject.getBody()));
            return Boolean.TRUE.equals(result.getBoolean("data")); // CommonResult.data is true/false
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
