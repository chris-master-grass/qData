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

package tech.qiantong.qdata.quality.service.quality.impl;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.IdUtil;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.mongodb.client.result.UpdateResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import tech.qiantong.qdata.common.database.DataSourceFactory;
import tech.qiantong.qdata.common.database.DbQuery;
import tech.qiantong.qdata.common.database.constants.DbQueryProperty;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.common.database.core.DbColumn;
import tech.qiantong.qdata.common.database.exception.DataQueryException;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.common.httpClient.HttpTaskLogger;
import tech.qiantong.qdata.common.utils.JSONUtils;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.quality.controller.qa.vo.DppQualityLogSaveReqVO;
import tech.qiantong.qdata.quality.controller.qa.vo.DppQualityTaskRespVO;
import tech.qiantong.qdata.quality.controller.quality.vo.CheckErrorDataReqDTO;
import tech.qiantong.qdata.quality.controller.quality.vo.QualityRuleQueryReqDTO;
import tech.qiantong.qdata.quality.controller.quality.vo.ValidationSqlResult;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.qa.DppEvaluateLogDO;
import tech.qiantong.qdata.quality.dal.dataobject.qa.DppQualityTaskEvaluateDO;
import tech.qiantong.qdata.quality.dal.dataobject.qa.DppQualityTaskObjDO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.CheckErrorData;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityCheckResult;
import tech.qiantong.qdata.quality.dal.dataobject.quality.QualityRuleEntity;
import tech.qiantong.qdata.quality.repository.CheckErrorDataRepository;
import tech.qiantong.qdata.quality.service.datasource.IDaDatasourceQualityService;
import tech.qiantong.qdata.quality.service.qa.*;
import tech.qiantong.qdata.quality.service.quality.QualityTaskExecutorService;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerateFactory;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerator;
import tech.qiantong.qdata.quality.utils.quality.enums.CharacterValidationGenerator;
import tech.qiantong.qdata.redis.service.IRedisService;

import java.util.*;

import javax.annotation.Resource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
public class QualityTaskExecutorServiceImpl implements QualityTaskExecutorService {

//    @Autowired
//    private QualityRuleService qualityRuleService;

    @Autowired
    private QualitySqlGenerateFactory qualitySqlGenerateFactory;

    @Autowired(required = false)
    @Lazy
    private MongoTemplate mongoTemplate;

    @Autowired
    private DataSourceFactory dataSourceFactory;

    @Autowired
    private CheckErrorDataRepository checkErrorDataRepository;

    @Autowired
    private IDppQualityTaskService iDppQualityTaskService;

    @Autowired
    private IDppQualityTaskObjService iDppQualityTaskObjService;

    @Autowired
    private IDppQualityTaskEvaluateService iDppQualityTaskEvaluateService;

    @Autowired
    private IDppQualityLogService iDppQualityLogService;

    @Autowired
    private IDppEvaluateLogService iDppEvaluateLogService;

    @Resource
    @Lazy
    private IDaDatasourceQualityService iDaDatasourceQualityService;

    @Autowired
    @Qualifier("threadPoolTaskExecutor")
    private ThreadPoolTaskExecutor qualityTaskExecutor;

    @Autowired
    private IRedisService redisService;
    // Local file path prefix
    private static String prefixUrl;

    @Value("${file.job.log.qualitytask_prefix_url}")
    private void setPrefixUrl(String prefixUrl) {
        this.prefixUrl = prefixUrl;
    }


    @Override
    public void executeTask(String taskId) {
        String key = "executeQualityTask-" + taskId;
        String status = redisService.get(key);
        if ("1".equals(status)) {
            throw new ServiceException("quality.error.task.running", "Previous task is still running, please try again later");
        }
        redisService.set(key, "1", 1200);

        try {
            qualityTaskExecutor.submit(() -> executeQualityTask(taskId, key));
        } catch (RuntimeException e) {
            redisService.set(key, "3", 300);
            throw e;
        }
    }

