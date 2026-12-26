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

package tech.qiantong.qdata.module.da.controller.admin.asset;

import cn.hutool.core.date.DateUtil;
import cn.hutool.json.JSONObject;
import com.alibaba.fastjson2.JSONArray;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.DesensitizationPolicy;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tech.qiantong.qdata.common.annotation.Log;
import tech.qiantong.qdata.common.constant.HttpStatus;
import tech.qiantong.qdata.common.core.controller.BaseController;
import tech.qiantong.qdata.common.core.domain.AjaxResult;
import tech.qiantong.qdata.common.core.domain.CommonResult;
import tech.qiantong.qdata.common.core.domain.TreeData;
import tech.qiantong.qdata.common.core.page.PageParam;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.core.text.Convert;
import tech.qiantong.qdata.common.enums.BusinessType;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.da.service.asset.AssetPublicationService;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import tech.qiantong.qdata.common.utils.poi.ExcelUtil;
import tech.qiantong.qdata.module.att.api.Rel.dto.AttTagAssetRelReqDTO;
import tech.qiantong.qdata.module.att.api.Rel.dto.AttTagAssetRelRespDTO;
import tech.qiantong.qdata.module.att.api.service.cat.tag.IAttTagApiService;
import tech.qiantong.qdata.module.att.api.service.cat.tagRel.IAttTagAssetRelApiService;
import tech.qiantong.qdata.module.da.controller.admin.asset.vo.DaAssetPageReqVO;
import tech.qiantong.qdata.module.da.controller.admin.asset.vo.DaAssetRespVO;
import tech.qiantong.qdata.module.da.controller.admin.asset.vo.DaAssetSaveReqVO;
import tech.qiantong.qdata.module.da.controller.admin.assetColumn.vo.DaAssetColumnRelRuleVO;
import tech.qiantong.qdata.module.da.convert.asset.DaAssetConvert;
import tech.qiantong.qdata.module.da.dal.dataobject.asset.DaAssetDO;
import tech.qiantong.qdata.module.da.service.asset.IDaAssetService;
import tech.qiantong.qdata.neo4j.dto.LineageDTO;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Data Asset Controller
 *
 * @author lhs
 * @date 2025-01-21
 */
@Tag(name = "数据资产")
@RestController
@RequestMapping("/da/asset")
@Validated
public class DaAssetController extends BaseController {
    @Resource
    private AssetPublicationService publications;
    @Resource
    private IDaAssetService daAssetService;

    @Resource
    private IAttTagAssetRelApiService attTagAssetRelApiService;
    @Resource
    private IAttTagApiService attTagApiService;

    @Operation(summary = "查询数据资产列表")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/list")
    public CommonResult<PageResult<DaAssetRespVO>> list(DaAssetPageReqVO daAsset) {
        PageResult<DaAssetDO> page = daAssetService.getDaAssetPage(daAsset, "1");
        PageResult<DaAssetRespVO> result = BeanUtils.toBean(page, DaAssetRespVO.class);
        if (result.getRows().size() > 0) {
            for (DaAssetRespVO item : result.getRows()) {
                if (StringUtils.isNotBlank(item.getTags())) {
                    JSONArray tags = JSONArray.parse(item.getTags());
                    item.setTagIds(
                            tags.stream()
                                    .map(tag -> ((com.alibaba.fastjson2.JSONObject) tag).getString("tagId"))
                                    .collect(Collectors.toList())
                    );
                    item.setTagNames(
                            tags.stream()
                                    .map(tag -> ((com.alibaba.fastjson2.JSONObject) tag).getString("tagName"))
                                    .collect(Collectors.toList())
                    );
                }
            }
        }
        return CommonResult.success(result);
    }

    @Operation(summary = "查询数据资产列表不分页")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/listAll")
    public CommonResult<List<DaAssetRespVO>> listAll(DaAssetPageReqVO daAsset) {
        List<DaAssetDO> page = daAssetService.getDaAssetListAll(daAsset, "1");
        return CommonResult.success(BeanUtils.toBean(page, DaAssetRespVO.class));
    }

