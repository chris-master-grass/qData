package tech.qiantong.qdata.module.mc.service.tableLog.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.utils.object.BeanUtils;
import tech.qiantong.qdata.module.mc.controller.admin.metadata.vo.McTableSaveReqVO;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogPageReqVO;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogSaveReqVO;
import tech.qiantong.qdata.module.mc.dal.dataobject.tableLog.McTableLogDO;
import tech.qiantong.qdata.module.mc.dal.mapper.tableLog.McTableLogMapper;
import tech.qiantong.qdata.module.mc.service.tableLog.IMcTableLogService;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Metadata information - Log Service business layer processing
 *
 * @author qdata
 * @date 2026-03-10
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class McTableLogServiceImpl  extends ServiceImpl<McTableLogMapper,McTableLogDO> implements IMcTableLogService {
    @Resource
    private McTableLogMapper mcTableLogMapper;

    @Override
    public PageResult<McTableLogDO> getMcTableLogPage(McTableLogPageReqVO pageReqVO) {
        PageResult<McTableLogDO> page = mcTableLogMapper.selectPage(pageReqVO);
        for (McTableLogDO row : page.getRows()) {
            row.setComplete(row.getSnapshotSize() != null && mcTableLogMapper.complete(row.getId()) == 1);
        }
        return page;
    }

    @Override
    public Long createMcTableLog(McTableLogSaveReqVO createReqVO) {
        McTableLogDO mcTableLogDO = BeanUtils.toBean(createReqVO, McTableLogDO.class);
        mcTableLogDO.setVersion(getVersion());
        mcTableLogMapper.insert(mcTableLogDO);
        return mcTableLogDO.getId();
    }

    @Override
    public int updateMcTableLog(McTableLogSaveReqVO updateReqVO) {
        // Related verification

        // Update metadata information - log
        McTableLogDO updateMcTableLogDO = BeanUtils.toBean(updateReqVO, McTableLogDO.class);
        return mcTableLogMapper.updateById(updateMcTableLogDO);
    }
    @Override
    public int removeMcTableLog(Collection<Long> idList) {
        // Delete metadata information in batches - Log
        return mcTableLogMapper.deleteBatchIds(idList);
    }

    @Override
    public McTableLogDO getMcTableLogById(Long id) {
        McTableLogDO row = mcTableLogMapper.selectById(id);
        if (row != null) row.setComplete(mcTableLogMapper.complete(id) == 1);
        return row;
    }

    @Override
    public List<McTableLogDO> getMcTableLogList() {
        return mcTableLogMapper.selectList();
    }

    /**
     * Add metadata version change log based on metadata table information
     * @param table metadata table information
     * @return metadata version change log id
     */
    @Override
    public boolean needsBaseline(McTableSaveReqVO table) {
        Long id = mcTableLogMapper.latest(table.getId(), table.getDbId(), table.getDatasourceId(), table.getTaskId());
        if (id == null) return true;
        McTableLogDO header = mcTableLogMapper.selectById(id);
        if (header == null) throw new IllegalStateException("Missing snapshot header");
        if (header.getSnapshotSize() == null) return true;
        verifySnapshot(id);
        return false;
    }

    @Override
    public boolean hasSnapshot(Long instanceId, McTableSaveReqVO table) {
        if (instanceId == null) throw new IllegalArgumentException("Missing collection instance");
        McTableLogDO previous = mcTableLogMapper.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery(McTableLogDO.class)
                .eq(McTableLogDO::getInstanceId, instanceId).eq(McTableLogDO::getTaskId, table.getTaskId())
                .eq(McTableLogDO::getDbId, table.getDbId()).eq(McTableLogDO::getTableName, table.getTableName()));
        if (previous == null) return false;
        verifySnapshot(previous.getId());
        return true;
    }

    @Override
    public Long createSnapshot(McTableSaveReqVO table, Long instanceId, int size) {
        if (instanceId == null || size < 1) throw new IllegalArgumentException("Missing snapshot fields");
        McTableLogDO row = BeanUtils.toBean(convertMcTableLogSaveReqVO(table), McTableLogDO.class);
        row.setInstanceId(instanceId);
        row.setDataType("2");
        row.setSnapshotSize(size);
        row.setVersion(getVersion());
        row.setValidFlag(true);
        if (mcTableLogMapper.insert(row) != 1 || row.getId() == null) throw new IllegalStateException("Missing snapshot");
        return row.getId();
    }

    @Override
    public void verifySnapshot(Long logId) {
        if (mcTableLogMapper.complete(logId) != 1) throw new IllegalStateException("Incomplete snapshot");
    }

    @Override
    public Map<Long, McTableLogDO> getMcTableLogMap() {
        List<McTableLogDO> mcTableLogList = mcTableLogMapper.selectList();
        return mcTableLogList.stream()
                .collect(Collectors.toMap(
                        McTableLogDO::getId,
                        mcTableLogDO -> mcTableLogDO,
                        // Keep existing values
                        (existing, replacement) -> existing
                ));
    }

    /**
     * Generate version number Vyyyy.MM.ddHHmm based on time
     * @return version number
     */
    public  String getVersion(){
        return "V" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.ddHHmmssSSS"));
    }


    public McTableLogSaveReqVO convertMcTableLogSaveReqVO(McTableSaveReqVO mcTableLogDO){
        McTableLogSaveReqVO bean = BeanUtils.toBean(mcTableLogDO, McTableLogSaveReqVO.class);
        bean.setTableId(mcTableLogDO.getId());
        bean.setId(null);
        return bean;
    }

}