    public void executeQualityTask(String taskId, String key) {
        HttpTaskLogger logger = null;
        Long taskLogId = null;
        boolean success = false;
        try {
            logger = new HttpTaskLogger(prefixUrl, "taskLog-" + IdUtil.simpleUUID() + ".txt");
            logger.log(MessageUtils.messageEn("quality.log.task.start"));
            DppQualityTaskRespVO task = iDppQualityTaskService.getDppQualityTaskById(JSONUtils.convertToLong(taskId));
            if (task == null) {
                logger.log(MessageUtils.messageEn("quality.log.task.query.empty"));
                return;
            }
            String batch = DateUtil.format(new Date(), "yyyyMMddHHmmss");
            logger.log(MessageUtils.messageEn("quality.log.batch.generate", batch));
            DppQualityLogSaveReqVO request = new DppQualityLogSaveReqVO(task);
            request.setPath(logger.getFilePath());
            taskLogId = iDppQualityLogService.createDppQualityLog(request);
            if (taskLogId == null) {
                throw new IllegalStateException("Missing quality log ID");
            }
            logger.log(MessageUtils.messageEn("quality.log.log.created", taskLogId));
            success = executeRules(taskId, taskLogId, batch, logger);
        } catch (Exception e) {
            log.error("Quality task {} failed", taskId, e);
            if (logger != null) {
                logger.log(MessageUtils.messageEn("quality.log.rule.execute.fail"));
            }
        } finally {
            boolean recorded = false;
            try {
                if (taskLogId != null) {
                    updateQualityLog(taskLogId, success ? "0" : "1");
                    recorded = true;
                }
            } finally {
                try {
                    redisService.set(key, success && recorded ? "2" : "3", 300);
                } finally {
                    if (logger != null) {
                        logger.log(MessageUtils.messageEn("quality.log.task.end"));
                        logger.close();
                    }
                }
            }
        }
    }