    /**
     * Process asset tag information
     *
     * @param bean PageResult<DaAssetRespVO>
     * @return PageResult<DaAssetRespVO>
     */
    @Deprecated
    @SuppressWarnings("unchecked")
    public PageResult<DaAssetRespVO> fillAssetTags(PageResult<DaAssetRespVO> bean) {
        List<DaAssetRespVO> rows = (List<DaAssetRespVO>) bean.getRows();
        if (CollectionUtils.isEmpty(rows)) {
            return bean;
        }

        List<AttTagAssetRelRespDTO> apiList = attTagAssetRelApiService.getApiList(new AttTagAssetRelReqDTO());
        Map<Long, String> collect1 = attTagApiService.getApiList()
                .stream()
                .collect(Collectors.toMap(s -> s.getId(), s -> s.getName()));
        Map<String, List<AttTagAssetRelRespDTO>> collect = apiList.stream()
                .collect(Collectors.groupingBy(s -> s.getAssetId()));
        for (DaAssetRespVO row : rows) {
            List<AttTagAssetRelRespDTO> attTagAssetRelRespDTOS = collect.get(Convert.toStr(row.getId()));
            row.setTagIds(new ArrayList<>());

            if (attTagAssetRelRespDTOS != null) {
                List<String> list = new ArrayList<>();
                List<String> listName = new ArrayList<>();

                for (AttTagAssetRelRespDTO attTagAssetRelRespDTO : attTagAssetRelRespDTOS) {
                    String name = collect1.get(Convert.toLong(attTagAssetRelRespDTO.getTagId()));
                    if (StringUtils.isNotEmpty(name)) {
                        listName.add(name);
                    }
                    list.add(attTagAssetRelRespDTO.getTagId());
                }

                row.setTagIds(list);
//                row.setTags(listName);
            }
        }
        bean.setRows(rows);
        return bean;
    }


    @Operation(summary = "查询数据资产列表")
    @PreAuthorize("@ss.hasPermi('att:tag:query')")
    @GetMapping("/listAssetTag")
    public CommonResult<PageResult<DaAssetRespVO>> listAssetTag(DaAssetPageReqVO daAsset) {
        if (CollectionUtils.isEmpty(daAsset.getTagIdList())) {
            return CommonResult.success(null);
        }

        PageResult<DaAssetDO> page = daAssetService.getDaAssetPage(daAsset, "1");
        PageResult<DaAssetRespVO> bean = BeanUtils.toBean(page, DaAssetRespVO.class);

        return CommonResult.success(bean);
    }

    @Deprecated
    @Operation(summary = "查询数据研发下的数据资产列表")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/dpp/list")
    public CommonResult<PageResult<DaAssetRespVO>> dppList(DaAssetPageReqVO daAsset) {
        PageResult<DaAssetDO> page = daAssetService.getDppAssetPage(daAsset);
        return CommonResult.success(this.fillAssetTags(BeanUtils.toBean(page, DaAssetRespVO.class)));
    }

    /**
     * Query by ID
     *
     * @param ids
     * @return
     */
    @Operation(summary = "查询数据资产列表")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/listByIds/{ids}")
    public CommonResult<PageResult<DaAssetRespVO>> list(@PathVariable("ids") List<Long> ids) {

        PageResult<DaAssetDO> page = daAssetService.getDaAssetByIds(ids);
        return CommonResult.success(BeanUtils.toBean(page, DaAssetRespVO.class));
    }

    @Operation(summary = "查询数据研发下的数据资产全部不分页列表")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/dpp/noPage/list")
    public AjaxResult dppNoPageList(DaAssetPageReqVO daAsset) {
        List<DaAssetDO> daAssetDOList = daAssetService.getDppAssetNoPageList(daAsset);
        return AjaxResult.success(daAssetDOList);
    }

