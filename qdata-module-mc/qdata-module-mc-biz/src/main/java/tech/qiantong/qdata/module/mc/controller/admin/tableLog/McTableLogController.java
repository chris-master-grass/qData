package tech.qiantong.qdata.module.mc.controller.admin.tableLog;

import cn.hutool.core.date.DateUtil;
import tech.qiantong.qdata.module.mc.controller.admin.columnLog.vo.McColumnLogRespVO;
import tech.qiantong.qdata.module.mc.dal.dataobject.columnLog.McColumnLogDO;
import java.util.Objects;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import tech.qiantong.qdata.common.utils.SecurityUtils;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McTableMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import tech.qiantong.qdata.common.annotation.Log;
import tech.qiantong.qdata.common.core.controller.BaseController;
import tech.qiantong.qdata.common.core.domain.CommonResult;
import tech.qiantong.qdata.common.core.page.PageParam;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.enums.BusinessType;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import tech.qiantong.qdata.common.utils.poi.ExcelUtil;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogPageReqVO;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogRespVO;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogSaveReqVO;
import tech.qiantong.qdata.module.mc.convert.tableLog.McTableLogConvert;
import tech.qiantong.qdata.module.mc.dal.dataobject.tableLog.McTableLogDO;
import tech.qiantong.qdata.module.mc.service.tableLog.IMcTableLogService;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.util.Arrays;
import java.util.List;

/**
 * Metadata information - Log Controller
 *
 * @author qdata
 * @date 2026-03-10
 */
@Tag(name = "元数据信息 - 日志")
@RestController
@RequestMapping("/mc/mcTableLog")
@Validated
public class McTableLogController extends BaseController {
    @Resource
    private IMcTableLogService mcTableLogService;
    @Resource
    private McTableMapper tableMapper;
    @Resource
    private tech.qiantong.qdata.module.mc.dal.mapper.columnLog.McColumnLogMapper columnLogs;

    @Resource
    private tech.qiantong.qdata.module.mc.service.task.IMcTaskInstanceService instances;

    private void requireScope(McTableLogPageReqVO query) {
        Long id = query.getTableId();
        if (id == null || id <= 0) throw new AccessDeniedException("Table required");
        Long actor = getUserId();
        McTableDO table = tableMapper.visibleTable(id, actor, SecurityUtils.isAdmin(actor));
        if (table == null || table.getDatasourceId() == null || table.getDbId() == null
                || (query.isReleased() && !"1".equals(table.getStatus()))
                || (query.getDatasourceId() != null && !Objects.equals(query.getDatasourceId(), table.getDatasourceId()))
                || (query.getDbId() != null && !Objects.equals(query.getDbId(), table.getDbId()))) {
            throw new AccessDeniedException("Table unavailable");
        }
        query.setPinnedId(table.getReleasedLogId() == null ? -1L : table.getReleasedLogId());
        query.setDatasourceId(table.getDatasourceId());
        query.setDbId(table.getDbId());
    }

    @Operation(summary = "查询元数据信息 - 日志列表")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    @GetMapping("/list")
    public CommonResult<PageResult<McTableLogRespVO>> list(@Valid McTableLogPageReqVO mcTableLog) {
        requireScope(mcTableLog);
        PageResult<McTableLogDO> page = mcTableLogService.getMcTableLogPage(mcTableLog);
        return CommonResult.success(BeanUtils.toBean(page, McTableLogRespVO.class));
    }

    @Operation(summary = "导出元数据信息 - 日志列表")
    @Log(title = "log.op.title.mc.table.log", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query') and @ss.hasPermi('mc:metadata:table:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, McTableLogPageReqVO exportReqVO) {
        requireScope(exportReqVO);
        exportReqVO.setPageSize(PageParam.PAGE_SIZE_NONE);
        List<McTableLogDO> list = (List<McTableLogDO>) mcTableLogService.getMcTableLogPage(exportReqVO).getRows();
        ExcelUtil<McTableLogRespVO> util = new ExcelUtil<>(McTableLogRespVO.class);
        util.exportExcel(response, McTableLogConvert.INSTANCE.convertToRespVOList(list), "Application Management Data");
    }

    @Operation(summary = "获取元数据信息 - 日志详细信息")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    @GetMapping(value = "/{id}")
    public CommonResult<McTableLogRespVO> getInfo(@PathVariable("id") Long id) {
        McTableLogDO mcTableLogDO = mcTableLogService.getMcTableLogById(id);
        if (mcTableLogDO == null) throw new AccessDeniedException("Version unavailable");
        McTableLogPageReqVO scope = new McTableLogPageReqVO();
        scope.setTableId(mcTableLogDO.getTableId());
        scope.setDbId(mcTableLogDO.getDbId());
        scope.setDatasourceId(mcTableLogDO.getDatasourceId());
        if (scope.getDbId() == null || scope.getDatasourceId() == null) {
            throw new AccessDeniedException("Missing version source");
        }
        requireScope(scope);
        McTableLogRespVO header=BeanUtils.toBean(mcTableLogDO, McTableLogRespVO.class);
        if (header.getInstanceId()!=null) {
            tech.qiantong.qdata.module.mc.dal.dataobject.task.McTaskInstanceDO run =
                    instances.getMcTaskInstanceById(header.getInstanceId());
            if (run!=null && Objects.equals(header.getTaskId(),run.getTaskId())) {
                header.setCompletedAt(run.getEndTime());
                header.setCollectionMode(run.getCollectionMode());
                if (java.util.Arrays.asList("MANUAL","QUARTZ","CALLBACK").contains(run.getDescription()))
                    header.setExecutionMode(run.getDescription());
            }
        }
        return CommonResult.success(header);
    }

