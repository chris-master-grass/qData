package tech.qiantong.qdata.module.mc.controller.admin.columnLog;

import cn.hutool.core.date.DateUtil;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;
import tech.qiantong.qdata.common.utils.SecurityUtils;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McTableMapper;
import tech.qiantong.qdata.module.mc.service.tableLog.IMcTableLogService;
import java.util.Objects;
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
import tech.qiantong.qdata.module.mc.controller.admin.columnLog.vo.McColumnLogPageReqVO;
import tech.qiantong.qdata.module.mc.controller.admin.columnLog.vo.McColumnLogRespVO;
import tech.qiantong.qdata.module.mc.controller.admin.columnLog.vo.McColumnLogSaveReqVO;
import tech.qiantong.qdata.module.mc.convert.columnLog.McColumnLogConvert;
import tech.qiantong.qdata.module.mc.dal.dataobject.columnLog.McColumnLogDO;
import tech.qiantong.qdata.module.mc.service.columnLog.IMcColumnLogService;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.util.Arrays;
import java.util.List;

/**
 * Metadata field information - Log Controller
 *
 * @author qdata
 * @date 2026-03-10
 */
@Tag(name = "元数据字段信息 - 日志")
@RestController
@RequestMapping("/mc/mcColumnLog")
@Validated
public class McColumnLogController extends BaseController {
    @Resource
    private IMcColumnLogService mcColumnLogService;
    @Resource private IMcTableLogService history;
    @Resource private McTableMapper tables;

    private void check(Long logId, boolean edit) {
        if(logId==null) throw new AccessDeniedException("Snapshot required");
        tech.qiantong.qdata.module.mc.dal.dataobject.tableLog.McTableLogDO header=history.getMcTableLogById(logId);
        if(header==null || header.getTableId()==null || (edit && header.getSnapshotSize()!=null))
            throw new AccessDeniedException("Snapshot unavailable");
        Long actor=getUserId();
        tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO table=tables.visibleTable(header.getTableId(),actor,SecurityUtils.isAdmin(actor));
        if(table==null || table.getDbId()==null || table.getDatasourceId()==null ||
                !Objects.equals(header.getDbId(),table.getDbId()) || !Objects.equals(header.getDatasourceId(),table.getDatasourceId()))
            throw new AccessDeniedException("Snapshot unavailable");
    }

    private McColumnLogDO read(Long id,boolean edit) {
        McColumnLogDO row=mcColumnLogService.getMcColumnLogById(id);
        if(row==null) throw new AccessDeniedException("Snapshot unavailable");
        check(row.getTableId(),edit);
        return row;
    }

    @Operation(summary = "查询元数据字段信息 - 日志列表")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    @GetMapping("/list")
    public CommonResult<PageResult<McColumnLogRespVO>> list(McColumnLogPageReqVO mcColumnLog) {
        check(mcColumnLog.getTableId(),false);
        PageResult<McColumnLogDO> page = mcColumnLogService.getMcColumnLogPage(mcColumnLog);
        return CommonResult.success(BeanUtils.toBean(page, McColumnLogRespVO.class));
    }

    @Operation(summary = "导出元数据字段信息 - 日志列表")
    @Log(title = "log.op.title.mc.column.log", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, McColumnLogPageReqVO exportReqVO) {
        check(exportReqVO.getTableId(),false);
        exportReqVO.setPageSize(PageParam.PAGE_SIZE_NONE);
        List<McColumnLogDO> list = (List<McColumnLogDO>) mcColumnLogService.getMcColumnLogPage(exportReqVO).getRows();
        ExcelUtil<McColumnLogRespVO> util = new ExcelUtil<>(McColumnLogRespVO.class);
        util.exportExcel(response, McColumnLogConvert.INSTANCE.convertToRespVOList(list), "Application Management Data");
    }

    @Operation(summary = "获取元数据字段信息 - 日志详细信息")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    @GetMapping(value = "/{id}")
    public CommonResult<McColumnLogRespVO> getInfo(@PathVariable("id") Long id) {
        McColumnLogDO mcColumnLogDO = read(id,false);
        return CommonResult.success(BeanUtils.toBean(mcColumnLogDO, McColumnLogRespVO.class));
    }

    @Operation(summary = "新增元数据字段信息 - 日志")
    @Log(title = "log.op.title.mc.column.log", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:edit')")
    @PostMapping
    public CommonResult<Long> add(@Valid @RequestBody McColumnLogSaveReqVO mcColumnLog) {
        check(mcColumnLog.getTableId(),true);
        mcColumnLog.setCreatorId(getUserId());
        mcColumnLog.setCreateBy(getNickName());
        mcColumnLog.setCreateTime(DateUtil.date());
        return CommonResult.toAjax(mcColumnLogService.createMcColumnLog(mcColumnLog));
    }

    @Operation(summary = "修改元数据字段信息 - 日志")
    @Log(title = "log.op.title.mc.column.log", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:edit')")
    @PutMapping
    public CommonResult<Integer> edit(@Valid @RequestBody McColumnLogSaveReqVO mcColumnLog) {
        read(mcColumnLog.getId(),true);
        check(mcColumnLog.getTableId(),true);
        mcColumnLog.setUpdatorId(getUserId());
        mcColumnLog.setUpdateBy(getNickName());
        mcColumnLog.setUpdateTime(DateUtil.date());
        return CommonResult.toAjax(mcColumnLogService.updateMcColumnLog(mcColumnLog));
    }

    @Operation(summary = "删除元数据字段信息 - 日志")
    @Log(title = "log.op.title.mc.column.log", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:edit')")
    @DeleteMapping("/{ids}")
    public CommonResult<Integer> remove(@PathVariable Long[] ids) {
        for(Long id:ids) read(id,true);
        return CommonResult.toAjax(mcColumnLogService.removeMcColumnLog(Arrays.asList(ids)));
    }

}