    @Operation(summary = "查询资产表")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/getTablesByDataSourceId")
    public AjaxResult getTablesByDataSourceId(DaAssetPageReqVO daAsset) {
        List<DaAssetDO> tablesByDataSourceId = daAssetService.getTablesByDataSourceId(daAsset);
        return AjaxResult.success(tablesByDataSourceId);
    }


    @Operation(summary = "查询资产表")
    @PreAuthorize("@ss.hasPermi('da:asset:list')")
    @GetMapping("/getDaAssetRespList")
    public CommonResult<List<DaAssetRespVO>> getDaAssetRespList(DaAssetPageReqVO daAsset) {
        List<DaAssetDO> tablesByDataSourceId = daAssetService.getDaAssetList(daAsset);
        return CommonResult.success(BeanUtils.toBean(tablesByDataSourceId, DaAssetRespVO.class));
    }


    @Operation(summary = "导出数据资产列表")
    @PreAuthorize("@ss.hasPermi('da:asset:export')")
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, DaAssetPageReqVO exportReqVO) {
        exportReqVO.setPageSize(PageParam.PAGE_SIZE_NONE);
        List<DaAssetDO> list = (List<DaAssetDO>) daAssetService.getDaAssetPage(exportReqVO, "1").getRows();
        ExcelUtil<DaAssetRespVO> util = new ExcelUtil<>(DaAssetRespVO.class);
        util.exportExcel(response, DaAssetConvert.INSTANCE.convertToRespVOList(list), "App Management Data");
    }

    @Operation(summary = "导入数据资产列表")
    @PreAuthorize("@ss.hasPermi('da:asset:import')")
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, boolean updateSupport) throws Exception {
        ExcelUtil<DaAssetRespVO> util = new ExcelUtil<>(DaAssetRespVO.class);
        List<DaAssetRespVO> importExcelList = util.importExcel(file.getInputStream());
        String operName = getUsername();
        String message = daAssetService.importDaAsset(importExcelList, updateSupport, operName);
        return success(message);
    }

    @Operation(summary = "获取数据资产详细信息")
    @PreAuthorize("@ss.hasPermi('da:asset:query')")
    @GetMapping(value = "/{id}")
    public CommonResult<DaAssetRespVO> getInfo(@PathVariable("id") Long id) {
        return CommonResult.success(daAssetService.getDaAssetById(id));
    }

    @Operation(summary = "获取数据资产详细信息预览数据")
    @PreAuthorize("@ss.hasPermi('da:asset:query')")
    @PostMapping(value = "/preview")
    public AjaxResult getPreview(@RequestBody JSONObject jsonObject) {
        return readAssetPage(jsonObject, DesensitizationPolicy.PREVIEW);
    }

    @Operation(summary = "按导出场景重新校验并导出当前页资产数据")
    @PreAuthorize("@ss.hasPermi('da:asset:query') and @ss.hasPermi('da:asset:previewExport')")
    @PostMapping("/preview/export")
    public Object exportPreview(@RequestBody JSONObject request) throws IOException {
        Integer size = request.getInt("pageSize");
        if (size == null || size < 1 || size > 1000 || request.getInt("pageNum", 0) < 1) {
            return error("请指定有效页码，每次最多导出 1000 条记录。");
        }
        AjaxResult result = readAssetPage(request, DesensitizationPolicy.EXPORT);
        if (!(result.get("data") instanceof Map)) return result;
        Map<?, ?> page = (Map<?, ?>) result.get("data");
        List<Map<String, Object>> columns = (List<Map<String, Object>>) page.get("columns");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) page.get("tableData");
        if (columns == null || columns.isEmpty() || rows.size() > size) return warn("无法导出，字段或分页信息异常。");
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            org.apache.poi.ss.usermodel.Sheet sheet = book.createSheet("资产数据");
            Row header = sheet.createRow(0);
            List<String> fields = new ArrayList<>();
            for (Map<String, Object> column : columns) {
                String field = (String) column.get("field");
                header.createCell(fields.size()).setCellValue(field);
                fields.add(field);
            }
            int index = 1;
            for (Map<String, Object> row : rows) {
                Row line = sheet.createRow(index++);
                for (int col = 0; col < fields.size(); col++) {
                    Object value = row.get(fields.get(col));
                    if (value != null) line.createCell(col).setCellValue(value.toString());
                }
            }
            book.write(bytes);
            return ResponseEntity.ok()
                    .header("Cache-Control", "no-store")
                    .header("Content-Disposition", "attachment; filename=asset-" + request.getLong("id") + ".xlsx")
                    .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                    .body(bytes.toByteArray());
        }
    }

    private AjaxResult readAssetPage(JSONObject jsonObject, String scene) {
        Long assetId = jsonObject.getLong("id");
        if (assetId == null || jsonObject.containsKey("taskId") || jsonObject.containsKey("tableName")) {
            return error("请指定有效的预览资产。");
        }
        Long userId = getUserId();
        if (userId == null) {
            return AjaxResult.error(HttpStatus.FORBIDDEN, "无权预览此资产。");
        }
        boolean checkingPolicy = false;
        String restricted = DesensitizationPolicy.EXPORT.equals(scene)
                ? "导出受限，字段绑定或导出脱敏规则缺失或不可用。"
                : "预览受限，脱敏规则缺失或不可用，请联系管理员检查配置。";
        try {
            Map<String, Object> columnData = daAssetService.getColumnData(jsonObject);
            if (columnData == null || !(columnData.get("tableData") instanceof List)) {
                return error("资产查询失败，请检查数据源和数据表。");
            }
            checkingPolicy = true;
            List<Map<String, Object>> rows = daAssetService.dataMaskings(assetId,
                    (List<Map<String, Object>>) columnData.get("tableData"), userId, scene);
            if (rows == null) {
                return warn(restricted);
            }
            columnData.put("tableData", rows);
            return success(columnData);
        } catch (RuntimeException ex) {
            if (ex instanceof ServiceException && "da.asset.preview.mapping".equals(((ServiceException) ex).getI18nCode())) {
                return warn(ex.getMessage());
            }
            logger.warn("Asset preview failed, assetId={}, checkingPolicy={}", assetId, checkingPolicy);
            return checkingPolicy ? warn(restricted) : error("资产查询失败，请检查数据源、数据表或筛选条件。");
        }
    }

    @Operation(summary = "数据资产绑定资源")
    @PreAuthorize("@ss.hasPermi('da:asset:edit')")
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.INSERT)
    @PostMapping("/bindResources")
    public CommonResult<Long> bindResources(@Valid @RequestBody DaAssetSaveReqVO daAsset) {
        daAsset.setUpdatorId(getUserId());
        daAsset.setUpdateBy(getNickName());
        daAsset.setUpdateTime(DateUtil.date());
        return CommonResult.toAjax(daAssetService.createDaAssetBindResources(daAsset));
    }

    @Operation(summary = "新增数据资产")
    @PreAuthorize("@ss.hasPermi('da:asset:add')")
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.INSERT)
    @PostMapping
    public CommonResult<Long> add(@Valid @RequestBody DaAssetSaveReqVO daAsset) {
        daAsset.setCreatorId(getUserId());
        daAsset.setCreateBy(getNickName());
        daAsset.setCreateTime(DateUtil.date());
        return CommonResult.toAjax(daAssetService.createDaAssetNew(daAsset));
    }

    @Operation(summary = "批量新增数据资产")
    @PreAuthorize("@ss.hasPermi('da:asset:add')") // Can also configure da:asset:batchAdd separately
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.INSERT)
    @PostMapping("/batch")
    public CommonResult<List<Long>> batchAdd(@Valid @RequestBody List<DaAssetSaveReqVO> daAssetList) {
        Long userId = getUserId();
        String nickName = getNickName();
        Date now = DateUtil.date();

        for (DaAssetSaveReqVO daAsset : daAssetList) {
            daAsset.setCreatorId(userId);
            daAsset.setCreateBy(nickName);
            daAsset.setCreateTime(now);
        }

        return CommonResult.success(daAssetService.createDaAssetBatchNew(daAssetList));
    }

    @Operation(summary = "修改数据资产")
    @PreAuthorize("@ss.hasPermi('da:asset:edit')")
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.UPDATE)
    @PutMapping
    public CommonResult<Integer> edit(@Valid @RequestBody DaAssetSaveReqVO daAsset) {
        daAsset.setUpdatorId(getUserId());
        daAsset.setUpdateBy(getNickName());
        daAsset.setUpdateTime(DateUtil.date());
        return CommonResult.toAjax(daAssetService.updateDaAssetNew(daAsset));
    }

    @Operation(summary = "删除数据资产")
    @PreAuthorize("@ss.hasPermi('da:asset:remove')")
    @Log(title = "log.op.title.da.asset", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ID}")
    public CommonResult<Integer> remove(@PathVariable Long ID) {
        return CommonResult.toAjax(daAssetService.removeDaAsset(ID));
    }

    @Log(title = "log.op.title.da.discovery.task.trigger", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('da:asset:edit')")
    @PutMapping("/startDaDiscoveryTask")
    public AjaxResult startDaDiscoveryTask(@Valid @RequestBody DaAssetSaveReqVO daAsset) {
        if (daAsset.getId() == null) {
            return error("请选择要刷新统计的表资产。");
        }
        return daAssetService.startDaAssetDatasourceTask(daAsset.getId());
    }

    @GetMapping("/listRelRule")
    public CommonResult<List<DaAssetColumnRelRuleVO>> listRelRule(@RequestParam Long id, @RequestParam String type) {
        List<DaAssetColumnRelRuleVO> vos = daAssetService.listRelRule(id, type);
        return CommonResult.success(vos);
    }

    @GetMapping("/listRelRule/v2")
    public CommonResult<List<DaAssetColumnRelRuleVO>> listRelRule(@RequestParam Long datasourceId,
                                                                  @RequestParam String tableName,
                                                                  @RequestParam String type) {
        List<DaAssetColumnRelRuleVO> vos = daAssetService.listRelRule(datasourceId, tableName, type);
        return CommonResult.success(vos);
    }


    @GetMapping("/{id}/publication")
    @PreAuthorize("@ss.hasPermi('da:asset:query')")
    public CommonResult<java.util.Map<String,Object>> publication(@PathVariable Long id) {
        return CommonResult.success(publications.read(id));
    }

    @PostMapping("/{id}/publication")
    @PreAuthorize("@ss.hasPermi('da:asset:edit')")
    @Log(title = "资产发布", businessType = BusinessType.UPDATE)
    public CommonResult<Long> publish(@PathVariable Long id, @RequestBody AssetPublicationService.Request request) {
        return CommonResult.success(publications.change(id,request,true));
    }

    @PostMapping("/{id}/publication/withdraw")
    @PreAuthorize("@ss.hasPermi('da:asset:edit')")
    @Log(title = "撤销发布", businessType = BusinessType.UPDATE)
    public CommonResult<Long> withdraw(@PathVariable Long id, @RequestBody AssetPublicationService.Request request) {
        return CommonResult.success(publications.change(id,request,false));
    }

    @PreAuthorize("@ss.hasPermi('da:asset:query')")
    @GetMapping("/dataLineage/{id}")
    public CommonResult<LineageDTO> dataLineage(@PathVariable Long id) {
        return CommonResult.success(daAssetService.dataLineage(id));
    }

    @Operation(summary = "获取树类目数据（多个数据组合而来）")
    @GetMapping("/getTreeData")
    public CommonResult<List<TreeData>> getTree() {
        return CommonResult.success(daAssetService.getTreeData());
    }
}
