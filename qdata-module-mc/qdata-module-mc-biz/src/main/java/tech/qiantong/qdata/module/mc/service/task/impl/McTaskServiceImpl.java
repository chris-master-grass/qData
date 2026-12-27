package tech.qiantong.qdata.module.mc.service.task.impl;

import cn.hutool.core.date.DateUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.github.yulichang.wrapper.MPJLambdaWrapper;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import tech.qiantong.qdata.common.constant.HttpStatus;
import tech.qiantong.qdata.common.constant.ScheduleConstants;
import tech.qiantong.qdata.common.core.domain.BatchDeleteCheck;
import tech.qiantong.qdata.common.core.domain.entity.SysUser;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.database.DataSourceFactory;
import tech.qiantong.qdata.common.database.DbQuery;
import tech.qiantong.qdata.common.database.constants.DbQueryProperty;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.common.database.core.DbColumn;
import tech.qiantong.qdata.common.database.core.DbName;
import tech.qiantong.qdata.common.database.core.DbTable;
import tech.qiantong.qdata.common.database.exception.DataQueryException;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import tech.qiantong.qdata.module.att.api.sourceSystem.dto.AttSourceSystemRespDTO;
import tech.qiantong.qdata.module.att.api.sourceSystem.service.IAttSourceSystemApiService;
import tech.qiantong.qdata.module.da.api.datasource.dto.DaDatasourceRespDTO;
import tech.qiantong.qdata.module.da.api.service.asset.IDaDatasourceApiService;
import tech.qiantong.qdata.module.mc.api.service.task.IMcTaskApiService;
import tech.qiantong.qdata.module.mc.controller.admin.metadata.vo.*;
import tech.qiantong.qdata.module.mc.controller.admin.task.vo.*;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McColumnDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McDbDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.task.McTaskDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.task.McTaskInstanceDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.task.McTaskSchedulerDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.task.McTaskScopeDO;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McColumnMapper;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McDbMapper;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McTableMapper;
import tech.qiantong.qdata.module.mc.dal.mapper.task.McTaskMapper;
import tech.qiantong.qdata.module.mc.enums.CollectionScopeEnum;
import tech.qiantong.qdata.module.mc.enums.SchedulerStatusEnum;
import tech.qiantong.qdata.module.mc.service.columnLog.IMcColumnLogService;
import tech.qiantong.qdata.module.mc.service.metadata.IMcColumnService;
import tech.qiantong.qdata.module.mc.service.metadata.IMcDbService;
import tech.qiantong.qdata.module.mc.service.metadata.IMcTableService;
import tech.qiantong.qdata.module.mc.service.metadata.dialect.DatabaseDialect;
import tech.qiantong.qdata.module.mc.service.metadata.dialect.DatabaseDialectFactory;
import tech.qiantong.qdata.module.mc.service.scheduler.McTaskDolphinSchedulerService;
import tech.qiantong.qdata.module.mc.service.scheduler.McTaskQuartzService;
import tech.qiantong.qdata.module.mc.service.tableColumnRelLog.IMcTableColumnRelLogService;
import tech.qiantong.qdata.module.mc.service.tableLog.IMcTableLogService;
import tech.qiantong.qdata.module.mc.service.task.*;
import tech.qiantong.qdata.module.system.service.ISysUserService;
import tech.qiantong.qdata.redis.service.IRedisService;

