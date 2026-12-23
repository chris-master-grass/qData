package tech.qiantong.qdata.module.system.service.dashboard;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import tech.qiantong.qdata.common.core.domain.model.LoginUser;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO.Total;
import tech.qiantong.qdata.module.system.dal.mapper.dashboard.DashboardMapper;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DashboardServiceTest {
    private final DashboardMapper mapper = mock(DashboardMapper.class);
    private final DashboardService service = new DashboardService(mapper);
    private final LoginUser user = new LoginUser();

    private void grant(String... keys) {
        user.setUserId(42L);
        user.setPermissions(new HashSet<>(Arrays.asList(keys)));
        when(mapper.grants(eq(42L), any())).thenReturn(Arrays.asList(keys));
    }

    @Test
    void projectMembershipIsRequiredEvenWithMenuPermissions() {
        grant("dpp:integratioTask:list", "dpp:integratioTask:instance:list");
        DashboardVO result = service.overview(user, 9L, "wrong");
        assertEquals("denied", result.getTotals().get("integration").getState());
        assertEquals("denied", result.getNodes().getState());
        verify(mapper).canAccess(42L, false, 9L, "wrong");
        verify(mapper).grants(42L, null);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void menuFromAnotherProjectDoesNotAuthorizeAnAggregate() {
        grant("dpp:developTask:list");
        when(mapper.canAccess(42L, false, 9L, "P")).thenReturn(true);
        when(mapper.grants(42L, 9L)).thenReturn(Collections.emptyList());
        DashboardVO result = service.overview(user, 9L, "P");
        assertEquals("denied", result.getTotals().get("development").getState());
        assertNull(result.getTotals().get("development").getData());
        verify(mapper, never()).total(any(), any(), any(), any(), any(), any());
    }

    @Test
    void distinguishZeroDeniedAndTimeoutWithoutLosingOtherMetrics() {
        grant("dpp:integratioTask:list", "ds:api:list", "ds:apiLog:list");
        when(mapper.canAccess(42L, false, 9L, "P")).thenReturn(true);
        when(mapper.total(eq("1"), eq(9L), eq("P"), any(), any(), any())).thenReturn(new Total());
        when(mapper.total(eq("api"), isNull(), isNull(), any(), any(), any()))
                .thenThrow(new QueryTimeoutException("test"));
        DashboardVO result = service.overview(user, 9L, "P");
        assertEquals("ok", result.getTotals().get("integration").getState());
        assertEquals(0, result.getTotals().get("integration").getData().getTotal());
        assertEquals("unavailable", result.getTotals().get("api").getState());
        assertEquals("denied", result.getTotals().get("asset").getState());
        assertEquals("denied", result.getMonitors().get("batch").getState());
        assertEquals(7, result.getDates().size());
        assertEquals(0, result.getMonitors().get("api").getData().getPositive());
    }
}