    @GetMapping("/compare")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public CommonResult<java.util.Map<String,Object>> compare(@RequestParam("tableId") Long tableId,
            @RequestParam("baseLogId") Long base, @RequestParam("targetLogId") Long target) {
        McTableLogPageReqVO scope = new McTableLogPageReqVO();
        scope.setTableId(tableId);
        requireScope(scope);
        McTableLogRespVO a = getInfo(base).getData(), b = getInfo(target).getData();
        if (base.equals(target) || !tableId.equals(a.getTableId()) || !tableId.equals(b.getTableId())
                || !Objects.equals(a.getTaskId(),b.getTaskId()) || !Objects.equals(a.getSchemaName(),b.getSchemaName()))
            throw new tech.qiantong.qdata.common.exception.ServiceException("mc.snapshot.scope","请选同表同来源的两个不同版本");
        if (!a.isComplete() || !b.isComplete())
            throw new tech.qiantong.qdata.common.exception.ServiceException("mc.snapshot.missing","快照不完整，无法比较");
        java.util.Map<String,Object> result = new java.util.LinkedHashMap<>();
        result.put("base", a);
        result.put("target", b);
        result.put("changes", SnapshotDiff.compare(columns(base,tableId).getData(),columns(target,tableId).getData()));
        return CommonResult.success(result);
    }

    @Operation(summary = "读取指定业务表的完整字段快照")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    @GetMapping("/{id}/columns")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public CommonResult<List<McColumnLogRespVO>> columns(@PathVariable("id") Long id, @RequestParam("tableId") Long tableId) {
        McTableLogRespVO header = getInfo(id).getData();
        if (!Objects.equals(tableId, header.getTableId()) || !header.isComplete()) {
            throw new AccessDeniedException("Snapshot unavailable");
        }
        List<McColumnLogDO> fields = columnLogs.selectList(com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery(McColumnLogDO.class)
                .eq(McColumnLogDO::getTableId, header.getId())
                .eq(McColumnLogDO::getDbId, header.getDbId())
                .eq(McColumnLogDO::getDatasourceId, header.getDatasourceId())
                .eq(McColumnLogDO::getTaskId, header.getTaskId())
                .eq(McColumnLogDO::getValidFlag, true)
                .orderByAsc(McColumnLogDO::getId));
        if (fields.size() != header.getSnapshotSize()) throw new AccessDeniedException("Incomplete snapshot");
        return CommonResult.success(BeanUtils.toBean(fields, McColumnLogRespVO.class));
    }

    @Operation(summary = "新增元数据信息 - 日志")
    @Log(title = "log.op.title.mc.table.log", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:edit')")
    @PostMapping
    public CommonResult<Long> add(@Valid @RequestBody McTableLogSaveReqVO mcTableLog) {
        McTableLogPageReqVO scope=new McTableLogPageReqVO();
        scope.setTableId(mcTableLog.getTableId());
        scope.setDbId(mcTableLog.getDbId());
        scope.setDatasourceId(mcTableLog.getDatasourceId());
        requireScope(scope);
        mcTableLog.setCreatorId(getUserId());
        mcTableLog.setCreateBy(getNickName());
        mcTableLog.setCreateTime(DateUtil.date());
        return CommonResult.toAjax(mcTableLogService.createMcTableLog(mcTableLog));
    }

    @Operation(summary = "修改元数据信息 - 日志")
    @Log(title = "log.op.title.mc.table.log", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:edit')")
    @PutMapping
    public CommonResult<Integer> edit(@Valid @RequestBody McTableLogSaveReqVO mcTableLog) {
        McTableLogRespVO existing=getInfo(mcTableLog.getId()).getData();
        if (existing.getSnapshotSize()!=null || !Objects.equals(existing.getTableId(),mcTableLog.getTableId()))
            throw new AccessDeniedException("Collected versions are immutable");
        mcTableLog.setUpdatorId(getUserId());
        mcTableLog.setUpdateBy(getNickName());
        mcTableLog.setUpdateTime(DateUtil.date());
        return CommonResult.toAjax(mcTableLogService.updateMcTableLog(mcTableLog));
    }

    @Operation(summary = "删除元数据信息 - 日志")
    @Log(title = "log.op.title.mc.table.log", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:edit')")
    @DeleteMapping("/{ids}")
    public CommonResult<Integer> remove(@PathVariable Long[] ids) {
        for(Long id:ids) if(getInfo(id).getData().getSnapshotSize()!=null)
            throw new AccessDeniedException("Collected versions are immutable");
        return CommonResult.toAjax(mcTableLogService.removeMcTableLog(Arrays.asList(ids)));
    }

}
