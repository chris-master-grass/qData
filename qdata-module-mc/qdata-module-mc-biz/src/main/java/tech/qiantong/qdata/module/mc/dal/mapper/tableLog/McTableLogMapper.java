package tech.qiantong.qdata.module.mc.dal.mapper.tableLog;

import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogPageReqVO;
import tech.qiantong.qdata.module.mc.dal.dataobject.tableLog.McTableLogDO;
import tech.qiantong.qdata.mybatis.core.mapper.BaseMapperX;
import tech.qiantong.qdata.mybatis.core.query.LambdaQueryWrapperX;

/**
 * Metadata information - Log Mapper interface
 *
 * @author qdata
 * @date 2026-03-10
 */
public interface McTableLogMapper extends BaseMapperX<McTableLogDO> {

    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM mc_table_log l WHERE l.id=#{id} AND l.del_flag='0' " +
            "AND l.valid_flag='1' AND l.instance_id IS NOT NULL AND l.snapshot_size>0 AND EXISTS (" +
            "SELECT 1 FROM mc_column_log c WHERE c.table_id=l.id AND c.del_flag='0' GROUP BY c.table_id " +
            "HAVING COUNT(*)=l.snapshot_size AND COUNT(DISTINCT c.column_name)=l.snapshot_size " +
            "AND COUNT(DISTINCT c.column_id)=l.snapshot_size AND SUM(CASE WHEN c.task_id=l.task_id " +
            "AND c.db_id=l.db_id AND c.datasource_id=l.datasource_id AND c.valid_flag='1' THEN 1 ELSE 0 END)=l.snapshot_size)")
    int complete(@org.apache.ibatis.annotations.Param("id") Long id);

    @org.apache.ibatis.annotations.Select("SELECT id FROM mc_table_log WHERE table_id=#{table} AND db_id=#{db} " +
            "AND datasource_id=#{source} AND task_id=#{task} AND del_flag='0' ORDER BY id DESC LIMIT 1")
    Long latest(@org.apache.ibatis.annotations.Param("table") Long table, @org.apache.ibatis.annotations.Param("db") Long db,
            @org.apache.ibatis.annotations.Param("source") Long source, @org.apache.ibatis.annotations.Param("task") Long task);

    default PageResult<McTableLogDO> selectPage(McTableLogPageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<McTableLogDO>()
                .eq(reqVO.isReleased(), McTableLogDO::getId, reqVO.getPinnedId())
                .eqIfPresent(McTableLogDO::getDataType, reqVO.getDataType())
                .eqIfPresent(McTableLogDO::getTaskId, reqVO.getTaskId())
                .eqIfPresent(McTableLogDO::getTableId, reqVO.getTableId())
                .eqIfPresent(McTableLogDO::getDbId, reqVO.getDbId())
                .eqIfPresent(McTableLogDO::getDatasourceId, reqVO.getDatasourceId())
                .likeIfPresent(McTableLogDO::getTableName, reqVO.getTableName())
                .eqIfPresent(McTableLogDO::getTableComment, reqVO.getTableComment())
                .eqIfPresent(McTableLogDO::getSafetyLevelId, reqVO.getSafetyLevelId())
                .likeIfPresent(McTableLogDO::getDbName, reqVO.getDbName())
                .likeIfPresent(McTableLogDO::getSchemaName, reqVO.getSchemaName())
                .eqIfPresent(McTableLogDO::getStorageType, reqVO.getStorageType())
                .eqIfPresent(McTableLogDO::getStorageSize, reqVO.getStorageSize())
                .eqIfPresent(McTableLogDO::getBusinessLeader, reqVO.getBusinessLeader())
                .eqIfPresent(McTableLogDO::getBusinessLeaderPhone, reqVO.getBusinessLeaderPhone())
                .eqIfPresent(McTableLogDO::getTechLeader, reqVO.getTechLeader())
                .eqIfPresent(McTableLogDO::getTechLeaderPhone, reqVO.getTechLeaderPhone())
                .eqIfPresent(McTableLogDO::getMasterFlag, reqVO.getMasterFlag())
                .eqIfPresent(McTableLogDO::getTempFlag, reqVO.getTempFlag())
                .eqIfPresent(McTableLogDO::getDataQuality, reqVO.getDataQuality())
                .eqIfPresent(McTableLogDO::getUpdateType, reqVO.getUpdateType())
                .eqIfPresent(McTableLogDO::getUpdateMsg, reqVO.getUpdateMsg())
                .eqIfPresent(McTableLogDO::getCreateTime, reqVO.getCreateTime())
                .eqIfPresent(McTableLogDO::getDescription, reqVO.getDescription())
                .likeRight(org.apache.commons.lang3.StringUtils.isNotBlank(reqVO.getVersion()), McTableLogDO::getVersion, reqVO.getVersion())
                .orderByDesc(McTableLogDO::getVersion, McTableLogDO::getCreateTime, McTableLogDO::getId));
    }
}
