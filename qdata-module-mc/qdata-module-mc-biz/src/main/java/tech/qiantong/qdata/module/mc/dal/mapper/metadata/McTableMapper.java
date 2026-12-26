package tech.qiantong.qdata.module.mc.dal.mapper.metadata;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.google.common.collect.Sets;
import org.apache.commons.collections4.CollectionUtils;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.common.utils.StringUtils;
import tech.qiantong.qdata.module.mc.controller.admin.metadata.vo.McTablePageReqVO;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McDbDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;
import tech.qiantong.qdata.mybatis.core.mapper.BaseMapperX;
import tech.qiantong.qdata.mybatis.core.query.BizDataScopeQueryHelper;
import tech.qiantong.qdata.mybatis.core.query.MPJLambdaWrapperX;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Metadata information Mapper interface
 *
 * @author qdata
 * @date 2026-02-11
 */
public interface McTableMapper extends BaseMapperX<McTableDO> {

    @org.apache.ibatis.annotations.Update("UPDATE mc_table SET last_collected_at=NOW(6),header_pending=#{pending} " +
            "WHERE id=#{id} AND del_flag='0'")
    int observed(@Param("id") Long id, @Param("pending") int pending);

    @org.apache.ibatis.annotations.Insert("INSERT INTO mc_table_header_event " +
            "(table_id,task_id,instance_id,old_kind,new_kind,old_comment,new_comment) " +
            "VALUES(#{table},#{task},#{instance},#{oldKind},#{newKind},#{oldComment},#{newComment})")
    int headerEvent(@Param("table") Long table, @Param("task") Long task, @Param("instance") Long instance,
                    @Param("oldKind") String oldKind, @Param("newKind") String newKind,
                    @Param("oldComment") String oldComment, @Param("newComment") String newComment);

    @Select("SELECT COUNT(*) FROM mc_table_header_event WHERE table_id=#{id} AND instance_id=#{instance}")
    int hasHeaderEvent(@Param("id") Long id, @Param("instance") Long instance);

    @Select("SELECT id,instance_id AS instanceId,task_id AS taskId,old_kind AS oldKind,new_kind AS newKind,"+
            "old_comment AS oldComment,new_comment AS newComment,recorded_at AS recordedAt "+
            "FROM mc_table_header_event WHERE table_id=#{id} ORDER BY id DESC LIMIT 100")
    List<java.util.Map<String,Object>> headerEvents(@Param("id") Long id);

    // Resolve ownership from the current table and an active project membership, never request IDs.
    @Select("SELECT t.id,t.table_name AS tableName,t.db_name AS dbName,t.schema_name AS schemaName,t.datasource_id AS datasourceId, t.db_id AS dbId, t.status, t.released_log_id AS releasedLogId " +
            "FROM mc_table t JOIN mc_db d ON d.id=t.db_id AND d.datasource_id=t.datasource_id " +
            "JOIN da_datasource s ON s.id=t.datasource_id " +
            "WHERE t.id=#{id} AND t.del_flag='0' AND d.del_flag='0' AND s.del_flag='0' " +
            "AND (#{admin}=1 OR EXISTS (SELECT 1 FROM da_datasource_project_rel r " +
            "JOIN att_project p ON p.id=r.project_id AND p.code=r.project_code AND p.del_flag='0' AND p.valid_flag='1' " +
            "JOIN att_project_user_rel u ON u.project_id=p.id AND u.del_flag='0' AND u.valid_flag='1' " +
            "WHERE r.datasource_id=t.datasource_id AND r.valid_flag='1' AND u.user_id=#{userId}))")
    McTableDO visibleTable(@Param("id") Long id, @Param("userId") Long userId, @Param("admin") boolean admin);