import javax.annotation.Resource;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Collection task Service business layer processing
 *
 * @author qdata
 * @date 2025-12-16
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class McTaskServiceImpl extends ServiceImpl<McTaskMapper, McTaskDO> implements IMcTaskService, IMcTaskApiService {
    @Resource
    private McTaskMapper mcTaskMapper;

    @Resource
    private IMcTaskSchedulerService mcTaskSchedulerService;
    @Resource
    private IMcTaskScopeService mcTaskScopeService;
    @Resource
    private IDaDatasourceApiService daDatasourceApiService;
    @Resource
    private IMcTaskInstanceService mcTaskInstanceService;
    @Resource
    private IMcTaskInstanceLogService mcTaskInstanceLogService;

    @Autowired
    @Lazy
    private DataSourceFactory dataSourceFactory;

    @Resource
    @Lazy
    private IRedisService redisService;

    //External api
    @Resource
    @Lazy
    private IMcDbService mcDbService;
    @Resource
    private IMcTableService mcTableService;
    @Resource
    private IMcColumnService mcColumnService;

    @Resource
    private McDbTxService mcDbTxService;
    @Resource
    private McTableTxService mcTableTxService;
    @Resource
    private McTaskDolphinSchedulerService mcTaskDolphinSchedulerService;
    @Resource
    private McTaskQuartzService mcTaskQuartzService;

    @Resource
    private IMcTableLogService mcTableLogService;
    @Resource
    private IMcColumnLogService mcColumnLogService;
    @Resource
    private IMcTableColumnRelLogService mcTableColumnRelLogService;
    @Resource
    private McDbMapper mcDbMapper;
    @Resource
    private McTableMapper mcTableMapper;
    @Resource
    private McColumnMapper mcColumnMapper;
    @Resource
    private ISysUserService sysUserService;
    @Resource
    private IAttSourceSystemApiService attSourceSystemApiService;


    @Override
    public boolean existsBySourceSystemName(String sourceSystemName) {
        return mcTaskMapper.existsBySourceSystemName(sourceSystemName);
    }


    @Override
    public PageResult<McTaskDO> getMcTaskPage(McTaskPageReqVO pageReqVO) {
        PageResult<McTaskDO> mcTaskDOPageResult = mcTaskMapper.selectPage(pageReqVO);

        List<McTaskDO> rows = mcTaskDOPageResult.getRows();

        if (CollectionUtils.isEmpty(rows)) {
            return mcTaskDOPageResult;
        }

        // FIXME (user query to avoid circular query, temporary solution) uses Map to cache user information to avoid repeated queries
        Map<Long, SysUser> userCache = Maps.newHashMap();
        for (McTaskDO row : rows) {
            // Get the creator’s mobile phone number
            Long creatorId = row.getCreatorId();
            if (creatorId != null && !userCache.containsKey(creatorId)) {
                SysUser sysUser = sysUserService.selectUserById(creatorId);
                if (sysUser != null) {
                    userCache.put(creatorId, sysUser);
                }
            }
            SysUser creatorUser = userCache.get(creatorId);
            if (creatorUser != null) {
                row.setCreatePhoneNumber(creatorUser.getPhonenumber());
            }

            McTaskInstanceDO mcTaskInstanceByTaskId = mcTaskInstanceService.getMcTaskInstanceByTaskId(row.getId());
            if (mcTaskInstanceByTaskId != null) {
                row.setLastExecuteTime(DateUtil.format(mcTaskInstanceByTaskId.getCreateTime(), "yyyy-MM-dd HH:mm:ss"));
            }

        }
        mcTaskDOPageResult.setRows(rows);

        return mcTaskDOPageResult;
    }

    @Override
    public Long createMcTask(McTaskSaveReqVO createReqVO) {
        new CollectionPolicy(createReqVO.getCollectionMode(),createReqVO.getObjectTypes(),createReqVO.getSyncActions(),createReqVO.getMissingAction());
        daDatasourceApiService.getDatabaseListByDatasourceId(createReqVO.getDatasourceId());
        // Verify whether tasks are repeated
        validateDuplicateTask(createReqVO, null);

        McTaskDO dictType = BeanUtils.toBean(createReqVO, McTaskDO.class);
        if (StringUtils.isEmpty(dictType.getStatus())) {
            dictType.setStatus(SchedulerStatusEnum.DISABLED.getValue());
        }
        mcTaskMapper.insert(dictType);
        Long id = dictType.getId();

        String taskCode;
        Long schedulerId;
        // Create the Quartz scheduler.
        if (ScheduleConstants.QUARTZ.equals(createReqVO.getScheduler())) {
            schedulerId = mcTaskQuartzService.createSchedulerQuartz(dictType);
            taskCode = String.valueOf(schedulerId);
        } else {
            // Create a DolphinScheduler task definition
            taskCode = mcTaskDolphinSchedulerService.createTaskDefinition(dictType.getName(), id);
            // Online tasks first (DolphinScheduler requirements: only online tasks can create a scheduler)
            mcTaskDolphinSchedulerService.onlineTask(taskCode);
            // Create scheduler
            schedulerId = mcTaskDolphinSchedulerService.createScheduler(taskCode, dictType.getCronExpression());
        }

        //Store scheduling information
        McTaskSchedulerSaveReqVO schedulerSaveReqVO = new McTaskSchedulerSaveReqVO(dictType);
        schedulerSaveReqVO.setJobId(String.valueOf(schedulerId));
        schedulerSaveReqVO.setTaskCode(taskCode);
        schedulerSaveReqVO.setScheduler(StringUtils.isEmpty(createReqVO.getScheduler()) ? ScheduleConstants.DOLPHINSCHEDULER : createReqVO.getScheduler());
        schedulerSaveReqVO.setStatus(SchedulerStatusEnum.DISABLED.getValue());
        mcTaskSchedulerService.createMcTaskScheduler(schedulerSaveReqVO);

        if (StringUtils.equals("1", createReqVO.getCollectionScope())) {
            List<McTaskScopeSaveReqVO> scopeSaveReqVOS = createReqVO.getScopeSaveReqVOS();
            for (McTaskScopeSaveReqVO scopeSaveReqVO : scopeSaveReqVOS) {
                scopeSaveReqVO.setTaskId(id);
                mcTaskScopeService.createMcTaskScope(scopeSaveReqVO);
            }
        }

        return dictType.getId();
    }

    @Override
    public int updateMcTask(McTaskSaveReqVO updateReqVO) {
        new CollectionPolicy(updateReqVO.getCollectionMode(),updateReqVO.getObjectTypes(),updateReqVO.getSyncActions(),updateReqVO.getMissingAction());
        // Verify whether the task is repeated (excluding the current task itself)
        validateDuplicateTask(updateReqVO, updateReqVO.getId());

        // 1. Update collection tasks
        McTaskDO updateObj = BeanUtils.toBean(updateReqVO, McTaskDO.class);
        int rows = mcTaskMapper.updateById(updateObj);

        // 2. Query scheduling information
        McTaskSchedulerDO scheduler = mcTaskSchedulerService.getMcTaskSchedulerBytaskId(updateObj.getId());
        if (scheduler != null) {
            // 3. Only update when there are changes
            McTaskSchedulerSaveReqVO schedulerSaveReqVO = new McTaskSchedulerSaveReqVO();
            schedulerSaveReqVO.setId(scheduler.getId());

            boolean needUpdate = false;

            // cron expression
            String cronExpression = updateReqVO.getCronExpression();
            if (StringUtils.isNotEmpty(cronExpression) && !StringUtils.equals(cronExpression, scheduler.getCronExpression())) {
                schedulerSaveReqVO.setCronExpression(cronExpression);

                // Get task encoding (from schedule)
                String taskCode = scheduler.getTaskCode();

                if (ScheduleConstants.QUARTZ.equals(scheduler.getScheduler())) {
                    mcTaskQuartzService.updateScheduleQuartz(updateObj, scheduler, cronExpression);
                } else if (StringUtils.isNotEmpty(taskCode)) {
                    // Update the DolphinScheduler scheduler
                    Long newSchedulerId = mcTaskDolphinSchedulerService.updateScheduler(
                            Long.parseLong(scheduler.getJobId()), taskCode, cronExpression);
                    schedulerSaveReqVO.setJobId(String.valueOf(newSchedulerId));
                }
                needUpdate = true;
            }

            // Scheduling status
            String schedulerStatus = updateReqVO.getSchedulerStatus();
            if (StringUtils.isNotEmpty(schedulerStatus) && !StringUtils.equals(schedulerStatus, scheduler.getStatus())) {
                schedulerSaveReqVO.setStatus(schedulerStatus);
                needUpdate = true;
            }

            // 4. Store only when there are changes
            if (needUpdate) {
                // 老数据或老前端没有传 scheduler 时，默认还是走原来的 DS 逻辑。
                schedulerSaveReqVO.setScheduler(scheduler.getScheduler());
                mcTaskSchedulerService.updateMcTaskScheduler(schedulerSaveReqVO);
            }

        }

        if (StringUtils.equals("1", updateReqVO.getCollectionScope())) {
            //Delete
            mcTaskScopeService.removeMcTaskScopeBytaskId(updateObj.getId());
            //New
            List<McTaskScopeSaveReqVO> scopeSaveReqVOS = updateReqVO.getScopeSaveReqVOS();
            for (McTaskScopeSaveReqVO scopeSaveReqVO : scopeSaveReqVOS) {
                scopeSaveReqVO.setId(null);
                scopeSaveReqVO.setTaskId(updateObj.getId());
                mcTaskScopeService.createMcTaskScope(scopeSaveReqVO);
            }
        }
        return rows;
    }

    @Override
    public int removeMcTask(Collection<Long> idList) {
        for (Long id : idList) {
            McTaskSchedulerDO scheduler = mcTaskSchedulerService.getMcTaskSchedulerBytaskId(id);
            McTaskDO task = mcTaskMapper.selectById(id);

            // Offline tasks and schedulers first
            if (task != null && scheduler != null && StringUtils.isNotEmpty(scheduler.getTaskCode())) {
                if (ScheduleConstants.QUARTZ.equals(scheduler.getScheduler())) {
                    Long jobId = Long.valueOf(scheduler.getJobId());
                    mcTaskQuartzService.offlineSchedulerOnlyQuartz(jobId);
                    mcTaskQuartzService.deleteSchedulerQuartz(jobId);
                } else {
                    try {
                        Long schedulerId = StringUtils.isNotEmpty(scheduler.getJobId()) ?
                                Long.parseLong(scheduler.getJobId()) : null;
                        mcTaskDolphinSchedulerService.offlineTaskAndScheduler(scheduler.getTaskCode(), schedulerId);
                    } catch (Exception e) {
                        log.warn("Failed to take task offline, taskId={}", id, e);
                    }

                    // Delete task
                    try {
                        mcTaskDolphinSchedulerService.deleteTask(scheduler.getTaskCode());
                    } catch (Exception e) {
                        log.warn("Failed to delete the DolphinScheduler task, taskId={}", id, e);
                    }
                }
            }
        }
        // Delete collection tasks in batches
        return mcTaskMapper.deleteBatchIds(idList);
    }

    @Override
    public BatchDeleteCheck<Long> batchDeleteCheck(List<Long> list) {
        int cannotDeleteCount = 0;
        List<Long> canDeleteIds = new ArrayList<>();
        for (Long id : list) {
            McTaskRespVO mcTaskByIdNew = this.getMcTaskByIdNew(id);
            if (StringUtils.equals("1", mcTaskByIdNew.getStatus())
                    || StringUtils.equals("1", mcTaskByIdNew.getSchedulerStatus())) {
                cannotDeleteCount++;
                continue;
            }
            canDeleteIds.add(id);
        }
        return new BatchDeleteCheck<>(cannotDeleteCount, canDeleteIds);
    }


    @Override
    public McTaskDO getMcTaskById(Long id) {
        MPJLambdaWrapper<McTaskDO> lambdaWrapper = new MPJLambdaWrapper();

        lambdaWrapper.selectAll(McTaskDO.class)
                .select("t5.NICK_NAME AS personChargeName")
                .leftJoin("SYSTEM_USER t5 ON t.LEADER = t5.USER_ID AND t5.DEL_FLAG = '0'")
                .eq(McTaskDO::getId, id);

        return mcTaskMapper.selectOne(lambdaWrapper);
    }

    @Override
    public McTaskRespVO getMcTaskByIdNew(Long id) {
        McTaskRespVO bean = BeanUtils.toBean(this.getMcTaskById(id), McTaskRespVO.class);

        McTaskSchedulerDO scheduler = mcTaskSchedulerService.getMcTaskSchedulerBytaskId(id);
        if (scheduler != null) {
            bean.setCronExpression(scheduler.getCronExpression());
            bean.setSchedulerStatus(scheduler.getStatus());
            bean.setJobId(scheduler.getJobId());
            bean.setScheduler(scheduler.getScheduler());
            bean.setTaskCode(scheduler.getTaskCode());  // Get taskCode from schedule
        }

        List<McTaskScopeDO> mcTaskScopeDOS = mcTaskScopeService.getMcTaskScopeListBytaskId(id);
        bean.setScopeSaveReqVOS(mcTaskScopeDOS);

        DaDatasourceRespDTO mcDatasourceById = daDatasourceApiService.getDatasourceById(bean.getDatasourceId());
        bean.setDatasourceDO(mcDatasourceById);

        McTaskInstanceDO mcTaskInstanceByTaskId = mcTaskInstanceService.getMcTaskInstanceByTaskId(id);
        if (mcTaskInstanceByTaskId != null) {
            bean.setLastExecuteTime(DateUtil.format(mcTaskInstanceByTaskId.getCreateTime(), "yyyy-MM-dd HH:mm:ss"));
        }

        return bean;
    }

    @Override
    public List<McTaskDO> getMcTaskList() {
        return mcTaskMapper.selectList();
    }

    @Override
    public Map<Long, McTaskDO> getMcTaskMap() {
        List<McTaskDO> mcTaskList = mcTaskMapper.selectList();
        return mcTaskList.stream().collect(Collectors.toMap(McTaskDO::getId, mcTaskDO -> mcTaskDO,
                // Keep existing values
                (existing, replacement) -> existing));
    }


    /**
     * Import collection task data
     *
     * @param importExcelList collection task data list
     * @param isUpdateSupport Whether to update support, if it already exists, update the data
     * @param operName        operating user
     * @return result
     */
    @Override
    public String importMcTask(List<McTaskRespVO> importExcelList, boolean isUpdateSupport, String operName) {
        if (StringUtils.isNull(importExcelList) || importExcelList.size() == 0) {
            throw new ServiceException("mc.error.import.empty", "Import data cannot be empty!");
        }

        int successNum = 0;
        int failureNum = 0;
        List<String> successMessages = new ArrayList<>();
        List<String> failureMessages = new ArrayList<>();

        for (McTaskRespVO respVO : importExcelList) {
            try {
                McTaskDO mcTaskDO = BeanUtils.toBean(respVO, McTaskDO.class);
                Long mcTaskId = respVO.getId();
                if (isUpdateSupport) {
                    if (mcTaskId != null) {
                        McTaskDO existingMcTask = mcTaskMapper.selectById(mcTaskId);
                        if (existingMcTask != null) {
                            mcTaskMapper.updateById(mcTaskDO);
                            successNum++;
                            successMessages.add(MessageUtils.messageEnWithFallback("mc.import.update.success",
                                    "Data update successful, ID {0} {1} record.", mcTaskId,
                                    MessageUtils.messageEnWithFallback("mc.entity.task", "Collection task")));
                        } else {
                            failureNum++;
                            failureMessages.add(MessageUtils.messageEnWithFallback("mc.import.update.fail",
                                    "Data update failed, ID {0} {1} record does not exist.", mcTaskId,
                                    MessageUtils.messageEnWithFallback("mc.entity.task", "Collection task")));
                        }
                    } else {
                        failureNum++;
                        failureMessages.add(MessageUtils.messageEnWithFallback("mc.import.update.id.missing",
                                "Data update failed, record ID does not exist."));
                    }
                } else {
                    QueryWrapper<McTaskDO> queryWrapper = new QueryWrapper<>();
                    queryWrapper.eq("id", mcTaskId);
                    McTaskDO existingMcTask = mcTaskMapper.selectOne(queryWrapper);
                    if (existingMcTask == null) {
                        mcTaskMapper.insert(mcTaskDO);
                        successNum++;
                        successMessages.add(MessageUtils.messageEnWithFallback("mc.import.insert.success",
                                "Data insert successful, ID {0} {1} record.", mcTaskId,
                                MessageUtils.messageEnWithFallback("mc.entity.task", "Collection task")));
                    } else {
                        failureNum++;
                        failureMessages.add(MessageUtils.messageEnWithFallback("mc.import.insert.fail",
                                "Data insert failed, ID {0} {1} record already exists.", mcTaskId,
                                MessageUtils.messageEnWithFallback("mc.entity.task", "Collection task")));
                    }
                }
            } catch (Exception e) {
                failureNum++;
                String errorMsg = MessageUtils.messageEnWithFallback("mc.import.error.detail",
                        "Data import failed, error: {0}", e.getMessage());
                failureMessages.add(errorMsg);
                log.error(errorMsg, e);
            }
        }
        StringBuilder resultMsg = new StringBuilder();
        if (failureNum > 0) {
            String failureDetails = String.join("<br/>", failureMessages);
            resultMsg.append(MessageUtils.messageEnWithFallback("mc.import.result.fail",
                    "Import failed! {0} records have incorrect format, errors:<br/>{1}",
                    failureNum, failureDetails));
            throw new ServiceException("mc.error.import.fail", resultMsg.toString(), resultMsg.toString());
        } else {
            resultMsg.append(MessageUtils.messageEnWithFallback("mc.import.result.success",
                    "All data imported successfully! Total: {0} records.", successNum));
        }
        return resultMsg.toString();
    }

    @Override
    public List<McTaskScopeDO> getRealtimeMcTaskScopeList(Long id) {
        List<DbName> dbNameList = daDatasourceApiService.getDatabaseListByDatasourceId(id);
        List<McTaskScopeDO> taskScopeDOList = new ArrayList<>();

        if (CollectionUtils.isEmpty(dbNameList)) {
            return taskScopeDOList;
        }

        for (DbName dbName : dbNameList) {
            List<DbName> children = dbName.getChildren();
            if (CollectionUtils.isNotEmpty(children)) {
                for (DbName child : children) {
                    McTaskScopeDO mcTaskScopeDO = new McTaskScopeDO();
                    mcTaskScopeDO.setDbName(dbName.getDbName());
                    mcTaskScopeDO.setSchemaName(child.getDbName());
                    taskScopeDOList.add(mcTaskScopeDO);
                }
            } else {
                McTaskScopeDO mcTaskScopeDO = new McTaskScopeDO();
                mcTaskScopeDO.setDbName(dbName.getDbName());
                taskScopeDOList.add(mcTaskScopeDO);
            }
        }
        return taskScopeDOList;
    }

    @Override
    public Map<String, Object> updateReleaseJobTask(McTaskSaveReqVO mcTask) {
        McTaskRespVO mcTaskByIdNew = this.getMcTaskByIdNew(mcTask.getId());
        String status = mcTaskByIdNew.getStatus();
        if (StringUtils.equals(status, mcTask.getStatus())) {
            return new HashMap<>();
        }

        if (StringUtils.equals("0", mcTask.getStatus()) && StringUtils.equals("1", mcTaskByIdNew.getSchedulerStatus())) {
            throw new ServiceException(MessageUtils.messageEn("mc.error.scheduler.online.first"));
        }

        McTaskDO updateObj = new McTaskDO();
        updateObj.setId(mcTask.getId());
        updateObj.setStatus(mcTask.getStatus());

        int rows = mcTaskMapper.updateById(updateObj);

        Map<String, Object> result = new HashMap<>();
        result.put("rows", rows);
        return result;
    }

    @Override
    public Map<String, Object> updateReleaseSchedule(McTaskSaveReqVO mcTask) {
        McTaskRespVO mcTaskByIdNew = this.getMcTaskByIdNew(mcTask.getId());
        String schedulerStatus = mcTaskByIdNew.getSchedulerStatus();
        if (SchedulerStatusEnum.getByValue(mcTask.getStatus())==null ||
                (SchedulerStatusEnum.isEnabled(mcTask.getStatus()) && !SchedulerStatusEnum.isEnabled(mcTaskByIdNew.getStatus())))
            throw new ServiceException("请先发布采集任务并检查调度状态");
        if (StringUtils.equals(schedulerStatus, mcTask.getStatus())) {
            return new HashMap<>();
        }

        // Get scheduler information
        McTaskSchedulerDO scheduler = mcTaskSchedulerService.getMcTaskSchedulerBytaskId(mcTask.getId());

        if (scheduler == null || StringUtils.isEmpty(scheduler.getJobId())) throw new ServiceException("未绑定调度任务");
        if (StringUtils.isNotEmpty(scheduler.getTaskCode())) {
            Long schedulerId = StringUtils.isNotEmpty(scheduler.getJobId()) ?
                    Long.parseLong(scheduler.getJobId()) : null;

            // Offline scheduler (disable scheduled triggering)
            if (SchedulerStatusEnum.isDisabled(mcTask.getStatus())) {
                if (ScheduleConstants.QUARTZ.equals(scheduler.getScheduler())) {
                    mcTaskQuartzService.offlineSchedulerOnlyQuartz(schedulerId);
                } else
                    mcTaskDolphinSchedulerService.offlineSchedulerOnly(schedulerId);
            }

            // Online scheduler (enable scheduled triggering)
            if (SchedulerStatusEnum.isEnabled(mcTask.getStatus())) {
                if (ScheduleConstants.QUARTZ.equals(scheduler.getScheduler())) {
                    mcTaskQuartzService.onlineSchedulerOnlyQuartz(schedulerId);
                } else
                    mcTaskDolphinSchedulerService.onlineSchedulerOnly(schedulerId);
            }
        }

        McTaskSchedulerSaveReqVO updateReqVO = new McTaskSchedulerSaveReqVO();
        updateReqVO.setTaskId(mcTask.getId());
        updateReqVO.setStatus(mcTask.getStatus());
        mcTaskSchedulerService.updateReleaseSchedule(updateReqVO);

        return new HashMap<>();
    }

    @Override
    public Map<String, Object> runJobOnce(McTaskSaveReqVO mcTask) {
        String redisKey = buildRunLockKey(mcTask.getId());
        if (!checkTaskRunLock(redisKey)) {
            throw new RuntimeException(MessageUtils.messageEn("mc.error.task.running"));
        }
        // FIXME records the person who used redis to solve the problem once
        redisService.set(redisKey + ":creatorId", mcTask.getCreatorId().toString(), 60 * 60 * 12);
        redisService.set(redisKey + ":createBy", mcTask.getCreateBy().toString(), 60 * 60 * 12);

        McTaskRespVO mcTaskByIdNew = this.getMcTaskByIdNew(mcTask.getId());

        // Use DolphinScheduler to execute tasks immediately
        if (mcTaskByIdNew != null) {
            // Get taskCode from scheduling information
            McTaskSchedulerDO scheduler = mcTaskSchedulerService.getMcTaskSchedulerBytaskId(mcTask.getId());
            if (scheduler != null && StringUtils.isNotEmpty(scheduler.getTaskCode())) {
                if (ScheduleConstants.QUARTZ.equals(scheduler.getScheduler())) {
                    mcTaskQuartzService.startTaskQuartz(Long.valueOf(scheduler.getJobId()));
                } else {
                    mcTaskDolphinSchedulerService.startTask(scheduler.getTaskCode());
                }
            }
        }

        return new HashMap<>();
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean runDaDiscoveryTask(Long taskId) {
        return runDaDiscoveryTask(taskId, null);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean runDaDiscoveryTask(Long taskId, Long workflowInstanceId) {
        String redisKey = buildRunLockKey(taskId);
        McTaskRespVO task = loadTask(taskId);
        // Only serialize admission. Never hold a task row lock while contacting the source.
        McTaskInstanceDO instance = mcTableTxService.runInNewTx(() ->
                claimRun(task, workflowInstanceId, redisKey));
        if ("9".equals(instance.getStatus())) return true;
        Long instanceId = instance.getId();

        // ⚠️ Start here: logs must be ensured
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.task.start"));

        try {
            TableProcessResult tableProcessResult = executeTaskSafely(task, instance);

            if (tableProcessResult == null) throw new IllegalStateException("采集未返回运行结果");
            Long addCount = tableProcessResult.getAddCount();
            Long delCount = tableProcessResult.getDelCount();
            Long updateCount = tableProcessResult.getUpdateCount();
            instance.setAddCount(addCount);
            instance.setDelCount(delCount);
            instance.setUpdateCount(updateCount);
            instance.setTotalCount(tableProcessResult.getTotalCount());
            instance.setSuccessCount(tableProcessResult.getSuccessCount());
            instance.setFailCount(tableProcessResult.getTotalCount() - tableProcessResult.getSuccessCount());

            if (StringUtils.equals("2", task.getCollectType())) {
                if ((addCount != null && addCount != 0L)
                        || (delCount != null && delCount != 0L)
                        || (updateCount != null && updateCount != 0L)) {
                    instance.setValidFlag(Boolean.TRUE);
                }
            }
            if (instance.getFailCount() != null && instance.getFailCount() > 0) {
                throw new IllegalStateException("Incomplete metadata collection");
            }
            markSuccess(instance);
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.task.success"));
            return true;
        } catch (Exception e) {
            markFail(instance, e);
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.task.failed", e.getMessage()));
            return false;
        } finally {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.task.summary", instance.getTotalCount(), instance.getSuccessCount(), instance.getFailCount(), instance.getDuration()));
            finalizeTask(redisKey, instance);
        }
    }

    private String buildRunLockKey(Long taskId) {
        // Unify the prefix to avoid key conflicts with other modules
        return "mc:task:run:" + taskId;
    }

    private McTaskRespVO loadTask(Long taskId) {
        McTaskRespVO task = this.getMcTaskByIdNew(taskId);
        if (task == null) {
            throw new DataQueryException("mc.error.collection.task.notfound",
                    "Collection task does not exist, taskId={0}", taskId);
        }
        return task;
    }

    private boolean checkTaskRunLock(String redisKey) {
        String status = redisService.get(redisKey);
        if (StringUtils.isNotBlank(status) && "1".equals(status)) {
            return false;
        }
        return true;
    }

    private McTaskInstanceDO claimRun(McTaskRespVO task, Long workflowId, String redisKey) {
        Long taskId = task.getId();
        if (mcTaskMapper.selectOne(new QueryWrapper<McTaskDO>().eq("id",taskId).last("FOR UPDATE")) == null)
            throw new IllegalStateException("采集任务不存在");
        McTaskInstanceDO run = workflowId == null ? null : mcTaskInstanceService.getOne(
                new QueryWrapper<McTaskInstanceDO>().eq("task_id",taskId).eq("workflow_instance_id",workflowId));
        if (run != null && "9".equals(run.getStatus())) return run;
        if (!checkTaskRunLock(redisKey) || mcTaskInstanceService.count(new QueryWrapper<McTaskInstanceDO>()
                .eq("task_id",taskId).eq("status","1")
                .ge("start_time",new Date(System.currentTimeMillis() - java.util.concurrent.TimeUnit.HOURS.toMillis(12)))) > 0) {
            throw new IllegalStateException(MessageUtils.messageEn("mc.error.task.running"));
        }
        if (run == null) {
            run = createTaskInstance(task);
            run.setWorkflowInstanceId(workflowId);
            mcTaskInstanceService.createMcTaskInstance(run);
        } else {
            // Reuse the internal id so the per-table snapshot key still recognizes committed tables.
            run.setStatus("1");
            run.setFailCause("");
            run.setStartTime(new Date());
            run.setEndTime(null);
            run.setDuration(0L);
            if (!mcTaskInstanceService.update(new LambdaUpdateWrapper<McTaskInstanceDO>()
                    .eq(McTaskInstanceDO::getId,run.getId()).set(McTaskInstanceDO::getEndTime,null)
                    .set(McTaskInstanceDO::getStatus,"1").set(McTaskInstanceDO::getFailCause,"")
                    .set(McTaskInstanceDO::getStartTime,run.getStartTime()).set(McTaskInstanceDO::getDuration,0L)))
                throw new IllegalStateException("采集重试登记失败");
        }
        redisService.set(redisKey, "1", 60 * 60 * 12);
        return run;
    }

    private McTaskInstanceDO createTaskInstance(McTaskRespVO task) {
        McTaskInstanceDO instance = McTaskInstanceDO.builder()
                .taskId(task.getId())
                .sourceSystemId(task.getSourceSystemId())
                .sourceSystemName(task.getSourceSystemName())
                .collectionMode(task.getCollectionMode())
                .collectionScope(task.getCollectionScope())
                .status("1")
                .successCount(0L)
                .failCount(0L)
                .totalCount(0L)
                .addCount(0L)
                .delCount(0L)
                .updateCount(0L)
                .startTime(new Date())
                .validFlag(Boolean.TRUE)
                .delFlag(Boolean.FALSE)
                .build();
        String creatorId = redisService.get(buildRunLockKey(task.getId()) + ":creatorId");
        String createBy = redisService.get(buildRunLockKey(task.getId()) + ":createBy");
        instance.setDescription(StringUtils.isNotEmpty(creatorId) ? "MANUAL" :
                ("QUARTZ".equals(task.getScheduler()) ? "QUARTZ" : "CALLBACK"));
        instance.setCreateBy(StringUtils.isNotEmpty(createBy) ? createBy : "System Collection Task");
        instance.setCreatorId(StringUtils.isNotEmpty(creatorId) ? Long.parseLong(creatorId) : 1L);

        String collectType = task.getCollectType();
        if (StringUtils.equals("2", collectType)) {
            instance.setValidFlag(Boolean.FALSE);
        }

        return instance;
    }

    private void safeLog(Long instanceId, Long taskId, String msg) {
        try {
            mcTaskInstanceLogService.taskInstanceLogAppend(instanceId, taskId, msg);
        } catch (Exception e) {
            // ⚠️ Only local logs are allowed when logging fails, and will never be thrown again to avoid overwriting business exceptions.
            log.error("Failed to write task instance log: instanceId={}, msg={}", instanceId, msg, e);
        }
    }


    private void markSuccess(McTaskInstanceDO instance) {
        instance.setStatus("9");
        instance.setEndTime(new Date());
        instance.setDuration((instance.getEndTime().getTime() - instance.getStartTime().getTime()) / 1000);
        if (!mcTaskInstanceService.updateById(instance)) throw new IllegalStateException("采集状态未提交");
    }


    private void markFail(McTaskInstanceDO instance, Exception e) {
        instance.setStatus("2");
        instance.setFailCause(e.getMessage());
        instance.setEndTime(new Date());
        instance.setDuration((instance.getEndTime().getTime() - instance.getStartTime().getTime()) / 1000);
        if (!mcTaskInstanceService.updateById(instance)) throw new IllegalStateException("采集状态未提交");
    }

    private void finalizeTask(String redisKey, McTaskInstanceDO instance) {
        safeLog(instance.getId(), instance.getTaskId(), "FINALIZE_SESSION");
        safeLog(instance.getId(), instance.getTaskId(), MessageUtils.messageEn("mc.log.task.end"));
        redisService.delete(redisKey + ":creatorId");
        redisService.delete(redisKey + ":createBy");
        redisService.set(redisKey, "2", 300);
    }

    private DaDatasourceRespDTO prepareDatasource(McTaskRespVO task, McTaskInstanceDO instance) {

        Long taskId = task.getId();
        Long instanceId = instance.getId();

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.fetch.datasource"));

        Long datasourceId = task.getDatasourceId();
        if (datasourceId == null) {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.datasource.id.null"));
            throw new DataQueryException(MessageUtils.messageEn("mc.error.datasource.id.empty"));
        }

        DaDatasourceRespDTO datasource;
        try {
            datasource = daDatasourceApiService.getDatasourceById(datasourceId);
        } catch (Exception e) {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.fetch.datasource.exception", e.getMessage()));
            throw e;
        }

        if (datasource == null) {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.fetch.datasource.failed", datasourceId));
            throw new DataQueryException(MessageUtils.messageEn("mc.error.datasource.query.failed"));
        }

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.fetch.datasource.success", datasourceId));
        return datasource;
    }

    public static boolean isInBlacklist(String input, String blacklist) {
        if (StringUtils.isBlank(blacklist) || StringUtils.isBlank(input)) {
            return false;
        }

        String[] list = blacklist.split(",");

        for (String item : list) {
            String black = item.trim();
            if (input.equalsIgnoreCase(black)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Main process
     *
     * @param task
     * @param instance
     */
    private TableProcessResult executeTaskSafely(McTaskRespVO task, McTaskInstanceDO instance) {

        safeLog(instance.getId(), task.getId(), MessageUtils.messageEn("mc.log.prepare.datasource"));

        DaDatasourceRespDTO datasource = prepareDatasource(task, instance);

        safeLog(instance.getId(), task.getId(), MessageUtils.messageEn("mc.log.load.connection"));


        Long instanceId = instance.getId();
        Long taskId = task.getId();

        String scopeDesc;
        if ("1".equals(task.getCollectionScope())) {
            scopeDesc = MessageUtils.messageEn("mc.log.scope.custom");
        } else if ("2".equals(task.getCollectionScope())) {
            scopeDesc = MessageUtils.messageEn("mc.log.scope.all");
        } else {
            scopeDesc = MessageUtils.messageEn("mc.log.scope.unknown", task.getCollectionScope());
        }
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.parsing.scope", scopeDesc));

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.task.params", scopeDesc, task.getDatasourceId(), task.getSourceSystemName(), task.getSourceSystemId()));

        // 1. According to the collection range, obtain the "library level" range
        List<McTaskScopeDO> databaseScopes;
        if ("2".equalsIgnoreCase(task.getCollectionScope())) {
            // Full volume: Load the database from the data source in real time
            databaseScopes = loadDatabaseScopesFromDatasource(task, instance, datasource);
        } else {
            // Increment: directly use the collection range configured by the task
            databaseScopes = loadDatabaseScopesFromTask(task, instance);
        }
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.scope.count", databaseScopes.size()));

        if (CollectionUtils.isEmpty(databaseScopes)) {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.scope.empty"));
            throw new IllegalStateException("采集范围为空，请检查库范围及读取权限");
        }

        // 2. Library-level comparison (whether to add/change/delete)
        List<McDbSaveReqVO> dbReqDTOList = compareAndRecordDatabaseScope(task, instance, databaseScopes, datasource);

        List<McDbRespVO> mcDbByTaskId = mcDbService.getMcDbByTaskId(taskId);


        Long addCount = 0L;
        Long delCount = 0L;
        Long updateCount = 0L;

        Long totalCount = 0L;
        Long successCount = 0L;
        List<Long> updateTableIds = new ArrayList<>();
        String blacklist = task.getBlacklist();
        safeLog(instanceId, taskId,
                MessageUtils.messageEn("mc.log.blacklist.config",
                        StringUtils.defaultIfBlank(blacklist, MessageUtils.messageEn("mc.log.blacklist.empty"))));

        int dbIndex = 1;
        // 3. Loop through each library
        for (McDbSaveReqVO dbScope : dbReqDTOList) {
            String dbName = dbScope.getDbName();
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.processing", dbIndex++, databaseScopes.size(), dbName, StringUtils.isNotBlank(dbScope.getSchemaName()) ? ", schema=" + dbScope.getSchemaName() : ""));

            //Blacklist
            if (StringUtils.isNotEmpty(blacklist)) {
                if (isInBlacklist(dbName, blacklist)) {
                    safeLog(instanceId, taskId,
                            MessageUtils.messageEn("mc.log.db.skip", dbName,
                                    StringUtils.defaultIfBlank(blacklist, MessageUtils.messageEn("mc.log.blacklist.empty"))));
                    continue;
                }
                safeLog(instanceId, taskId,
                        MessageUtils.messageEn("mc.log.db.pass", dbName,
                                StringUtils.isBlank(blacklist) ? MessageUtils.messageEn("mc.log.blacklist.empty") : ""));
            }

            McDbRespVO matchedDb = findMatchedDb(dbScope, datasource, mcDbByTaskId);
            if (matchedDb == null) {
                Long mcDbId = mcDbTxService.createDbAndCommit(dbScope);
                dbScope.setId(mcDbId);
            } else {
                dbScope.setId(matchedDb.getId());
            }

            DbQueryContext dbQuery = createDbQueryForScope(datasource, dbScope, task, instance);
            try {
                TableProcessResult tableProcessResult = executeSingleDatabase(dbQuery, task, instance, dbScope, datasource);

                if (tableProcessResult != null) {
                    addCount = addCount + tableProcessResult.getAddCount();
                    updateCount = updateCount + tableProcessResult.getUpdateCount();
                    delCount = delCount + tableProcessResult.getDelCount();
                    totalCount = totalCount + tableProcessResult.getTotalCount();
                    successCount = successCount + tableProcessResult.getSuccessCount();
                    if (tableProcessResult.getUpdateTableIds().size() > 0) {
                        updateTableIds.addAll(tableProcessResult.getUpdateTableIds());
                    }
                }
            } finally {
                closeDbQuerySafely(dbQuery, task, instance, dbScope);
            }
        }

        // Update person in charge and responsible department
        mcTableTxService.runInNewTx(() -> this.updateResponsibleInfoForMetadata(task));

        //
        // A removed scope or lost database privilege is not proof of a dropped table.
        return new TableProcessResult(addCount, delCount, updateCount, totalCount, successCount, updateTableIds);

    }

    private Void updateResponsibleInfoForMetadata(McTaskRespVO task) {
        Long leader = task.getLeader();
        Long dept = task.getResponsibleDept();
        LambdaUpdateWrapper<McDbDO> updateDbWrapper = new LambdaUpdateWrapper<>();
        updateDbWrapper.eq(McDbDO::getTaskId, task.getId());

        LambdaUpdateWrapper<McTableDO> updateTbWrapper = new LambdaUpdateWrapper<>();
        updateTbWrapper.eq(McTableDO::getTaskId, task.getId());

        LambdaUpdateWrapper<McColumnDO> updateColWrapper = new LambdaUpdateWrapper<>();
        updateColWrapper.eq(McColumnDO::getTaskId, task.getId());

        boolean hasUpdate = false;
        if (leader != null) {
            updateDbWrapper.set(McDbDO::getBusinessLeader, leader);
            updateTbWrapper.set(McTableDO::getBusinessLeader, leader);
            updateColWrapper.set(McColumnDO::getBusinessLeader, leader);
            hasUpdate = true;
        }
        if (dept != null) {
            updateDbWrapper.set(McDbDO::getResponsibleDept, dept);
            updateTbWrapper.set(McTableDO::getResponsibleDept, dept);
            updateColWrapper.set(McColumnDO::getResponsibleDept, dept);
            hasUpdate = true;
        }

        if (hasUpdate) {
            mcDbMapper.update(null, updateDbWrapper);
            mcTableMapper.update(null, updateTbWrapper);
            mcColumnMapper.update(null, updateColWrapper);
        }
        return null;
    }

    private List<McDbRespVO> findDbsOnlyInResp(List<McTaskScopeDO> databaseScopes, DaDatasourceRespDTO datasource, List<McDbRespVO> mcDbByTaskId) {

        List<McDbRespVO> result = new ArrayList<>();
        if (CollectionUtils.isEmpty(mcDbByTaskId)) {
            return result;
        }

        for (McDbRespVO resp : mcDbByTaskId) {
            boolean exists = false;

            if (CollectionUtils.isNotEmpty(databaseScopes)) {
                for (McTaskScopeDO scope : databaseScopes) {
                    if (Objects.equals(resp.getIp(), datasource.getIp()) && Objects.equals(resp.getPort(), datasource.getPort() == null ? null : datasource.getPort()
                                                                                                                                                 .intValue()) && Objects.equals(resp.getDatasourceConfig(), datasource.getDatasourceConfig()) && Objects.equals(resp.getDbType(), datasource.getDatasourceType()) && Objects.equals(resp.getDbName(), scope.getDbName()) && Objects.equals(resp.getSchemaName(), scope.getSchemaName())) {
                        exists = true;
                        break;
                    }
                }
            }

            if (!exists) {
                result.add(resp);
            }
        }
        return result;
    }

    private McDbRespVO findMatchedDb(McDbSaveReqVO dbScope, DaDatasourceRespDTO datasource, List<McDbRespVO> mcDbByTaskId) {

        if (dbScope == null || CollectionUtils.isEmpty(mcDbByTaskId)) {
            return null;
        }

        McDbRespVO match = null;
        for (McDbRespVO resp : mcDbByTaskId) {
            if (!Objects.equals(resp.getDatasourceId(), datasource.getId())
                    || !Objects.equals(resp.getDbName(), dbScope.getDbName())
                    || !Objects.equals(resp.getSchemaName(), dbScope.getSchemaName())) continue;
            // A connection edit is not a new catalog. Require an explicit, verified rebind.
            if (match != null || !Objects.equals(resp.getIp(), datasource.getIp())
                    || !Objects.equals(resp.getPort(), datasource.getPort() == null ? null : datasource.getPort().intValue())
                    || !Objects.equals(resp.getDatasourceConfig(), datasource.getDatasourceConfig())
                    || !Objects.equals(resp.getDbType(), datasource.getDatasourceType())) {
                throw new IllegalStateException("采集库登记重复或连接已变更，请核对数据源和库范围后重新绑定");
            }
            match = resp;
        }
        return match;
    }

    private DbQueryContext createDbQueryForScope(DaDatasourceRespDTO datasource, McDbSaveReqVO dbScope, McTaskRespVO task, McTaskInstanceDO instance) {
        DbQueryProperty property = new DbQueryProperty(datasource.getDatasourceType(), datasource.getIp(), datasource.getPort(), datasource.getDatasourceConfig());

        // PG / Kingbase Cheku + schema
        if (DbType.KINGBASE8.getDb().equals(property.getDbType()) || DbType.POSTGRE_SQL.getDb()
                .equals(property.getDbType())) {
            property.setDbName(dbScope.getDbName());
            property.setSid(dbScope.getSchemaName());
        }

        DbQuery dbQuery = dataSourceFactory.createDbQuery(property);
        if (!dbQuery.valid()) {
            safeLog(instance.getId(), task.getId(), MessageUtils.messageEn("mc.log.connection.failed", dbScope.getDbName()));
            throw new DataQueryException(MessageUtils.messageEn("mc.error.connection.failed"));
        }

        property.setDbName(dbScope.getDbName());
        property.setSid(dbScope.getSchemaName());
        return new DbQueryContext(dbQuery, property);
    }

    private TableProcessResult executeSingleDatabase(DbQueryContext dbQuery, McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope, DaDatasourceRespDTO datasource) {
        String blacklist = task.getBlacklist();
        boolean notEmptyBlacklist = StringUtils.isNotEmpty(blacklist);
        Long taskId = task.getId();
        Long instanceId = instance.getId();

        Long addCount = 0L;
        Long delCount = 0L;
        Long updateCount = 0L;

        Long totalCount = 0L;
        Long successCount = 0L;


        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.start", dbScope.getDbName(), (StringUtils.isNotBlank(dbScope.getSchemaName()) ? "，schema=" + dbScope.getSchemaName() : "")));

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.snapshot", addCount, updateCount, delCount));

        // 1. Table list (no connection will be established)
        CollectionPolicy policy = policy(task);
        Map<String,String> kinds = new HashMap<>();
        List<DbTable> tables = policy.configured
                ? policy.catalog(dbQuery,dbScope.getDbName(),dbScope.getSchemaName(),kinds)
                : loadTablesByDatabase(dbQuery, task, instance, dbScope);
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.tables.loaded", dbScope.getDbName(), tables.size()));
        if (tables.isEmpty()) {
            // A confirmed empty catalog must not trigger removal of the previous catalog.
            return new TableProcessResult(0L, 0L, 0L, 0L, 0L, new ArrayList<>());
        }
        int size = tables.size();
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.tables.detail", dbScope.getDbName(), (StringUtils.isNotBlank(dbScope.getSchemaName()) ? ", schema=" + dbScope.getSchemaName() : ""), size));
        totalCount = size + totalCount;
        List<McTableRespVO> tableRespDTOList = getMcTableById(task, instance, dbScope);

        // 2. Table-level comparison
        List<McTableSaveReqVO> mcTables = compareAndRecordTables(task, instance, dbScope, tables);


        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.tables.start", mcTables.size()));


        mcTables.forEach(table -> table.setObjectKind(kinds.get(table.getTableName())));
        List<DbColumn> columns = policy.fields ? loadColumnsByTable(dbQuery, task, instance, dbScope) : Collections.emptyList();


        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.columns.loaded", dbScope.getDbName(), columns.size()));


        Map<String, List<DbColumn>> tableColumnMap = columns.stream()
                .collect(Collectors.groupingBy(DbColumn::getTableName));


        List<Long> updateTableIds = new ArrayList<>();
        // 3. Table loop
        for (McTableSaveReqVO table : mcTables) {
            if (notEmptyBlacklist) {
                String dbName = dbScope.getDbName();
                String tableName = table.getTableName();
                String fullTableName = dbName + "." + tableName;
                if (isInBlacklist(fullTableName, blacklist)) {
                    safeLog(instanceId, taskId,
                            MessageUtils.messageEn("mc.log.db.table.skip", fullTableName,
                                    StringUtils.defaultIfBlank(blacklist, MessageUtils.messageEn("mc.log.blacklist.empty"))));
                    totalCount--;
                    continue;
                }

                safeLog(instanceId, taskId,
                        MessageUtils.messageEn("mc.log.db.table.pass", fullTableName,
                                StringUtils.isBlank(blacklist) ? MessageUtils.messageEn("mc.log.blacklist.empty") : ""));

            }

            List<DbColumn> dbColumns = tableColumnMap.get(table.getTableName());
            final List<DbColumn> finalDbColumns;
            if (!policy.fields) {
                finalDbColumns = Collections.emptyList();
            } else if (DbType.HIVE.getDb().equals(dbQuery.getProperty().getDbType()) ||
                    ("VIEW".equals(table.getObjectKind()) && CollectionUtils.isEmpty(dbColumns))) {
                finalDbColumns = dbQuery.getDbQuery().getTableColumns(dbQuery.getProperty(), table.getTableName());
            } else {
                finalDbColumns = dbColumns;
            }

            if (policy.fields && CollectionUtils.isEmpty(finalDbColumns)) {
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.table.fail", table.getTableName(), MessageUtils.messageEn("mc.log.fields.not.obtained")));
                continue;
            }

            try {

                TableProcessResult result = mcTableTxService.runInNewTx(() -> doProcessSingleTable(task, instance, dbScope, table, finalDbColumns));
                if (result != null) {
                    addCount = addCount + result.getAddCount();
                    updateCount = updateCount + result.getUpdateCount();
                    successCount = successCount + result.getSuccessCount();

                    if (result.getUpdateCount() != 0 || result.getAddCount() != 0) {
                        updateTableIds.add(table.getId());
                    }
                }

            } catch (Exception e) {
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.table.fail", table.getTableName(), e.getMessage()));
            }
        }

        //Update library storage size based on sum of table storage sizes
        mcTableTxService.runInNewTx(() -> mcDbMapper.updateStorageSizeById(dbScope.getId()));
        //Update the number of data rows in the database based on the sum of the number of rows in the table
        mcTableTxService.runInNewTx(() -> mcDbMapper.updateDataRowCountById(dbScope.getId()));

        //Update the number of fields in the metadata table
        mcTableTxService.runInNewTx(() -> mcDbMapper.updateColumnCountByDbId(dbScope.getId()));


        List<McTableRespVO> tablesOnlyInResp = findTablesOnlyInResp(mcTables, tableRespDTOList);
        if (notEmptyBlacklist) {
            Iterator<McTableRespVO> iterator = tablesOnlyInResp.iterator();
            while (iterator.hasNext()) {
                McTableRespVO table = iterator.next();

                String dbName = table.getDbName();      // Confirm this field name
                String tableName = table.getTableName();
                String fullName = dbName + "." + tableName;

                // Blacklist judgment
                if (isInBlacklist(fullName, blacklist)) {
                    safeLog(instanceId, taskId,
                            MessageUtils.messageEn("mc.log.db.table.delete.resp", fullName,
                                    StringUtils.defaultIfBlank(blacklist, MessageUtils.messageEn("mc.log.blacklist.empty"))));

                    iterator.remove(); // Safe delete
                }
            }
        }

        // Incomplete collection must not authorize any removal.
        if (!successCount.equals(totalCount)) tablesOnlyInResp.clear();
        Iterator<McTableRespVO> missing = tablesOnlyInResp.iterator();
        while (missing.hasNext()) {
            McTableRespVO old=missing.next();
            if (!"0".equals(old.getStatus()) || !policy.covers(old.getObjectKind()) || "KEEP".equals(policy.missing)) {
                clearMissing(old.getId());
                missing.remove();
            } else if ("CONFIRM".equals(policy.missing) && !Integer.valueOf(2).equals(old.getMissingStatus())) {
                mcTableMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaUpdate(McTableDO.class)
                        .eq(McTableDO::getId,old.getId()).eq(McTableDO::getMissingStatus,0).set(McTableDO::getMissingStatus,1));
                safeLog(instanceId,taskId,"待确认移除元数据 "+old.getTableName());
                missing.remove();
            }
        }
        delCount = delCount + tablesOnlyInResp.size();
        if (CollectionUtils.isNotEmpty(tablesOnlyInResp)) {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.delete.tables", tablesOnlyInResp.size()));
            for (McTableRespVO resp : tablesOnlyInResp) {
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.table.delete", resp.getTableName()));
            }
            List<Long> collect = tablesOnlyInResp.stream().map(a -> a.getId()).collect(Collectors.toList());
            mcTableService.removeMcTable(collect);
        }
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.db.complete", dbScope.getDbName(), addCount, updateCount, delCount, successCount));


        return new TableProcessResult(addCount, delCount, updateCount, totalCount, successCount, updateTableIds);
    }

    private CollectionPolicy policy(McTaskRespVO task) {
        return new CollectionPolicy(task.getCollectionMode(),task.getObjectTypes(),task.getSyncActions(),task.getMissingAction());
    }

    private void clearMissing(Long id) {
        mcTableMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaUpdate(McTableDO.class)
                .eq(McTableDO::getId,id).ne(McTableDO::getMissingStatus,0).set(McTableDO::getMissingStatus,0));
    }

    private TableProcessResult doProcessSingleTable(McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope, McTableSaveReqVO table, List<DbColumn> columns) {
        Long taskId = task.getId();
        Long instanceId = instance.getId();
        Long addCount = 0L;
        Long updateCount = 0L;
        Long successCount = 0L;

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.start", dbScope.getDbName() + "." + table.getTableName()));

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.columns", table.getTableName(), columns.size()));

        CollectionPolicy policy = policy(task);
        if (policy.fields && CollectionUtils.isEmpty(columns)) {
            return null;
        }

        List<McColumnSaveReqVO> columnReqDTOS = policy.fields ? compareAndRecordColumns(task, instance, dbScope, table, columns) : Collections.emptyList();

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.columns.detail", table.getTableName(), columns.size()));

        // Lock and re-read inside this table's transaction. A retry may have an old database-wide list.
        McTableDO current = mcTableMapper.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .lambdaQuery(McTableDO.class).eq(McTableDO::getDbId, table.getDbId())
                .eq(McTableDO::getTaskId, taskId).eq(McTableDO::getTableName, table.getTableName())
                .last("FOR UPDATE"));
        McTableRespVO matched = current == null ? null : BeanUtils.toBean(current, McTableRespVO.class);
        if (current!=null && current.getMissingStatus()!=null && current.getMissingStatus()!=0) clearMissing(current.getId());
        if ((current==null && !policy.add) || (current!=null && !policy.update))
            return new TableProcessResult(0L,0L,1L,new ArrayList<>());
        if (!policy.fields) {
            if (current!=null && mcTableMapper.hasHeaderEvent(current.getId(),instanceId)>0)
                return new TableProcessResult(0L,0L,1L,new ArrayList<>());
            // A table-only scan may refresh the header, never clear previously collected columns.
            if (current==null) {
                table.setColumnCount(0L);
                table.setId(mcTableService.createMcTable(table));
                addCount++;
            } else if (!Objects.equals(current.getTableComment(),table.getTableComment()) ||
                    !Objects.equals(current.getObjectKind(),table.getObjectKind())) {
                table.setId(current.getId());
                if(mcTableMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaUpdate(McTableDO.class)
                        .eq(McTableDO::getId,current.getId()).set(McTableDO::getTableComment,table.getTableComment())
                        .set(McTableDO::getObjectKind,table.getObjectKind()))!=1) throw new IllegalStateException("Table changed");
                updateCount++;
            }
            Long id=current==null ? table.getId() : current.getId();
            boolean changed=current==null || updateCount>0;
            if (changed) {
                mcTableMapper.headerEvent(id,taskId,instanceId,current==null?null:current.getObjectKind(),
                        table.getObjectKind(),current==null?null:current.getTableComment(),table.getTableComment());
            }
            // Never advance the complete snapshot pointer on header-only scans.
            mcTableMapper.observed(id,changed || Integer.valueOf(1).equals(current.getHeaderPending()) ? 1 : 0);
            return new TableProcessResult(addCount,updateCount,1L,new ArrayList<>());
        }
        if (mcTableLogService.hasSnapshot(instanceId, table)) {
            safeLog(instanceId, taskId, "Snapshot already committed: " + table.getTableName());
            return new TableProcessResult(0L, 0L, 1L, new ArrayList<>());
        }
        table.setColumnCount((long) columnReqDTOS.size());
        Map<String, McColumnRespVO> previous = new HashMap<>();
        if (matched != null) {

            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.exist", table.getTableName()));

            table.setId(matched.getId());
            table.setStatus(matched.getStatus());

            List<McColumnRespVO> mcColumnRespDTOList = getMcColumnByTaskId(table, instance, dbScope);

            boolean updated = isTableUpdated(table, matched, columnReqDTOS, mcColumnRespDTOList);
            if (table.getObjectKind()!=null && !table.getObjectKind().equals(current.getObjectKind())) {
                if (current.getObjectKind()!=null) updated=true;
                else mcTableMapper.update(null,com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaUpdate(McTableDO.class)
                        .eq(McTableDO::getId,current.getId()).set(McTableDO::getObjectKind,table.getObjectKind()));
            }
            String indexes = readIndexes(current);
            boolean indexChanged = indexes != null && !StringUtils.defaultString(current.getTbIndex()).equals(indexes);
            if (indexChanged) {
                table.setTbIndex(indexes);
                table.setUpdateMsg(StringUtils.defaultString(table.getUpdateMsg()) + " Index changed");
                if (StringUtils.isBlank(table.getUpdateType())) table.setUpdateType("3");
            }
            if (updated || indexChanged) {

                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.changed", table.getTableName()));

                updateCount++;//11

                table.setVersion(matched.getVersion() == null ? 1 : matched.getVersion() + 1);
                if (mcTableService.updateMcTable(table) != 1) throw new IllegalStateException("Table changed");
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.updated", table.getTableName()));

                for (McColumnRespVO field : mcColumnRespDTOList) {
                    if (previous.put(field.getColumnName(), field) != null)
                        throw new IllegalStateException("Duplicate stored field");
                }
            } else {
                // Old releases had no expected field count. Re-observe once under the table lock,
                // preserving live column IDs, structural version and any existing release pointer.
                if (mcTableLogService.needsBaseline(table) || policy.full || Integer.valueOf(1).equals(current.getHeaderPending())) {
                    table.setVersion(matched.getVersion());
                    table.setUpdateType("0");
                    table.setUpdateMsg(Integer.valueOf(1).equals(current.getHeaderPending()) ? "表头变更后复核字段" :
                            policy.full ? "全量复核表结构" : "首次核验存量表结构");
                    Long baseline = mcTableLogService.createSnapshot(table, instanceId, columnReqDTOS.size());
                    List<McColumnDO> fields = BeanUtils.toBean(mcColumnRespDTOList, McColumnDO.class);
                    fields.forEach(field -> field.setMcTableLogId(baseline));
                    mcColumnLogService.createMcColumnLog(fields);
                    mcTableLogService.verifySnapshot(baseline);
                    safeLog(instanceId, taskId, "Verified baseline " + baseline);
                }
                mcTableMapper.observed(table.getId(),0);
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.unchanged", table.getTableName()));
                successCount++;
                return new TableProcessResult(addCount, updateCount, successCount, new ArrayList<>());
            }

        } else {

            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.new", table.getTableName()));

            table.setTbIndex(readIndexes(BeanUtils.toBean(table, McTableDO.class)));
            Long mcTableId = mcTableService.createMcTable(table);

            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.created", mcTableId, table.getTableName()));

            table.setId(mcTableId);
            addCount++;
            //All fields in the newly added table are set to version 1
            columnReqDTOS.forEach(columnReqDTO -> columnReqDTO.setVersion(1));
        }
        //Add table version change record
        Long mcTableLogId = mcTableLogService.createSnapshot(table, instanceId, columnReqDTOS.size());

        for (McColumnSaveReqVO columnReqDTO : columnReqDTOS) {
            columnReqDTO.setTableId(table.getId());
            columnReqDTO.setMcTableLogId(mcTableLogId);
            columnReqDTO.setTbPartitionKey(table.getPartitionKey());
        }

        List<McColumnDO> saved = syncColumns(table, columnReqDTOS, previous);
        if (saved.size() != columns.size() || saved.stream().anyMatch(c -> c.getId() == null
                || !mcTableLogId.equals(c.getMcTableLogId()))) throw new IllegalStateException("Incomplete field set");
        mcColumnLogService.createMcColumnLog(saved);
        mcTableLogService.verifySnapshot(mcTableLogId);
        mcTableMapper.observed(table.getId(),0);
        safeLog(instanceId, taskId, "Snapshot " + mcTableLogId + ", fields " + saved.size());
        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.table.columns.processed", table.getTableName(), columnReqDTOS.size()));

        successCount++;


        return new TableProcessResult(addCount, updateCount, successCount, new ArrayList<>());
    }


    // Called inside the locked table transaction. Only the collector-owned structural values
    // may change. Preserve field identity, business annotations and classification on refresh.
    private List<McColumnDO> syncColumns(McTableSaveReqVO table, List<McColumnSaveReqVO> fields,
                                         Map<String, McColumnRespVO> previous) {
        List<McColumnDO> saved = new ArrayList<>();
        List<McColumnSaveReqVO> added = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (McColumnSaveReqVO field : fields) {
            if (!seen.add(field.getColumnName())) throw new IllegalStateException("Duplicate observed field");
            McColumnRespVO old = previous.remove(field.getColumnName());
            if (old == null) {
                added.add(field);
                continue;
            }
            int count = mcColumnMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaUpdate(McColumnDO.class)
                    .eq(McColumnDO::getId, old.getId())
                    .eq(McColumnDO::getTableId, table.getId())
                    .eq(McColumnDO::getTaskId, table.getTaskId())
                    .set(McColumnDO::getColumnComment, field.getColumnComment())
                    .set(McColumnDO::getColumnType, field.getColumnType())
                    .set(McColumnDO::getColumnLength, field.getColumnLength())
                    .set(McColumnDO::getColumnPrecision, field.getColumnPrecision())
                    .set(McColumnDO::getColumnScale, field.getColumnScale())
                    .set(McColumnDO::getDefaultValue, field.getDefaultValue())
                    .set(McColumnDO::getPkFlag, field.getPkFlag())
                    .set(McColumnDO::getFkFlag, field.getFkFlag())
                    .set(McColumnDO::getNullableFlag, field.getNullableFlag())
                    .set(McColumnDO::getVersion, field.getVersion()));
            if (count != 1) throw new IllegalStateException("Column changed concurrently");
            McColumnDO row = BeanUtils.toBean(field, McColumnDO.class);
            row.setId(old.getId());
            saved.add(row);
        }
        if (!previous.isEmpty()) {
            int removed = mcColumnMapper.delete(com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery(McColumnDO.class)
                    .eq(McColumnDO::getTableId, table.getId())
                    .eq(McColumnDO::getTaskId, table.getTaskId())
                    .in(McColumnDO::getId, previous.values().stream().map(McColumnRespVO::getId).collect(Collectors.toList())));
            if (removed != previous.size()) throw new IllegalStateException("Incomplete field removal");
        }
        if (!added.isEmpty()) saved.addAll(mcColumnService.createMcColumnList(added));
        return saved;
    }

    private boolean isTableUpdated(McTableSaveReqVO reqTable, McTableRespVO respTable, List<McColumnSaveReqVO> reqColumns, List<McColumnRespVO> respColumns) {

        // 1️⃣ Table comments are inconsistent → Update
        boolean result = false;
        StringBuilder updateMsg = new StringBuilder();
        Set<String> type = new HashSet<>();//Change type collection
        String reqComment = StringUtils.defaultString(reqTable.getTableComment());
        String respComment = StringUtils.defaultString(respTable.getTableComment());
        if (!reqComment.equals(respComment)) {
            result = true;
            updateMsg.append("Table comment changed; previous comment: ")
                    .append(respComment)
                    .append(", new comment: ")
                    .append(reqComment)
                    .append(";\n");
            type.add("1");
        }

        // 2️⃣ The number of fields is inconsistent → Update
        int reqSize = reqColumns == null ? 0 : reqColumns.size();
        int respSize = respColumns == null ? 0 : respColumns.size();
        if (reqSize != respSize) {
            result = true;
        }

        // 3️⃣ Build a Map of respColumns (columnName is unique)
        Map<String, McColumnRespVO> respColumnMap = new HashMap<>();
        if (respColumns != null) {
            for (McColumnRespVO respCol : respColumns) {
                respColumnMap.put(respCol.getColumnName(), respCol);
            }
        }
        Set<String> addColumnNames = new HashSet<>(), updateColumnNames = new HashSet<>(), deleteColumnNames = new HashSet<>();
        // 4️⃣ Loop reqColumns and judge field by field
        if (reqColumns != null) {
            for (McColumnSaveReqVO reqCol : reqColumns) {

                McColumnRespVO respCol = respColumnMap.get(reqCol.getColumnName());

                // Field does not exist → update
                if (respCol == null) {
                    result = true;
                    reqCol.setVersion(1);
                    reqCol.setUpdateType("1");
                    reqCol.setUpdateMsg("New column");
                    addColumnNames.add(reqCol.getColumnName());
                }

                // Field attributes are inconsistent → Update
                if (respCol != null && isColumnUpdated(reqCol, respCol)) {
                    result = true;
                    updateColumnNames.add(reqCol.getColumnName());
                }
            }
        }

        // 5 Check the deleted fields: traverse the original fields to see if they exist in the new field list
        if (respColumns != null) {
            for (McColumnRespVO respCol : respColumns) {
                boolean found = false;
                if (reqColumns != null) {
                    for (McColumnSaveReqVO reqCol : reqColumns) {
                        if (respCol.getColumnName().equals(reqCol.getColumnName())) {
                            found = true;
                            break;
                        }
                    }
                }
                if (!found) {
                    result = true;
                    deleteColumnNames.add(respCol.getColumnName());
                }
            }
        }

        if (!addColumnNames.isEmpty()) {
            type.add("2");
            updateMsg.append("Added: ")
                    .append(addColumnNames.size())
                    .append(" columns: ")
                    .append(String.join(",", addColumnNames))
                    .append(";\n");
        }
        if (!deleteColumnNames.isEmpty()) {
            type.add("2");
            updateMsg.append("Deleted: ")
                    .append(deleteColumnNames.size())
                    .append(" columns: ")
                    .append(String.join(",", deleteColumnNames))
                    .append(";\n");
        }
        if (!updateColumnNames.isEmpty()) {
            type.add("2");
            updateMsg.append("Updated: ")
                    .append(updateColumnNames.size())
                    .append(" columns: ")
                    .append(String.join(",", updateColumnNames))
                    .append(";\n");
        }

        reqTable.setUpdateMsg(updateMsg.toString());
        reqTable.setUpdateType(String.join(",", type));
        return result;
    }

    private String readIndexes(McTableDO table) {
        McDbDO db = mcDbMapper.findById(table.getDbId());
        if (db == null) return null;
        DatabaseDialect dialect = DatabaseDialectFactory.getDialect(db);
        if (dialect == null) return null;
        DatabaseDialect.TableMetadata metadata = dialect.getTableMetadata(db, table.getTableName());
        return metadata == null ? null : metadata.getIndexes();
    }

    private boolean isColumnUpdated(McColumnSaveReqVO req, McColumnRespVO resp) {

        StringBuilder updateMsg = new StringBuilder();
        Set<String> type = new HashSet<>();//Change type collection
        boolean result = false;

        // Field comment changes
        String reqComment = StringUtils.defaultString(req.getColumnComment());
        String respComment = StringUtils.defaultString(resp.getColumnComment());
        if (!reqComment.equals(respComment)) {
            result = true;
            updateMsg.append("Column comment changed; previous comment: ")
                    .append(respComment)
                    .append(", new comment: ")
                    .append(reqComment)
                    .append(";\n");
            type.add("1");
        }

        // Field type change
        String reqType = StringUtils.defaultString(req.getColumnType());
        String respType = StringUtils.defaultString(resp.getColumnType());
        if (!reqType.equals(respType)) {
            result = true;
            updateMsg.append("Column type changed; previous type: ").append(respType)
                    .append(", new type: ").append(reqType).append(";\n");
            type.add("2");
        }

        // Field length changes
        if (!Objects.equals(req.getColumnLength(), resp.getColumnLength())) {
            result = true;
            updateMsg.append("Column length changed; previous length: ")
                    .append(resp.getColumnLength())
                    .append(", new length: ")
                    .append(req.getColumnLength())
                    .append(";\n");
            type.add("3");
        }

        // Field precision changes
        if (!Objects.equals(req.getColumnPrecision(), resp.getColumnPrecision())) {
            result = true;
            updateMsg.append("Column precision changed; previous precision: ")
                    .append(resp.getColumnPrecision())
                    .append(", new precision: ")
                    .append(req.getColumnPrecision())
                    .append(";\n");
            type.add("4");
        }

        // Field decimal places change
        if (!Objects.equals(req.getColumnScale(), resp.getColumnScale())) {
            result = true;
            updateMsg.append("Column scale changed; previous scale: ")
                    .append(resp.getColumnScale())
                    .append(", new scale: ")
                    .append(req.getColumnScale())
                    .append(";\n");
            type.add("5");
        }

        // Field default value changed
        String reqDefault = StringUtils.defaultString(req.getDefaultValue());
        String respDefault = StringUtils.defaultString(resp.getDefaultValue());
        if (!reqDefault.equals(respDefault)) {
            result = true;
            updateMsg.append("Column default changed; previous value: ")
                    .append(respDefault)
                    .append(", new value: ")
                    .append(reqDefault)
                    .append(";\n");
            type.add("6");
        }

        // Primary key identifier change
        String reqPkFlag = StringUtils.defaultString(req.getPkFlag());
        String respPkFlag = StringUtils.defaultString(resp.getPkFlag());
        if (!reqPkFlag.equals(respPkFlag)) {
            result = true;
            updateMsg.append("Primary-key flag changed; previous flag: ")
                    .append(respPkFlag)
                    .append(", new flag: ")
                    .append(reqPkFlag)
                    .append(";\n");
            type.add("7");
        }

        // Foreign key identification change
        String reqFkFlag = StringUtils.defaultString(req.getFkFlag());
        String respFkFlag = StringUtils.defaultString(resp.getFkFlag());
        if (!reqFkFlag.equals(respFkFlag)) {
            result = true;
            updateMsg.append("Foreign-key flag changed; previous flag: ")
                    .append(respFkFlag)
                    .append(", new flag: ")
                    .append(reqFkFlag)
                    .append(";\n");
            type.add("8");
        }

        // Nullable flag change
        String reqNullableFlag = StringUtils.defaultString(req.getNullableFlag());
        String respNullableFlag = StringUtils.defaultString(resp.getNullableFlag());
        if (!reqNullableFlag.equals(respNullableFlag)) {
            result = true;
            updateMsg.append("Nullable flag changed; previous flag: ")
                    .append(respNullableFlag)
                    .append(", new flag: ")
                    .append(reqNullableFlag)
                    .append(";\n");
            type.add("9");
        }

        req.setUpdateMsg(updateMsg.toString());
        req.setUpdateType(String.join(",", type));
        //Field adjustment version plus 1
        if (result) {
            req.setVersion(resp.getVersion() != null ? resp.getVersion() + 1 : 1);
        } else {
            req.setVersion(resp.getVersion());
        }
        return result;
    }


    private List<McColumnRespVO> getMcColumnByTaskId(McTableSaveReqVO table, McTaskInstanceDO instance, McDbSaveReqVO dbScope) {
        McColumnRespVO createReqVO = new McColumnRespVO();
        createReqVO.setTaskId(table.getTaskId());
        createReqVO.setTableId(table.getId());
        return mcColumnService.getMcColumnList(createReqVO);
    }

    private List<McTableRespVO> findTablesOnlyInResp(List<McTableSaveReqVO> mcTables, List<McTableRespVO> tableRespDTOList) {

        List<McTableRespVO> result = new ArrayList<>();
        if (CollectionUtils.isEmpty(tableRespDTOList)) {
            return result;
        }

        for (McTableRespVO resp : tableRespDTOList) {
            boolean exists = false;
            if (CollectionUtils.isNotEmpty(mcTables)) {
                for (McTableSaveReqVO req : mcTables) {
                    if (Objects.equals(req.getDbName(), resp.getDbName()) && Objects.equals(req.getSchemaName(), resp.getSchemaName()) && Objects.equals(req.getTableName(), resp.getTableName())) {
                        exists = true;
                        break;
                    }
                }
            }
            if (!exists) {
                result.add(resp);
            }
        }
        return result;
    }


    private List<McTableRespVO> getMcTableById(McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope) {
        McTableRespVO mcTableReqDTO = new McTableRespVO();
        mcTableReqDTO.setTaskId(task.getId());
        mcTableReqDTO.setDbId(dbScope.getId());
        return mcTableService.getMcTableById(mcTableReqDTO);
    }

    private List<DbTable> loadTablesByDatabase(DbQueryContext dbQuery, McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope) {

        try {
            List<DbTable> tables = dbQuery.getDbQuery().getTables(dbQuery.getProperty());
            return Objects.requireNonNull(tables, "Missing metadata result");
        } catch (Exception e) {
            String failure = dbScope.getDbName() + " 表清单读取失败";
            safeLog(instance.getId(), task.getId(), failure);
            throw new IllegalStateException(failure, e);
        }
    }

    private List<DbColumn> loadColumnsByTable(DbQueryContext dbQuery, McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope) {

        try {
            List<DbColumn> tableColumns = dbQuery.getDbQuery().getDbColumns(dbQuery.getProperty());
            return Objects.requireNonNull(tableColumns, "Missing metadata result");
        } catch (Exception e) {
            String failure = dbScope.getDbName() + " 字段清单读取失败";
            safeLog(instance.getId(), task.getId(), failure);
            throw new IllegalStateException(failure, e);
        }
    }

    private void closeDbQuerySafely(DbQueryContext ctx, McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope) {
        try {
            ctx.getDbQuery().close();
        } catch (Exception e) {
            safeLog(instance.getId(), task.getId(), MessageUtils.messageEn("mc.log.close.connection.exception", dbScope.getDbName(), e.getMessage()));
        }
    }


    private List<McTaskScopeDO> loadDatabaseScopesFromDatasource(McTaskRespVO task, McTaskInstanceDO instance, DaDatasourceRespDTO datasource) {

        Long taskId = task.getId();
        Long instanceId = instance.getId();

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.mode.full"));

        // 1. Build DbQueryProperty
        DbQueryProperty baseProperty = new DbQueryProperty(datasource.getDatasourceType(), datasource.getIp(), datasource.getPort(), datasource.getDatasourceConfig());

        // 2. Get the database list (including hierarchy)
        List<DbName> dbNames;
        DbQuery rootQuery = dataSourceFactory.createDbQuery(baseProperty);
        try {
            if (!rootQuery.valid()) {
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.connection.failed"));
                throw new DataQueryException("mc.error.database.connection.fail", "Database connection failed");
            }
            dbNames = rootQuery.getDbNames(null);
        } finally {
            rootQuery.close();
        }

        List<McTaskScopeDO> scopeList = new ArrayList<>();
        if (CollectionUtils.isEmpty(dbNames)) {
            safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.no.database"));
            return scopeList;
        }

        // 3. Single-layer structure: direct mapping dbName
        if (dbNames.get(0).getLevel() == 1 && dbNames.get(0).getTotalLevels() == 1) {
            for (DbName dbName : dbNames) {
                McTaskScopeDO scope = new McTaskScopeDO();
                scope.setDbName(dbName.getDbName());
                scopeList.add(scope);
            }
            return scopeList;
        }

        // 4. Multi-layer structure: load subordinates and map db + schema
        for (DbName dbName : dbNames) {

            DbQueryProperty childProperty = baseProperty;
            if (DbType.KINGBASE8.getDb().equals(baseProperty.getDbType()) || DbType.POSTGRE_SQL.getDb()
                    .equals(baseProperty.getDbType())) {

                childProperty = baseProperty.copy();
                childProperty.setDbName(dbName.getDbName());
            }

            DbQuery childQuery = dataSourceFactory.createDbQuery(childProperty);
            try {
                if (!childQuery.valid()) {
                    continue;
                }
                List<DbName> children = childQuery.getDbNames(dbName);
                dbName.setChildren(children);
            } catch (Exception e) {
                safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.load.schema.failed", dbName.getDbName(), e.getMessage()));
            } finally {
                childQuery.close();
            }

            List<DbName> children = dbName.getChildren();
            if (CollectionUtils.isNotEmpty(children)) {
                for (DbName child : children) {
                    McTaskScopeDO scope = new McTaskScopeDO();
                    scope.setDbName(dbName.getDbName());
                    scope.setSchemaName(child.getDbName());
                    scopeList.add(scope);
                }
            } else {
                McTaskScopeDO scope = new McTaskScopeDO();
                scope.setDbName(dbName.getDbName());
                scopeList.add(scope);
            }
        }

        safeLog(instanceId, taskId, MessageUtils.messageEn("mc.log.databases.loaded", scopeList.size()));
        return scopeList;
    }


    private List<McTaskScopeDO> loadDatabaseScopesFromTask(McTaskRespVO task, McTaskInstanceDO instance) {

        safeLog(instance.getId(), task.getId(), MessageUtils.messageEn("mc.log.mode.incremental"));

        return task.getScopeSaveReqVOS();
    }

    private List<McDbSaveReqVO> compareAndRecordDatabaseScope(McTaskRespVO task, McTaskInstanceDO instance, List<McTaskScopeDO> databaseScopes, DaDatasourceRespDTO datasource) {
        List<McDbSaveReqVO> dbReqDTOList = new ArrayList<>();
        String creatorId = redisService.get(buildRunLockKey(task.getId()) + ":creatorId");
        String createBy = redisService.get(buildRunLockKey(task.getId()) + ":createBy");
        //TODO logic needs to be improved
        for (McTaskScopeDO databaseScope : databaseScopes) {

            McDbSaveReqVO createReqVO = new McDbSaveReqVO();
            //Collection ID
            createReqVO.setTaskId(task.getId());

            // ====== Source System ======
            createReqVO.setSourceSystemId(task.getSourceSystemId());
            createReqVO.setSourceSystemName(task.getSourceSystemName());

            // ====== Basic information of data source ======
            createReqVO.setDatasourceId(datasource.getId());
            createReqVO.setDbType(datasource.getDatasourceType());
            createReqVO.setIp(datasource.getIp());
            createReqVO.setPort(datasource.getPort() != null ? datasource.getPort().intValue() : null);
            createReqVO.setDatasourceConfig(datasource.getDatasourceConfig());
            createReqVO.setBelongingSystem(datasource.getDatasourceName());

            createReqVO.setCreateBy(StringUtils.isNotEmpty(createBy) ? createBy : "System Collection Task");
            createReqVO.setCreatorId(StringUtils.isNotEmpty(creatorId) ? Long.parseLong(creatorId) : 1L);

            // ====== Libraries/Patterns ======
            createReqVO.setDbName(databaseScope.getDbName());
            createReqVO.setSchemaName(databaseScope.getSchemaName());

            // ====== Description ======
            createReqVO.setDescription(databaseScope.getDescription());

            // ====== Status and flag bits (the backend can provide the details in a unified manner, and they are explicitly given here) ======
            createReqVO.setStatus("0");      // Unpublished
            createReqVO.setAuditStatus("2");
            createReqVO.setVersion(1);
            createReqVO.setAuditTime(new Date());

            dbReqDTOList.add(createReqVO);
        }

        return dbReqDTOList;
    }

    private List<McTableSaveReqVO> compareAndRecordTables(McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope, List<DbTable> tables) {
        List<McTableSaveReqVO> mcTableReqDTOList = new ArrayList<>();
        String creatorId = redisService.get(buildRunLockKey(task.getId()) + ":creatorId");
        String createBy = redisService.get(buildRunLockKey(task.getId()) + ":createBy");

        for (DbTable table : tables) {

            McTableSaveReqVO mcTableReqDTO = new McTableSaveReqVO();

            // ====== Related relationships ======
            mcTableReqDTO.setTaskId(task.getId());
            mcTableReqDTO.setDbId(dbScope.getId());
            mcTableReqDTO.setDatasourceId(task.getDatasourceId());

            // ====== Table basic information ======
            mcTableReqDTO.setTableName(table.getTableName());
            mcTableReqDTO.setTableComment(StringUtils.isEmpty(table.getTableComment()) ? "" : table.getTableComment());

            // ====== Libraries/Patterns ======
            mcTableReqDTO.setDbName(dbScope.getDbName());
            mcTableReqDTO.setSchemaName(dbScope.getSchemaName());

            mcTableReqDTO.setCreateBy(StringUtils.isNotEmpty(createBy) ? createBy : "System Collection Task");
            mcTableReqDTO.setCreatorId(StringUtils.isNotEmpty(creatorId) ? Long.parseLong(creatorId) : 1L);

            // ====== Status and Flags ======
            mcTableReqDTO.setStatus("0");     // Unpublished
            mcTableReqDTO.setVersion(1);
            mcTableReqDTO.setMasterFlag("1");
            mcTableReqDTO.setTempFlag("0");
            mcTableReqDTO.setAuditStatus("2");
            mcTableReqDTO.setAuditTime(new Date());

            // ====== Description ======
            mcTableReqDTO.setDescription(table.getTableComment());

            // ====== Call metadata service ======
//            Long mcTableId = mcTableService.createMcTable(mcTableReqDTO);
//
//            mcTableReqDTO.setId(mcTableId);
            mcTableReqDTOList.add(mcTableReqDTO);
        }

        return mcTableReqDTOList;
    }

    private List<McColumnSaveReqVO> compareAndRecordColumns(McTaskRespVO task, McTaskInstanceDO instance, McDbSaveReqVO dbScope, McTableSaveReqVO table, List<DbColumn> columns) {

        List<McColumnSaveReqVO> columnReqDTOS = new ArrayList<>();
        String creatorId = redisService.get(buildRunLockKey(task.getId()) + ":creatorId");
        String createBy = redisService.get(buildRunLockKey(task.getId()) + ":createBy");
        for (DbColumn column : columns) {
            if (null != column) {
                McColumnSaveReqVO createReqVO = new McColumnSaveReqVO();

                // ====== Related information ======
                createReqVO.setTaskId(task.getId());
                createReqVO.setDbId(dbScope.getId());
                createReqVO.setTableId(table.getId());
                createReqVO.setDatasourceId(task.getDatasourceId());

                // ====== Field basic information ======
                createReqVO.setColumnName(StringUtils.isEmpty(column.getColName()) ? "" : column.getColName());
                createReqVO.setColumnComment(StringUtils.isEmpty(column.getColComment()) ? "" : column.getColComment());
                createReqVO.setColumnType(StringUtils.isEmpty(column.getDataType()) ? "" : column.getDataType());

                // ====== Length/Precision ======
                createReqVO.setColumnLength(parseInt(column.getDataLength()));
                createReqVO.setColumnPrecision(parseInt(column.getDataPrecision()));
                createReqVO.setColumnScale(parseInt(column.getDataScale()));

                // ====== Default value ======
                createReqVO.setDefaultValue(column.getDataDefault());

                // ====== Primary key / nullable ======
                createReqVO.setPkFlag(Boolean.TRUE.equals(column.getColKey()) ? "1" : "0");
                createReqVO.setNullableFlag(Boolean.FALSE.equals(column.getNullable()) ? "1" : "0");
                createReqVO.setFkFlag("0");

                createReqVO.setCreateBy(StringUtils.isNotEmpty(createBy) ? createBy : "System Collection Task");
                createReqVO.setCreatorId(StringUtils.isNotEmpty(creatorId) ? Long.parseLong(creatorId) : 1L);

                // ====== Status and Flags ======
                createReqVO.setStatus("0");     // Unpublished
                createReqVO.setVersion(1);
                createReqVO.setAuditStatus("2");
                createReqVO.setAuditTime(new Date());

                // ====== Description ======
                createReqVO.setDescription(column.getColComment());


                columnReqDTOS.add(createReqVO);
                // ====== Call field metadata service ======

                // If you need to write back columnId, you can extend the field in DbColumn
            }
        }
        return columnReqDTOS;
    }

    /**
     * Safe String -> Integer conversion
     */
    private Integer parseInt(String val) {
        if (val == null || val.trim().isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(val.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Verify whether tasks are repeated
     *
     * @param reqVO task information
     * @param excludeTaskId Excluded task ID (used to exclude itself when updating)
     */
    private void validateDuplicateTask(McTaskSaveReqVO reqVO, Long excludeTaskId) {
        String collectionScope = reqVO.getCollectionScope();
        Long datasourceId = reqVO.getDatasourceId();

        if (datasourceId == null) {
            return;
        }

        // All databases (0-all databases)
        if (CollectionScopeEnum.isAll(collectionScope)) {
            // Check if there are any tasks already for this data source
            boolean exists = mcTaskMapper.existsByDatasourceId(datasourceId, excludeTaskId);
            if (exists) {
                throw new ServiceException(MessageUtils.message("mc.error.datasource.conflict"), HttpStatus.CONFLICT);
            }
        }
        // Custom Library (1-Custom Library)
        else if (CollectionScopeEnum.isCustom(collectionScope)) {
            // 1. Check whether all library schemas exist and have the same data source
            boolean hasAllScope = mcTaskMapper.existsByDatasourceAndScope(datasourceId, CollectionScopeEnum.ALL.getScope(), excludeTaskId);
            if (hasAllScope) {
                throw new ServiceException(MessageUtils.messageEn("mc.error.datasource.full.conflict"), HttpStatus.CONFLICT);
            }

            // 2. Check whether there are custom library tasks with the same data source and duplicate libraries in the collection range.
            List<McTaskDO> existCustomTasks = mcTaskMapper.selectByDatasourceAndScope(datasourceId, CollectionScopeEnum.CUSTOM.getScope(), excludeTaskId);
            if (!CollectionUtils.isEmpty(existCustomTasks)) {
                // Get the collection range of the current task
                List<McTaskScopeSaveReqVO> currentScopes = reqVO.getScopeSaveReqVOS();
                if (CollectionUtils.isEmpty(currentScopes)) {
                    return;
                }

                for (McTaskDO existTask : existCustomTasks) {
                    // Get the collection range of existing tasks
                    List<McTaskScopeDO> existScopes = mcTaskScopeService.getMcTaskScopeListBytaskId(existTask.getId());
                    if (CollectionUtils.isEmpty(existScopes)) {
                        continue;
                    }

                    // Check if there are duplicate libraries
                    for (McTaskScopeSaveReqVO currentScope : currentScopes) {
                        for (McTaskScopeDO existScope : existScopes) {
                            if (isSameDatabase(currentScope, existScope)) {
                                String dbName = currentScope.getDbName();
                                String schemaName = currentScope.getSchemaName();
                                String dbInfo = StringUtils.isNotBlank(schemaName)
                                        ? dbName + "." + schemaName
                                        : dbName;
                                throw new ServiceException(MessageUtils.messageEn("mc.error.scope.conflict", dbInfo), HttpStatus.CONFLICT);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Determine whether two collection ranges point to the same database
     *
     * @param scope1 collection scope 1
     * @param scope2 collection scope 2
     * @return Is it the same?
     */
    private boolean isSameDatabase(McTaskScopeSaveReqVO scope1, McTaskScopeDO scope2) {
        if (scope1 == null || scope2 == null) {
            return false;
        }
        return Objects.equals(scope1.getDbName(), scope2.getDbName()) &&
                Objects.equals(scope1.getSchemaName(), scope2.getSchemaName());
    }

    @Override
    public List<McTaskSourceTreeRespVO> getSourceSystemTree() {
        // 1. Get all valid source systems
        List<AttSourceSystemRespDTO> validSourceSystems = attSourceSystemApiService.getValidSourceSystems();
        if (CollectionUtils.isEmpty(validSourceSystems)) {
            return Lists.newArrayList();
        }

        // 2. Query all tasks for building data sources and database nodes
        List<McTaskDO> allTasks = mcTaskMapper.selectList();
        Map<Long, List<McTaskDO>> tasksBySourceSystemMap = Maps.newHashMap();
        List<DaDatasourceRespDTO> daDatasourceRespDTOList = Lists.newArrayList();
        if (CollectionUtils.isNotEmpty(allTasks)) {
            // Group tasks by source system ID
            tasksBySourceSystemMap = allTasks.stream()
                    .filter(task -> task.getSourceSystemId() != null)
                    .collect(Collectors.groupingBy(McTaskDO::getSourceSystemId));
            // 3. Obtain data source information involved in all tasks
            Set<Long> datasourceIds = allTasks.stream()
                    .map(McTaskDO::getDatasourceId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            daDatasourceRespDTOList = daDatasourceApiService
                    .getDatabaseListByIds(new ArrayList<>(datasourceIds));
        }

        Map<Long, DaDatasourceRespDTO> daDatasourceRespDTOMap = daDatasourceRespDTOList
                .stream()
                .collect(Collectors.toMap(DaDatasourceRespDTO::getId, daDatasourceRespDTO -> daDatasourceRespDTO));

        List<McTaskSourceTreeRespVO> treeList = Lists.newArrayList();

        // 4. Build a first-level node: source system
        for (AttSourceSystemRespDTO sourceSystem : validSourceSystems) {
            McTaskSourceTreeRespVO sourceNode = new McTaskSourceTreeRespVO();
            sourceNode.setId(sourceSystem.getId());
            sourceNode.setName(sourceSystem.getName());
            sourceNode.setType("SOURCE");

            // 5. Get all tasks under the source system
            List<McTaskDO> sourceSystemTasks = tasksBySourceSystemMap.getOrDefault(sourceSystem.getId(), Lists.newArrayList());

            // 6. Build secondary nodes: data source (remove duplication)
            Map<Long, List<McTaskDO>> datasourceGroupMap = sourceSystemTasks.stream()
                    .filter(task -> task.getDatasourceId() != null)
                    .collect(Collectors.groupingBy(McTaskDO::getDatasourceId));

            List<McTaskSourceTreeRespVO> datasourceChildren = Lists.newArrayList();
            for (Map.Entry<Long, List<McTaskDO>> dsEntry : datasourceGroupMap.entrySet()) {
                Long datasourceId = dsEntry.getKey();
                List<McTaskDO> dsTasks = dsEntry.getValue();
                if (CollectionUtils.isEmpty(dsTasks)) {
                    continue;
                }

                DaDatasourceRespDTO daDatasourceRespDTO = daDatasourceRespDTOMap.get(datasourceId);

                McTaskSourceTreeRespVO datasourceNode = new McTaskSourceTreeRespVO();
                datasourceNode.setId(datasourceId);
                datasourceNode.setName(daDatasourceRespDTO == null ? "" : daDatasourceRespDTO.getDatasourceName());
                datasourceNode.setDatasourceType(daDatasourceRespDTO == null ? "" : daDatasourceRespDTO.getDatasourceType());
                datasourceNode.setType("DATASOURCE");

                // 7. Build a third-level node: database (a database that merges all tasks)
                List<McTaskSourceTreeRespVO> dbChildren = Lists.newArrayList();
                for (McTaskDO task : dsTasks) {
                    List<McTaskSourceTreeRespVO> taskDbNodes = buildDatabaseNodes(task);
                    dbChildren.addAll(taskDbNodes);
                }
                datasourceNode.setChildren(dbChildren);

                datasourceChildren.add(datasourceNode);
            }

            sourceNode.setChildren(datasourceChildren);
            treeList.add(sourceNode);
        }

        return treeList;
    }

    /**
     * Build database node list
     *
     * @param task collection task
     * @return database node list
     */
    private List<McTaskSourceTreeRespVO> buildDatabaseNodes(McTaskDO task) {
        List<McTaskSourceTreeRespVO> dbNodes = Lists.newArrayList();

        // Collection range: 2-all databases, 1-custom databases
        if (CollectionScopeEnum.isAll(task.getCollectionScope())) {
            // All databases: Query all databases under this data source
            List<McDbDO> allDbs = mcDbMapper.selectList(
                    new QueryWrapper<McDbDO>()
                            .eq("DATASOURCE_ID", task.getDatasourceId())
                            .eq("DEL_FLAG", "0")
            );

            if (CollectionUtils.isNotEmpty(allDbs)) {
                for (McDbDO db : allDbs) {
                    McTaskSourceTreeRespVO dbNode = new McTaskSourceTreeRespVO();
                    dbNode.setId(db.getId());
                    dbNode.setName(db.getDbName());
                    dbNode.setType("DATABASE");
                    dbNode.setTaskId(task.getId());
                    dbNodes.add(dbNode);
                }
            }
        } else if (CollectionScopeEnum.isCustom(task.getCollectionScope())) {
            List<McDbDO> allDbs = mcDbMapper.selectList(
                    new QueryWrapper<McDbDO>()
                            .eq("DATASOURCE_ID", task.getDatasourceId())
                            .eq("DEL_FLAG", "0")
            );

            if (CollectionUtils.isNotEmpty(allDbs)) {
                for (McDbDO db : allDbs) {
                    McTaskSourceTreeRespVO dbNode = new McTaskSourceTreeRespVO();
                    dbNode.setId(db.getId());
                    dbNode.setName(db.getDbName());
                    dbNode.setType("DATABASE");
                    dbNode.setTaskId(task.getId());
                    dbNodes.add(dbNode);
                }
            }
            // Custom library: Query the collection range of the task
            //List<McTaskScopeDO> scopes = mcTaskScopeService.getMcTaskScopeListBytaskId(task.getId());
            //
            //if (CollectionUtils.isNotEmpty(scopes)) {
            //    for (McTaskScopeDO scope : scopes) {
            //        McTaskSourceTreeRespVO dbNode = new McTaskSourceTreeRespVO();
            //        dbNode.setId(scope.getId());
            //        dbNode.setName(StringUtils.isNotBlank(scope.getSchemaName())
            //                ? scope.getDbName() + "." + scope.getSchemaName()
            //                : scope.getDbName());
            //        dbNode.setType("DATABASE");
            //        dbNode.setTaskId(task.getId());
            //        dbNodes.add(dbNode);
            //    }
            //}
        }

        return dbNodes;
    }
}