    private boolean executeRules(String taskId, Long taskLogId, String batch, HttpTaskLogger logger) {
        logger.log(MessageUtils.messageEn("quality.log.datasource.list.start"));
        List<DppQualityTaskObjDO> qualityTaskObjDOList = iDppQualityTaskObjService.getDppQualityTaskObjList(taskId);
        if (CollectionUtils.isEmpty(qualityTaskObjDOList)) {
            logger.log(MessageUtils.messageEn("quality.log.datasource.list.empty"));
            return false;
        }
        logger.log(MessageUtils.messageEn("quality.log.datasource.list.count", qualityTaskObjDOList.size()));

        logger.log(MessageUtils.messageEn("quality.log.group.start"));
        Map<Long, List<Long>> groupIdsByDatasourceId = groupIdsByDatasourceId(qualityTaskObjDOList);
        logger.log(MessageUtils.messageEn("quality.log.group.end", groupIdsByDatasourceId.size()));
        boolean complete = groupIdsByDatasourceId.values().stream().mapToInt(List::size).sum() == qualityTaskObjDOList.size();
        int expected = 0;
        int completed = 0;
        for (Map.Entry<Long, List<Long>> entry : groupIdsByDatasourceId.entrySet()) {
            Long datasourceId = entry.getKey();
            List<Long> idList = entry.getValue();

            try {
                List<DppQualityTaskEvaluateDO> rules = iDppQualityTaskEvaluateService.getDppQualityTaskEvaluateList(idList);
                if (CollectionUtils.isEmpty(rules)) {
                    complete = false;
                    logger.log(MessageUtils.messageEn("quality.log.rule.execute.fail"));
                    continue;
                }
                expected += rules.size();
                Set<Long> covered = rules.stream().map(DppQualityTaskEvaluateDO::getObjId).collect(Collectors.toSet());
                if (!covered.containsAll(idList)) {
                    complete = false;
                }
                DaDatasourceDO datasource = iDaDatasourceQualityService.getDaDatasourceById(datasourceId);
                if (datasource == null) {
                    logger.log(MessageUtils.messageEn("quality.log.datasource.fetch.fail", datasourceId));
                    continue;
                }
                DbQueryProperty property = new DbQueryProperty(datasource.getDatasourceType(), datasource.getIp(),
                        datasource.getPort(), datasource.getDatasourceConfig());
                DbQuery dbQuery = dataSourceFactory.createDbQuery(property);
                if (!dbQuery.valid()) {
                    logger.log(MessageUtils.messageEn("quality.log.datasource.connection.fail"));
                    continue;
                }
                for (DppQualityTaskEvaluateDO evaluation : rules) {
                    try {
                        QualityRuleEntity rule = new QualityRuleEntity(evaluation);
                        rule.setTaskLogId(taskLogId);
                        List<DbColumn> columns = dbQuery.getTableColumns(property, rule.getTableName());
                        if (CollectionUtils.isEmpty(columns)) {
                            logger.log(MessageUtils.messageEn("quality.log.rule.columns.fail"));
                            continue;
                        }
                        rule.setShowErrorColumns(columns.stream().map(DbColumn::getColName).collect(Collectors.toList()));
                        rule.setDaDatasourceById(datasource);
                        QualityCheckResult result = new RuleExecutorTask(rule, batch, dbQuery, qualitySqlGenerateFactory,
                                mongoTemplate, logger, iDppEvaluateLogService).call();
                        if (result == null || result.getErrorMessage() != null || result.getTotalCount() == null
                                || result.getErrorCount() == null) {
                            logger.log(MessageUtils.messageEn("quality.log.rule.execute.fail"));
                            continue;
                        }
                        completed++;
                        logger.log(MessageUtils.messageEn("quality.log.rule.done"));
                    } catch (Exception e) {
                        logger.log(MessageUtils.messageEn("quality.log.rule.exception", evaluation.getId(), e.getMessage()));
                    }
                }
            } catch (Exception e) {
                complete = false;
                logger.log(MessageUtils.messageEn("quality.log.datasource.connection.error", e.getMessage()));
            }
        }
        logger.log(MessageUtils.messageEn("quality.log.rules.summary", completed, expected));
        return complete && expected > 0 && completed == expected;
    }

    public static Map<Long, List<Long>> groupIdsByDatasourceId(List<DppQualityTaskObjDO> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyMap();
        }

        return list.stream()
                .filter(obj -> obj.getDatasourceId() != null && obj.getId() != null)
                .collect(Collectors.groupingBy(
                        DppQualityTaskObjDO::getDatasourceId,
                        Collectors.mapping(DppQualityTaskObjDO::getId, Collectors.toList())
                ));
    }


    /**
     * Update data quality log status (only update successFlag and end time)
     * @param id log ID
     * @param successFlag status flag (1: success, 2: failure)
     */
    public void updateQualityLog(Long id, String successFlag) {
        DppQualityLogSaveReqVO vo = new DppQualityLogSaveReqVO();
        vo.setId(id);
        vo.setSuccessFlag(successFlag);
        vo.setEndTime(DateUtil.date());

        if (iDppQualityLogService.updateDppQualityLog(vo) != 1) {
            throw new IllegalStateException("Failed to finalize quality log " + id);
        }
    }