    default PageResult<McTableDO> selectPage(McTablePageReqVO reqVO) {
        // Define the sorting field (prevent SQL injection, consistent with the database field name)
        boolean selfScopeWithUnassigned = BizDataScopeQueryHelper.useSelfScopeWithUnassigned(
                reqVO.getBizScopeMode(), reqVO.getBizScopeIncludeUnassigned(), reqVO.getBusinessLeader());
        boolean deptScopeWithUnassigned = BizDataScopeQueryHelper.useDeptScopeWithUnassigned(
                reqVO.getBizScopeMode(), reqVO.getBizScopeIncludeUnassigned(), reqVO.getResponsibleDept());
        Set<String> allowedColumns = Sets.newHashSet("id", "create_time", "update_time", "audit_time", "data_quality");
        MPJLambdaWrapperX<McTableDO> lambdaWrapperX = new MPJLambdaWrapperX<>();
        lambdaWrapperX.selectAll(McTableDO.class)
                .select("job.name AS taskName","plan.cron_expression AS cronExpression",
                        "plan.scheduler AS scheduleEngine","plan.status AS scheduleStatus")
                .leftJoin("mc_task job ON job.id=t.task_id AND job.del_flag='0'")
                .leftJoin("mc_task_scheduler plan ON plan.id=(SELECT MAX(sch.id) FROM mc_task_scheduler sch "+
                          "WHERE sch.task_id=job.id AND sch.del_flag='0' AND sch.valid_flag='1')")
                .select("d.source_system_id",
                        "d.source_system_name",
                        "(CASE WHEN da.ID IS NULL THEN '0' ELSE '1' END) AS dssetFlag"
                        , "t4.DATASOURCE_NAME AS datasourceName"
                        , "t4.DATASOURCE_TYPE AS datasourceType"
                        , "u.PHONENUMBER AS createPhoneNumber"
                        , "u2.PHONENUMBER AS updatePhoneNumber"
                )
                .leftJoin("MC_DB d ON t.DB_ID=d.id")
                .leftJoin("SYSTEM_USER u on t.CREATOR_ID = u.USER_ID AND u.DEL_FLAG = '0'")
                .leftJoin("SYSTEM_USER u2 on t.UPDATER_ID = u2.USER_ID AND u2.DEL_FLAG = '0'")
                .leftJoin("DA_ASSET da ON da.TABLE_ID = t.ID AND da.DEL_FLAG = '0'")
                .leftJoin("DA_DATASOURCE t4 ON t.datasource_id = t4.id AND t4.DEL_FLAG = '0'");
        if (Boolean.TRUE.equals(reqVO.getPhysical())) {
            lambdaWrapperX.select("CASE WHEN NULLIF(TRIM(t4.ip),'') IS NULL OR t4.port IS NULL THEN CONCAT('source:',t.datasource_id) "+
                    "ELSE SHA2(JSON_ARRAY(LOWER(t4.datasource_type),LOWER(TRIM(t4.ip)),t4.port),256) END AS physicalEndpoint");
        }
        lambdaWrapperX.eqIfPresent(McTableDO::getTaskId, reqVO.getTaskId())
                .eqIfPresent(McTableDO::getDbId, reqVO.getDbId())
                .eqIfPresent(McTableDO::getDatasourceId, reqVO.getDatasourceId())
                .eqIfPresent(McTableDO::getVersion, reqVO.getVersion())
                .eqIfPresent(McTableDO::getReleasedVersion, reqVO.getReleasedVersion())
                .likeIfPresent(McTableDO::getTableName, reqVO.getTableName())
                .likeIfPresent(McTableDO::getTableComment, reqVO.getTableComment())
                .eqIfPresent(McTableDO::getSafetyLevelId, reqVO.getSafetyLevelId())
                .likeIfPresent(McTableDO::getDbName, reqVO.getDbName())
                .likeIfPresent(McTableDO::getSchemaName, reqVO.getSchemaName())
                .eqIfPresent(McTableDO::getStorageType, reqVO.getStorageType())
                .eqIfPresent(McTableDO::getStorageSize, reqVO.getStorageSize())
                .eqIfPresent(McTableDO::getBusinessLeaderPhone, reqVO.getBusinessLeaderPhone())
                .eqIfPresent(McTableDO::getTechLeader, reqVO.getTechLeader())
                .eqIfPresent(McTableDO::getTechLeaderPhone, reqVO.getTechLeaderPhone())
                .eqIfPresent(McTableDO::getMasterFlag, reqVO.getMasterFlag())
                .eqIfPresent(McTableDO::getTempFlag, reqVO.getTempFlag())
                .eqIfPresent(McTableDO::getDataQuality, reqVO.getDataQuality())
                .eqIfPresent(McTableDO::getAuditStatus, reqVO.getAuditStatus())
                .eqIfPresent(McTableDO::getAuditTime, reqVO.getAuditTime())
                .eqIfPresent(McTableDO::getStatus, reqVO.getStatus())
                .eqIfPresent(McTableDO::getCreateTime, reqVO.getCreateTime())
                .eqIfPresent(McTableDO::getDescription, reqVO.getDescription())
                .orderBy(reqVO.getOrderByColumn(), reqVO.getIsAsc(), allowedColumns);
        lambdaWrapperX.and(StringUtils.isNotBlank(reqVO.getKeyWord()), wrapper ->
                wrapper.like(McTableDO::getTableName, reqVO.getKeyWord())
                        .or()
                        .like(McTableDO::getTableComment, reqVO.getKeyWord()));
        lambdaWrapperX.notIn(StringUtils.isNotBlank(reqVO.getHideTableIds()),McTableDO::getId, reqVO.getHideTableIds() != null ? Arrays.asList(reqVO.getHideTableIds().split(",")) : null);
        lambdaWrapperX.apply(selfScopeWithUnassigned, "(t.BUSINESS_LEADER = {0} OR (t.BUSINESS_LEADER IS NULL AND t.RESPONSIBLE_DEPT IS NULL))", reqVO.getBusinessLeader());
        lambdaWrapperX.eq(!selfScopeWithUnassigned && reqVO.getBusinessLeader() != null, McTableDO::getBusinessLeader, reqVO.getBusinessLeader());
        lambdaWrapperX.apply(deptScopeWithUnassigned, "(t.RESPONSIBLE_DEPT = {0} OR (t.BUSINESS_LEADER IS NULL AND t.RESPONSIBLE_DEPT IS NULL))", reqVO.getResponsibleDept());
        lambdaWrapperX.eq(!deptScopeWithUnassigned && reqVO.getResponsibleDept() != null, McTableDO::getResponsibleDept, reqVO.getResponsibleDept());
        String source = reqVO.getSourceSystemId();
        if (StringUtils.isNotBlank(source) && !"0".equals(source)) {
            if (source.matches("[1-9][0-9]{0,17}")) {
                lambdaWrapperX.apply("d.SOURCE_SYSTEM_ID = {0}", Long.valueOf(source));
            } else {
                lambdaWrapperX.apply("1 = 0");
            }
        }
        // Construct dynamic query conditions
        return selectPage(reqVO, lambdaWrapperX);
    }

