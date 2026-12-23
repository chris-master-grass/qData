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

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import tech.qiantong.qdata.common.database.DataSourceFactory;
import tech.qiantong.qdata.common.database.DbQuery;
import tech.qiantong.qdata.common.database.constants.DbQueryProperty;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.common.database.core.DbColumn;
import tech.qiantong.qdata.common.utils.spring.SpringUtils;
import tech.qiantong.qdata.quality.controller.qa.vo.DppQualityTaskRespVO;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.qa.DppQualityTaskEvaluateDO;
import tech.qiantong.qdata.quality.dal.dataobject.qa.DppQualityTaskObjDO;
import tech.qiantong.qdata.quality.service.datasource.IDaDatasourceQualityService;
import tech.qiantong.qdata.quality.service.qa.*;
import tech.qiantong.qdata.quality.utils.quality.QualitySqlGenerateFactory;
import tech.qiantong.qdata.quality.utils.quality.enums.CharacterValidationGenerator;
import tech.qiantong.qdata.redis.service.IRedisService;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;

import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class QualityTaskExecutorServiceImplTest {
    private final QualityTaskExecutorServiceImpl executor = new QualityTaskExecutorServiceImpl();
    private final IDppQualityLogService logs = mock(IDppQualityLogService.class);
    private final IDppEvaluateLogService evaluations = mock(IDppEvaluateLogService.class);
    private final IDppQualityTaskEvaluateService rules = mock(IDppQualityTaskEvaluateService.class);
    private final IRedisService redis = mock(IRedisService.class);
    private final DbQuery query = mock(DbQuery.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final ResultSet counts = mock(ResultSet.class);
    private final ResultSet details = mock(ResultSet.class);
    private final Object previousPath = ReflectionTestUtils.getField(QualityTaskExecutorServiceImpl.class, "prefixUrl");
    private final Object previousFactory = ReflectionTestUtils.getField(SpringUtils.class, "beanFactory");

    @BeforeEach
    void setup(@TempDir Path temp) throws Exception {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/quality-messages");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("messageSource", messages);
        new SpringUtils().postProcessBeanFactory(beans);
        setField(QualityTaskExecutorServiceImpl.class, "prefixUrl", temp.toString());
        IDppQualityTaskService tasks = mock(IDppQualityTaskService.class);
        IDppQualityTaskObjService objects = mock(IDppQualityTaskObjService.class);
        IDaDatasourceQualityService sources = mock(IDaDatasourceQualityService.class);
        DataSourceFactory db = mock(DataSourceFactory.class);
        QualitySqlGenerateFactory generators = mock(QualitySqlGenerateFactory.class);
        setField(executor, "iDppQualityTaskService", tasks);
        setField(executor, "iDppQualityTaskObjService", objects);
        setField(executor, "iDppQualityTaskEvaluateService", rules);
        setField(executor, "iDaDatasourceQualityService", sources);
        setField(executor, "dataSourceFactory", db);
        setField(executor, "qualitySqlGenerateFactory", generators);
        setField(executor, "iDppQualityLogService", logs);
        setField(executor, "iDppEvaluateLogService", evaluations);
        setField(executor, "redisService", redis);
        setField(executor, "mongoTemplate", mongo);
        DppQualityTaskRespVO task = new DppQualityTaskRespVO();
        task.setId(1L);
        when(tasks.getDppQualityTaskById(1L)).thenReturn(task);
        when(logs.createDppQualityLog(any())).thenReturn(9L);
        when(logs.updateDppQualityLog(any())).thenReturn(1);
        when(evaluations.createDppEvaluateLog(any())).thenReturn(7L);
        DppQualityTaskObjDO obj = new DppQualityTaskObjDO();
        obj.setId(2L);
        obj.setDatasourceId(3L);
        when(objects.getDppQualityTaskObjList("1")).thenReturn(Collections.singletonList(obj));
        DaDatasourceDO source = new DaDatasourceDO();
        source.setDatasourceType(DbType.MYSQL.getDb());
        source.setDatasourceConfig("{\"username\":\"test\",\"password\":\"test\",\"dbname\":\"sample\"}");
        when(sources.getDaDatasourceById(3L)).thenReturn(source);
        when(db.createDbQuery(any())).thenReturn(query);
        when(query.valid()).thenReturn(true);
        DbColumn column = mock(DbColumn.class);
        when(column.getColName()).thenReturn("code");
        when(query.getTableColumns(any(DbQueryProperty.class), eq("sample")))
                .thenReturn(Collections.singletonList(column));
        when(generators.getGenerator("CHARACTER_VALIDATION")).thenReturn(new CharacterValidationGenerator());
        when(generators.getGenerator("INVALID")).thenThrow(new IllegalStateException());
        Connection conn = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        when(query.getConnection()).thenReturn(conn);
        when(conn.createStatement()).thenReturn(stmt);
        when(stmt.executeQuery(startsWith("SELECT COUNT"))).thenReturn(counts);
        when(stmt.executeQuery(startsWith("SELECT *"))).thenReturn(details);
        when(counts.next()).thenReturn(true);
        when(counts.getObject("totalCount")).thenReturn(1);
        when(counts.getObject("errorCount")).thenReturn(1);
        when(details.next()).thenReturn(true, false);
    }

    @AfterEach
    void restore() {
        setField(QualityTaskExecutorServiceImpl.class, "prefixUrl", previousPath);
        setField(SpringUtils.class, "beanFactory", previousFactory);
    }

    private void run(boolean success, String... strategies) {
        List<DppQualityTaskEvaluateDO> list = new ArrayList<>();
        for (String strategy : strategies) {
            DppQualityTaskEvaluateDO rule = new DppQualityTaskEvaluateDO();
            rule.setId((long) list.size() + 1);
            rule.setObjId(2L);
            rule.setRuleType(strategy);
            rule.setEvaColumn("code");
            rule.setTableName("sample");
            rule.setRule("{\"regex\":\"^[A-Z]+$\"}");
            list.add(rule);
        }
        when(rules.getDppQualityTaskEvaluateList(Collections.singletonList(2L))).thenReturn(list);
        executor.executeQualityTask("1", "test");
        verify(logs).updateDppQualityLog(argThat(log -> log.getId() == 9L
                && (success ? "0" : "1").equals(log.getSuccessFlag()) && log.getEndTime() != null));
        verify(redis).set("test", success ? "2" : "3", 300);
    }

    @Test
    void problemRowsAreNotExecutionFailures() {
        run(true, "CHARACTER_VALIDATION");
        verify(mongo).save(any(), eq("quality_error_data"));
    }

    @Test
    void failedRuleDoesNotHideBehindLaterSuccess() {
        run(false, "INVALID", "CHARACTER_VALIDATION");
        verify(evaluations).createDppEvaluateLog(any());
    }

    @Test
    void emptyPlanFails() {
        run(false);
    }

    @Test
    void connectionFailureFailsTask() {
        when(query.valid()).thenReturn(false);
        run(false, "CHARACTER_VALIDATION");
        verifyNoInteractions(evaluations);
    }

    @Test
    void allRulesFailEvenWhenExceptionHasNoMessage() {
        run(false, "INVALID");
        verifyNoInteractions(evaluations);
    }

    @Test
    void mismatchedDetailsFailBeforeSavingEvaluation() throws SQLException {
        when(counts.getObject("errorCount")).thenReturn(0);
        run(false, "CHARACTER_VALIDATION");
        verifyNoInteractions(evaluations);
    }

    @Test
    void lostDetailsFailTask() {
        when(mongo.save(any(), eq("quality_error_data"))).thenThrow(new IllegalStateException("offline"));
        run(false, "CHARACTER_VALIDATION");
        verify(mongo).save(any(), eq("quality_error_data"));
    }
}
