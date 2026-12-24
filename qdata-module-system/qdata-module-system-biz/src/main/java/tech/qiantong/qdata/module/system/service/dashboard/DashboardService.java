package tech.qiantong.qdata.module.system.service.dashboard;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import tech.qiantong.qdata.common.core.domain.model.LoginUser;
import tech.qiantong.qdata.common.utils.SecurityUtils;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO.*;
import tech.qiantong.qdata.module.system.dal.mapper.dashboard.DashboardMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {
    private static final String INTEGRATION = "dpp:integratioTask:list";
    private static final String DEVELOPMENT = "dpp:developTask:list";
    private static final String JOB = "dpp:jobTask:list";
    private final DashboardMapper mapper;

    public DashboardVO overview(LoginUser user, Long projectId, String projectCode) {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        LocalDateTime today = now.toLocalDate().atStartOfDay();
        LocalDateTime recent = today.minusDays(6);
        LocalDateTime previous = recent.minusDays(7);
        List<String> dates = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            dates.add(recent.plusDays(i).toLocalDate().toString());
        }

        Long userId = user.getUserId();
        boolean admin = SecurityUtils.isAdmin(userId);
        boolean member = projectId != null && projectCode != null && !projectCode.trim().isEmpty()
                && mapper.canAccess(userId, admin, projectId, projectCode);
        Set<String> grants = new HashSet<>();
        if (!admin) {
            grants.addAll(mapper.grants(userId, member ? projectId : null));
            grants.retainAll(user.getPermissions() == null ? Collections.emptySet() : user.getPermissions());
        }
        boolean integration = member && (admin || grants.contains(INTEGRATION));
        boolean development = member && (admin || grants.contains(DEVELOPMENT));
        boolean jobs = member && (admin || grants.contains(JOB));
        boolean batchRuns = integration && (admin || grants.contains("dpp:integratioTask:instance:list"));
        boolean devRuns = development && (admin || grants.contains("dpp:developTask:instance:list"));

        Map<String, Metric<Total>> totals = new LinkedHashMap<>();
        totals.put("integration", read(integration, () -> mapper.total("1", projectId, projectCode, previous, recent, now)));
        totals.put("development", read(development, () -> mapper.total("3", projectId, projectCode, previous, recent, now)));
        totals.put("job", read(jobs, () -> mapper.total("4", projectId, projectCode, previous, recent, now)));
        totals.put("asset", read(admin || grants.contains("da:asset:list"),
                () -> mapper.total("asset", null, null, previous, recent, now)));
        totals.put("api", read(admin || grants.contains("ds:api:list"),
                () -> mapper.total("api", null, null, previous, recent, now)));

        Metric<List<Daily>> calls = read(admin || grants.contains("ds:apiLog:list"), () -> mapper.calls(recent, now));
        Metric<List<Daily>> nodes = read(batchRuns, () -> mapper.nodes(projectId, projectCode, recent, now));
        Map<String, Metric<Outcome>> monitors = new LinkedHashMap<>();
        monitors.put("database", read(admin || grants.contains("da:dataSource:list"), mapper::sources));
        monitors.put("batch", read(batchRuns, () -> mapper.executions("1", projectId, projectCode, today, now)));
        monitors.put("realtime", read(batchRuns, () -> mapper.executions("2", projectId, projectCode, today, now)));
        monitors.put("development", read(devRuns, () -> mapper.executions("3", projectId, projectCode, today, now)));
        monitors.put("job", read(jobs, () -> mapper.executions("4", projectId, projectCode, today, now)));
        monitors.put("api", todayCalls(calls, today.getDayOfMonth()));
        return new DashboardVO(now.withNano(0).toString(), dates, totals, monitors, calls, nodes);
    }

    private Metric<Outcome> todayCalls(Metric<List<Daily>> calls, int day) {
        if (calls.getData() == null) {
            return new Metric<>(calls.getState(), null);
        }
        Outcome result = new Outcome();
        for (Daily row : calls.getData()) {
            if (row.getDayNumber() == day) {
                result.setPositive(row.getSuccesses());
                result.setNegative(row.getFailures());
                result.setUnknown(row.getCalls() - row.getSuccesses() - row.getFailures());
            }
        }
        return new Metric<>("ok", result);
    }

    private <T> Metric<T> read(boolean allowed, Supplier<T> query) {
        if (!allowed) {
            return new Metric<>("denied", null);
        }
        try {
            T data = query.get();
            if (data != null) {
                return new Metric<>("ok", data);
            }
        } catch (org.springframework.dao.QueryTimeoutException ex) {
            return new Metric<>("timeout", null);
        } catch (DataAccessException ex) {
            log.warn("Dashboard metric unavailable", ex);
        }
        return new Metric<>("unavailable", null);
    }
}