    default PageResult<McTableDO> getMcTablelist(McTablePageReqVO reqVO){
        boolean selfScopeWithUnassigned = BizDataScopeQueryHelper.useSelfScopeWithUnassigned(
                reqVO.getBizScopeMode(), reqVO.getBizScopeIncludeUnassigned(), reqVO.getBusinessLeader());
        boolean deptScopeWithUnassigned = BizDataScopeQueryHelper.useDeptScopeWithUnassigned(
                reqVO.getBizScopeMode(), reqVO.getBizScopeIncludeUnassigned(), reqVO.getResponsibleDept());
        MPJLambdaWrapperX<McTableDO> lambdaWrapperX = new MPJLambdaWrapperX<>();
        lambdaWrapperX.selectAll(McTableDO.class)
                .select("t2.CRON_EXPRESSION as cronExpression")
                .leftJoin("MC_TASK_SCHEDULER t2 on t.TASK_ID= t2.TASK_ID and t2.DEL_FLAG = '0'");
        lambdaWrapperX
                .eq(reqVO.getTaskId() != null , McTableDO::getTaskId, reqVO.getTaskId())
                .apply(selfScopeWithUnassigned, "(t.BUSINESS_LEADER = {0} OR (t.BUSINESS_LEADER IS NULL AND t.RESPONSIBLE_DEPT IS NULL))", reqVO.getBusinessLeader())
                .eq(!selfScopeWithUnassigned && reqVO.getBusinessLeader() != null, McTableDO::getBusinessLeader, reqVO.getBusinessLeader())
                .apply(deptScopeWithUnassigned, "(t.RESPONSIBLE_DEPT = {0} OR (t.BUSINESS_LEADER IS NULL AND t.RESPONSIBLE_DEPT IS NULL))", reqVO.getResponsibleDept())
                .eq(!deptScopeWithUnassigned && reqVO.getResponsibleDept() != null, McTableDO::getResponsibleDept, reqVO.getResponsibleDept())
                .in(CollectionUtils.isNotEmpty(reqVO.getDbIdList()),McTableDO::getDbId, reqVO.getDbIdList())
                .and(StringUtils.isNotBlank(reqVO.getKeyWord()), wrapper ->
                        wrapper.like(McTableDO::getTableName, reqVO.getKeyWord())
                                .or()
                                .like(McTableDO::getTableComment, reqVO.getKeyWord()))
                .orderByStr(StringUtils.isNotBlank(reqVO.getOrderByColumn()), StringUtils.equals("asc", reqVO.getIsAsc()), StringUtils.isNotBlank(reqVO.getOrderByColumn()) ? Arrays.asList(reqVO.getOrderByColumn().split(",")) : null);
        // Construct dynamic query conditions
        return selectPage(reqVO, lambdaWrapperX);
    }
    default List<McTableDO> getMcTableListAsset(McTablePageReqVO reqVO){
        boolean selfScopeWithUnassigned = BizDataScopeQueryHelper.useSelfScopeWithUnassigned(
                reqVO.getBizScopeMode(), reqVO.getBizScopeIncludeUnassigned(), reqVO.getBusinessLeader());
        boolean deptScopeWithUnassigned = BizDataScopeQueryHelper.useDeptScopeWithUnassigned(
                reqVO.getBizScopeMode(), reqVO.getBizScopeIncludeUnassigned(), reqVO.getResponsibleDept());
        MPJLambdaWrapperX<McTableDO> lambdaWrapperX = new MPJLambdaWrapperX<>();

        lambdaWrapperX.selectAll(McTableDO.class)
                .select("t2.CRON_EXPRESSION as cronExpression")
                .select("COALESCE(c1.columnCount, 0) as columnCount")
                .leftJoin("MC_TASK_SCHEDULER t2 on t.TASK_ID = t2.TASK_ID and t2.DEL_FLAG = '0'")
                .leftJoin("(SELECT TABLE_ID, COUNT(1) AS columnCount FROM MC_COLUMN WHERE DEL_FLAG = '0' GROUP BY TABLE_ID) c1 on c1.TABLE_ID = t.ID");

        lambdaWrapperX
                .eq(reqVO.getTaskId() != null, McTableDO::getTaskId, reqVO.getTaskId())
                .apply(selfScopeWithUnassigned, "(t.BUSINESS_LEADER = {0} OR (t.BUSINESS_LEADER IS NULL AND t.RESPONSIBLE_DEPT IS NULL))", reqVO.getBusinessLeader())
                .eq(!selfScopeWithUnassigned && reqVO.getBusinessLeader() != null, McTableDO::getBusinessLeader, reqVO.getBusinessLeader())
                .apply(deptScopeWithUnassigned, "(t.RESPONSIBLE_DEPT = {0} OR (t.BUSINESS_LEADER IS NULL AND t.RESPONSIBLE_DEPT IS NULL))", reqVO.getResponsibleDept())
                .eq(!deptScopeWithUnassigned && reqVO.getResponsibleDept() != null, McTableDO::getResponsibleDept, reqVO.getResponsibleDept())
                .eq(StringUtils.isNotBlank(reqVO.getPortalVisible()), McTableDO::getPortalVisible, reqVO.getPortalVisible())
                .in(CollectionUtils.isNotEmpty(reqVO.getDbIdList()), McTableDO::getDbId, reqVO.getDbIdList())
                .and(StringUtils.isNotBlank(reqVO.getKeyWord()), wrapper ->
                        wrapper.like(McTableDO::getTableName, reqVO.getKeyWord())
                                .or()
                                .like(McTableDO::getTableComment, reqVO.getKeyWord()))
                .orderByStr(
                        StringUtils.isNotBlank(reqVO.getOrderByColumn()),
                        StringUtils.equals("asc", reqVO.getIsAsc()),
                        StringUtils.isNotBlank(reqVO.getOrderByColumn())
                                ? Arrays.asList(reqVO.getOrderByColumn().split(","))
                                : null
                );

        return selectList(lambdaWrapperX);
    }