//
//    public void executeTask2(QualityRuleEntity taskId) {
// // 1. Query task details (simulation or from task table)
// // Contains data source information, table names, task batches, etc.
//        String batch = DateUtil.format(new Date(), "yyyyMMddHHmmss");
//
// // 2. Query quality rules (executable)
////        List<QualityRuleEntity> rules = qualityRuleService.getRulesByTaskId(taskId);
//        List<QualityRuleEntity> rules =new ArrayList<>();
//        rules.add(taskId);
//        if (CollectionUtils.isEmpty(rules)) {
//            return;
//        }
//
//        ExecutorService executor = Executors.newFixedThreadPool(5);
//
//        List<Future<QualityCheckResult>> futures = new ArrayList<>();
//        for (QualityRuleEntity rule : rules) {
//            DaDatasourceDO daDatasourceById = iDaDatasourceQualityService.getDaDatasourceById(JSONUtils.convertToLong(rule.getDataId()));
//            rule.setDaDatasourceById(daDatasourceById);
//            futures.add(executor.submit(new RuleExecutorTask(rule, batch, qualitySqlGenerateFactory, mongoTemplate,dataSourceFactory)));
//        }
//
//        try {
//            for (Future<QualityCheckResult> future : futures) {
//                QualityCheckResult result = future.get();
//                System.out.println(result.toString());
// //Save the result report, expandable logic
//            }
//        } catch (Exception e) {
//            e.printStackTrace();
//        } finally {
//            executor.shutdown();
//        }
//    }



    @Override
    public ValidationSqlResult generateValidationValidDataSql(QualityRuleQueryReqDTO queryReqDTO) {
        DaDatasourceDO daDatasourceById = iDaDatasourceQualityService.getDaDatasourceById(JSONUtils.convertToLong(queryReqDTO.getDataId()));
        if (daDatasourceById == null){
            throw new ServiceException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
        }
        DbQueryProperty dbQueryProperty = new DbQueryProperty(
                daDatasourceById.getDatasourceType(),
                daDatasourceById.getIp(),
                daDatasourceById.getPort(),
                daDatasourceById.getDatasourceConfig()
        );
        DbQuery dbQuery;
        try {
            dbQuery = dataSourceFactory.createDbQuery(dbQueryProperty);
            if (!dbQuery.valid()) {
                throw new DataQueryException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");            }
        }catch (Exception e){
            throw new DataQueryException("db.error.datasource.realtime.error", "Error establishing real-time datasource connection!");
        }
        List<DbColumn> tableColumns = dbQuery.getTableColumns(dbQueryProperty, queryReqDTO.getTableName());
        List<String> showErrorColumns = tableColumns.stream()
                .map(DbColumn::getColName)
                .collect(Collectors.toList());
        ValidationSqlResult validationSqlResult = new ValidationSqlResult();
        //Store parameters
        validationSqlResult.setShowErrorColumns(tableColumns);

        QualitySqlGenerator generator = qualitySqlGenerateFactory.getGenerator(queryReqDTO.getRuleType());
        QualityRuleEntity rule = new QualityRuleEntity(queryReqDTO);
        rule.setShowErrorColumns(showErrorColumns);
        rule.setDaDatasourceById(daDatasourceById);
        String checkSql = generator.generateValidDataSql(rule,queryReqDTO.getLimit(),queryReqDTO.getOffset());
        // 2. Execute SQL
        try (Connection conn = dbQuery.getConnection();
             Statement stmt = conn.createStatement()) {
            List<JSONObject> errorList = new ArrayList<>();
            try (ResultSet rs = stmt.executeQuery(checkSql)) {
                while (rs.next()) {
                    JSONObject row = new JSONObject();
                    for (String col : rule.getShowErrorColumns()) {
                        row.put(col, rs.getObject(col));
                    }
                    errorList.add(row);
                }
            }
            validationSqlResult.setDataList(errorList);
        }catch (Exception e){
            throw new DataQueryException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
        }

        validationSqlResult.setLimit(queryReqDTO.getLimit());
        validationSqlResult.setOffset(queryReqDTO.getOffset());
        validationSqlResult.setPageNum(queryReqDTO.getPageNum());
        validationSqlResult.setPageSize(queryReqDTO.getPageSize());
        return validationSqlResult;
    }

    @Override
    public ValidationSqlResult generateValidationErrorDataSql(QualityRuleQueryReqDTO queryReqDTO) {
        DaDatasourceDO daDatasourceById = iDaDatasourceQualityService.getDaDatasourceById(JSONUtils.convertToLong(queryReqDTO.getDataId()));
        if (daDatasourceById == null){
            throw new ServiceException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
        }
        DbQueryProperty dbQueryProperty = new DbQueryProperty(
                daDatasourceById.getDatasourceType(),
                daDatasourceById.getIp(),
                daDatasourceById.getPort(),
                daDatasourceById.getDatasourceConfig()
        );
        DbQuery dbQuery;
        try {
            dbQuery = dataSourceFactory.createDbQuery(dbQueryProperty);
            if (!dbQuery.valid()) {
                throw new DataQueryException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");            }
        }catch (Exception e){
            throw new DataQueryException("db.error.datasource.realtime.error", "Error establishing real-time datasource connection!");
        }
        List<DbColumn> tableColumns = dbQuery.getTableColumns(dbQueryProperty, queryReqDTO.getTableName());
        List<String> showErrorColumns = tableColumns.stream()
                .map(DbColumn::getColName)
                .collect(Collectors.toList());
        ValidationSqlResult validationSqlResult = new ValidationSqlResult();
        validationSqlResult.setShowErrorColumns(tableColumns);

        QualitySqlGenerator generator = qualitySqlGenerateFactory.getGenerator(queryReqDTO.getRuleType());
        QualityRuleEntity rule = new QualityRuleEntity(queryReqDTO);
        //Store parameters
        rule.setShowErrorColumns(showErrorColumns);
        rule.setDaDatasourceById(daDatasourceById);
        String checkSql = generator.generateErrorSql(rule);
        // 2. Execute SQL
        try (Connection conn = dbQuery.getConnection();
             Statement stmt = conn.createStatement()) {
            List<JSONObject> errorList = new ArrayList<>();
            try (ResultSet rs = stmt.executeQuery(checkSql)) {
                while (rs.next()) {
                    JSONObject row = new JSONObject();
                    for (String col : rule.getShowErrorColumns()) {
                        row.put(col, rs.getObject(col));
                    }
                    String reason = generator.errorReason(rs);
                    if (reason != null) row.put("DQ_REASON", reason);
                    errorList.add(row);
                }
            }
            validationSqlResult.setDataList(errorList);
        }catch (Exception e){
            throw new DataQueryException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
        }
        return validationSqlResult;
    }

//    @Override
//    public Page<CheckErrorData> pageErrorData(PageRequest of,  CheckErrorDataReqDTO checkErrorDataReqDTO) {
//        CheckErrorData person =  this.convertFrom(checkErrorDataReqDTO);
//        Example<CheckErrorData> example = Example.of(person);
//        Page<CheckErrorData> page = checkErrorDataRepository.findAll(example, of);
// System.out.println("Total number of items: " + page.getTotalElements());
// System.out.println("Total number of pages: " + page.getTotalPages());
//        page.getContent().forEach(s -> {
//            s.setJsonData(JSONObject.parseObject(s.getDataJsonStr()));
//        });
//        return page;
//    }
//
//    public static CheckErrorData convertFrom(CheckErrorDataReqDTO dto) {
//        CheckErrorData data = new CheckErrorData();
//        data.setReportId(dto.getReportId());
//
//        if (dto.getRepair() != null){
//            data.setRepair(dto.getRepair());
//        }
//
//
//
//        return data;
//    }

    @Override
    public Page<CheckErrorData> pageErrorData(PageRequest pageRequest, CheckErrorDataReqDTO dto) {
        Query query = new Query();

        query.addCriteria(Criteria.where("reportId").is(dto.getReportId()));


        // data_json subfield conditions
        Map<String, Object> keyWordData = dto.getKeyWordData();
        if (keyWordData != null && !keyWordData.isEmpty()) {
            List<Criteria> orCriteriaList = new ArrayList<>();
            for (Map.Entry<String, Object> entry : keyWordData.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (value != null && StringUtils.isNotBlank(value.toString())) {
                    orCriteriaList.add(Criteria.where("json_data." + key)
                            .regex(Pattern.compile(Pattern.quote(value.toString()), Pattern.CASE_INSENSITIVE)));
                }
            }
            if (!orCriteriaList.isEmpty()) {
                query.addCriteria(new Criteria().orOperator(orCriteriaList.toArray(new Criteria[0])));
            }
        }
        // Pagination information
        long total = mongoTemplate.count(query, CheckErrorData.class);
        query.with(Sort.by("_id").ascending());
        List<CheckErrorData> content = mongoTemplate.find(query.with(pageRequest), CheckErrorData.class);
        content.forEach(s -> {
            s.setJsonData(JSONObject.parseObject(s.getDataJsonStr()));
        });

        return new PageImpl<>(content, pageRequest, total);
    }

    @Override
    public boolean updateErrorData(CheckErrorDataReqDTO dto) {
        if (StringUtils.isBlank(dto.getReportId())) {
            return false;
        }

        String updateType = dto.getUpdateType();
        if (updateType == null) {
            return false;
        }

        Query query = new Query();
        query.addCriteria(Criteria.where("reportId").is(dto.getReportId()));

        Update update = new Update();

        switch (updateType) {
            case "1": // Modify only the selected record in this report.
                Map<String, Object> oldData = dto.getOldData();
                Map<String, Object> changes = dto.getKeyWordData();
                if (oldData == null || oldData.get("id") == null || changes == null || changes.isEmpty()) {
                    return false;
                }
                query.addCriteria(Criteria.where("id").is(oldData.get("id")));
                CheckErrorData stored = mongoTemplate.findOne(query, CheckErrorData.class);
                if (stored == null || stored.getDataJsonStr() == null
                        || !stored.getDataJsonStr().equals(oldData.get("dataJsonStr"))) {
                    return false;
                }
                JSONObject original = JSONObject.parseObject(stored.getDataJsonStr());
                if (original == null || original.isEmpty() || !original.keySet().containsAll(changes.keySet())) {
                    return false;
                }
                return updatePhysicalTable(dto, stored, RepairJournal.target(original, changes));

            case "2": // Modify remarks
                if (dto.getId() == null) {
                    return false;
                }
                query.addCriteria(Criteria.where("id").is(dto.getId())); // Mongo primary key
                update.set("remark", dto.getRemark() == null ? "" : dto.getRemark());
                break;

            case "3":
                if (CollectionUtils.isEmpty(dto.getErrorDataId()) || dto.getErrorDataId().size() > 500) {
                    return false;
                }
                Set<String> ids = new HashSet<>(dto.getErrorDataId());
                if (ids.size() != dto.getErrorDataId().size() || ids.stream().anyMatch(StringUtils::isBlank)) {
                    return false;
                }
                return ignoreBatch(dto.getReportId(), ids);

            default:
                return false;
        }

        UpdateResult result = mongoTemplate.updateFirst(query, update, CheckErrorData.class);
        return result.getMatchedCount() == 1 && result.getModifiedCount() == 1;
    }

    // Standalone MongoDB has no multi-document transactions. Reserve eligible issues
    // before changing repair, and release only the rows owned by this request.
    private boolean ignoreBatch(String report, Set<String> ids) {
        String token = java.util.UUID.randomUUID().toString();
        Query free = Query.query(Criteria.where("reportId").is(report).and("id").in(ids)
                .and("repair").nin(1, 2).and("repair_state").nin("PENDING", "CONFLICT")
                .and("ignore_batch").exists(false));
        Query owned = Query.query(Criteria.where("reportId").is(report).and("ignore_batch").is(token));
        boolean complete = false;
        try {
            UpdateResult claimed = mongoTemplate.updateMulti(free, new Update().set("ignore_batch", token), CheckErrorData.class);
            if (claimed.getModifiedCount() != ids.size()) return false;
            UpdateResult applied = mongoTemplate.updateMulti(owned, new Update().set("repair", 2), CheckErrorData.class);
            complete = applied.getModifiedCount() == ids.size();
            return complete;
        } finally {
            if (!complete) {
                Query partial = Query.query(Criteria.where("reportId").is(report).and("ignore_batch").is(token).and("repair").is(2));
                mongoTemplate.updateMulti(partial, new Update().set("repair", 0), CheckErrorData.class);
            }
            mongoTemplate.updateMulti(owned, new Update().unset("ignore_batch"), CheckErrorData.class);
        }
    }

    private boolean updatePhysicalTable(CheckErrorDataReqDTO dto, CheckErrorData stored, String target) {
        // Resolve the target from the saved evaluation, not just the browser payload.
        DppEvaluateLogDO report = iDppEvaluateLogService.getDppEvaluateLogById(JSONUtils.convertToLong(dto.getReportId()));
        if (report == null || StringUtils.isBlank(report.getEvaluateId()) || StringUtils.isBlank(report.getColumnName())
                || StringUtils.isBlank(report.getTableName()) || !report.getTableName().equalsIgnoreCase(dto.getTableName())) {
            return false;
        }
        DppQualityTaskEvaluateDO rule = iDppQualityTaskEvaluateService.getDppQualityTaskEvaluateById(
                JSONUtils.convertToLong(report.getEvaluateId()));
        DppQualityTaskObjDO object = rule == null ? null : iDppQualityTaskObjService.getDppQualityTaskObjById(rule.getObjId());
        if (object == null || object.getDatasourceId() == null || !object.getDatasourceId().equals(dto.getDatasourceId())
                || !report.getTableName().equalsIgnoreCase(object.getTableName())) {
            return false;
        }
        Set<String> editable = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String column : report.getColumnName().split(",")) {
            editable.add(column.trim());
        }
        if (!editable.containsAll(dto.getKeyWordData().keySet())) {
            return false;
        }
        DaDatasourceDO datasource = iDaDatasourceQualityService.getDaDatasourceById(object.getDatasourceId());
        if (datasource == null) {
            return false;
        }
        DbQueryProperty property = repairProperty(datasource);
        String attempt = UUID.randomUUID().toString();
        RepairJournal journal = new RepairJournal(mongoTemplate, dto.getReportId(),
                stored.getId(), attempt, buildFullTableName(property, object.getTableName()),
                property.getDbType(), stored.getDataJsonStr(), target);
        try (Connection connection = dataSourceFactory.createDbQuery(property).getConnection()) {
            return journal.write(connection, dto.getKeyWordData(), object.getDatasourceId(), object.getTableName());
        } catch (SQLException | RuntimeException e) {
            // An ambiguous commit remains PENDING until a fresh connection observes the row.
            log.warn("Quality repair {} for report {} requires verification ({})",
                    attempt, report.getId(), e.getClass().getSimpleName());
            return false;
        }
    }

    private DbQueryProperty repairProperty(DaDatasourceDO source) {
        return new DbQueryProperty(source.getDatasourceType(), source.getIp(),
                source.getPort(), source.getDatasourceConfig());
    }

    @org.springframework.scheduling.annotation.Scheduled(
            fixedDelayString = "${qdata.quality.repair.interval-ms:60000}",
            initialDelayString = "${qdata.quality.repair.interval-ms:60000}")
    public void reconcileRepairs() {
        if (mongoTemplate == null) return;
        Date cutoff = new Date(System.currentTimeMillis() - 60000);
        Query due = Query.query(Criteria.where("repair_state").is("PENDING").and("repair_checked").lt(cutoff))
                .with(Sort.by("repair_checked").ascending()).limit(50);
        for (CheckErrorData doc : mongoTemplate.find(due, CheckErrorData.class)) {
            Query claim = Query.query(Criteria.where("id").is(doc.getId()).and("repair_state").is("PENDING")
                    .and("repair_attempt").is(doc.getRepairAttempt()).and("repair_checked").lt(cutoff));
            try {
                if (mongoTemplate.updateFirst(claim, new Update().set("repair_checked", new Date()),
                        CheckErrorData.class).getModifiedCount() != 1) continue;
                DaDatasourceDO source = iDaDatasourceQualityService.getDaDatasourceById(doc.getRepairSource());
                if (source == null) {
                    log.warn("Missing source for repair {}", doc.getRepairAttempt());
                    continue;
                }
                DbQueryProperty property = repairProperty(source);
                RepairJournal journal = new RepairJournal(mongoTemplate, doc.getReportId(), doc.getId(),
                        doc.getRepairAttempt(), buildFullTableName(property, doc.getRepairTable()),
                        property.getDbType(), doc.getDataJsonStr(), doc.getRepairTarget());
                try (Connection connection = dataSourceFactory.createDbQuery(property).getConnection()) {
                    journal.reconcile(connection);
                }
            } catch (SQLException | RuntimeException e) {
                log.warn("Quality repair {} pending retry ({})", doc.getRepairAttempt(), e.getClass().getSimpleName());
            }
        }
    }

    public static String buildFullTableName(DbQueryProperty property, String tableName) {
        String type = property.getDbType();
        String table = quoteIdentifier(type, tableName);
        if (StringUtils.isBlank(property.getDbName())) {
            return table;
        }
        String database = quoteIdentifier(type, property.getDbName());
        if (DbType.SQL_SERVER.getDb().equalsIgnoreCase(type)) {
            String schema = StringUtils.isBlank(property.getSid()) ? "" : quoteIdentifier(type, property.getSid());
            return database + "." + schema + "." + table;
        }
        return database + "." + table;
    }

    static String quoteIdentifier(String type, String name) {
        if (DbType.SQL_SERVER.getDb().equalsIgnoreCase(type)) {
            return "[" + name.replace("]", "]]") + "]";
        }
        if (DbType.DM8.getDb().equalsIgnoreCase(type)) {
            return "\"" + name.toUpperCase(Locale.ROOT).replace("\"", "\"\"") + "\"";
        }
        return "`" + name.replace("`", "``") + "`";
    }

    @Override
    public String generateDataCheck(QualityRuleQueryReqDTO queryReqDTO) {
        DaDatasourceDO daDatasourceById = iDaDatasourceQualityService.getDaDatasourceById(JSONUtils.convertToLong(queryReqDTO.getDataId()));
        if (daDatasourceById == null) {
            throw new ServiceException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
        }
        DbQueryProperty dbQueryProperty = new DbQueryProperty(
                daDatasourceById.getDatasourceType(),
                daDatasourceById.getIp(),
                daDatasourceById.getPort(),
                daDatasourceById.getDatasourceConfig()
        );
        DbQuery dbQuery;
        try {
            dbQuery = dataSourceFactory.createDbQuery(dbQueryProperty);
            if (!dbQuery.valid()) {
                throw new DataQueryException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
            }
        } catch (Exception e) {
            throw new DataQueryException("db.error.datasource.realtime.error", "Error establishing real-time datasource connection!");
        }

        CharacterValidationGenerator characterValidationGenerator = new CharacterValidationGenerator();


        QualityRuleEntity rule = new QualityRuleEntity(queryReqDTO);
        rule.setDaDatasourceById(daDatasourceById);
        String checkSql = characterValidationGenerator.generateDataCheckSql(rule, queryReqDTO.getInputValue());

        // Execute SQL and get the first row and first column (0/1)
        try (Connection conn = dbQuery.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(checkSql)) {


            if (rs.next()) {
                Object val = rs.getObject(1);
                // Uniformly returns the string "0" / "1"
                return val == null ? "0" : String.valueOf(val);
            }
            return "0";
        } catch (Exception e) {
            throw new DataQueryException("db.error.datasource.realtime.fail", "Failed to establish real-time datasource connection!");
        }
    }
}
