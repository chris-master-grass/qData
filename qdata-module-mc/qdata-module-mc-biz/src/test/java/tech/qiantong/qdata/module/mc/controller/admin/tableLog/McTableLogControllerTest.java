package tech.qiantong.qdata.module.mc.controller.admin.tableLog;

import org.junit.Before;
import org.junit.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.module.mc.controller.admin.tableLog.vo.McTableLogPageReqVO;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;
import tech.qiantong.qdata.module.mc.dal.dataobject.tableLog.McTableLogDO;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McTableMapper;
import tech.qiantong.qdata.module.mc.service.tableLog.IMcTableLogService;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class McTableLogControllerTest {
    private final McTableLogController controller = new McTableLogController() {
        @Override public Long getUserId() { return 901L; }
    };
    private final IMcTableLogService logs = mock(IMcTableLogService.class);
    private final McTableMapper tables = mock(McTableMapper.class);
    private final McTableLogPageReqVO query = new McTableLogPageReqVO();

    @Before public void setup() {
        ReflectionTestUtils.setField(controller, "tableMapper", tables);
        ReflectionTestUtils.setField(controller, "mcTableLogService", logs);
        when(tables.visibleTable(32L, 901L, false)).thenReturn(
                McTableDO.builder().id(32L).dbId(5L).datasourceId(1L).status("0").build());
        when(tables.visibleTable(33L, 901L, false)).thenReturn(
                McTableDO.builder().id(33L).dbId(5L).datasourceId(1L).status("1").build());
    }

    @Test public void denyMissingUnrelatedOrMismatchedSourceBeforeReadingHistory() {
        assertThrows(AccessDeniedException.class, () -> controller.list(query));
        query.setTableId(99L);
        assertThrows(AccessDeniedException.class, () -> controller.list(query));
        query.setTableId(32L);
        query.setDatasourceId(7L);
        assertThrows(AccessDeniedException.class, () -> controller.list(query));
        query.setDatasourceId(1L);
        query.setDbId(7L);
        assertThrows(AccessDeniedException.class, () -> controller.list(query));
        verifyNoInteractions(logs);
    }

    @Test public void releasedEntryRequiresReleasedTableAndBindsSource() {
        query.setReleased(true);
        query.setTableId(32L);
        assertThrows(AccessDeniedException.class, () -> controller.list(query));
        query.setTableId(33L);
        when(logs.getMcTableLogPage(query)).thenReturn(PageResult.empty());
        assertEquals(Long.valueOf(0), controller.list(query).getData().getTotal());
        assertEquals(Long.valueOf(1), query.getDatasourceId());
        assertEquals(Long.valueOf(5), query.getDbId());
    }

    @Test public void directDetailCannotCrossDatabase() {
        when(logs.getMcTableLogById(8L)).thenReturn(
                McTableLogDO.builder().id(8L).tableId(32L).dbId(6L).datasourceId(1L).build());
        assertThrows(AccessDeniedException.class, () -> controller.getInfo(8L));
    }
}