    default McTableDO findById(Long id) {
        MPJLambdaWrapperX<McTableDO> lambdaWrapperX = new MPJLambdaWrapperX<>();
        lambdaWrapperX.selectAll(McTableDO.class)
                .select("job.name AS taskName","plan.cron_expression AS cronExpression",
                        "plan.scheduler AS scheduleEngine","plan.status AS scheduleStatus")
                .leftJoin("mc_task job ON job.id=t.task_id AND job.del_flag='0'")
                .leftJoin("mc_task_scheduler plan ON plan.id=(SELECT MAX(sch.id) FROM mc_task_scheduler sch "+
                          "WHERE sch.task_id=job.id AND sch.del_flag='0' AND sch.valid_flag='1')")
                .select("(SELECT u.NICK_NAME FROM SYSTEM_USER u WHERE u.USER_ID = t.BUSINESS_LEADER) businessLeaderName")
                .select("(SELECT n.NICK_NAME FROM SYSTEM_USER n WHERE n.USER_ID = t.TECH_LEADER) techLeaderName")
//                .select("(SELECT s.SENSITIVE_LEVEL FROM DG_SENSITIVE_LEVEL s WHERE s.ID = t.SAFETY_LEVEL_ID) safetyLevelName")
                .eq(McTableDO::getId, id);
        return selectOne(lambdaWrapperX);
    }


    default boolean existsByDbId(Long dbId) {
        return exists(Wrappers.lambdaQuery(McTableDO.class)
                .eq(McTableDO::getDbId, dbId));
    }

    default boolean existsByDbIds(Collection<Long> dbIds) {
        return exists(Wrappers.lambdaQuery(McTableDO.class)
                .in(McTableDO::getDbId, dbIds));
    }
}
