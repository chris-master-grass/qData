package tech.qiantong.qdata.module.system.dal.mapper.dashboard;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO.Daily;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO.Outcome;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO.Total;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface DashboardMapper {
    boolean canAccess(@Param("userId") Long userId, @Param("admin") boolean admin,
                      @Param("projectId") Long projectId, @Param("projectCode") String projectCode);

    List<String> grants(@Param("userId") Long userId, @Param("projectId") Long projectId);

    Total total(@Param("kind") String kind, @Param("projectId") Long projectId, @Param("projectCode") String projectCode,
                @Param("previous") LocalDateTime previous, @Param("recent") LocalDateTime recent,
                @Param("until") LocalDateTime until);

    Outcome sources();

    Outcome executions(@Param("kind") String kind, @Param("projectId") Long projectId,
                       @Param("projectCode") String projectCode, @Param("today") LocalDateTime today,
                       @Param("until") LocalDateTime until);

    List<Daily> calls(@Param("recent") LocalDateTime recent, @Param("until") LocalDateTime until);

    List<Daily> nodes(@Param("projectId") Long projectId, @Param("projectCode") String projectCode,
                      @Param("recent") LocalDateTime recent, @Param("until") LocalDateTime until);
}
