package tech.qiantong.qdata.module.mc.service.metadata.impl;

import java.util.*;
import tech.qiantong.qdata.common.core.page.PageResult;
import org.junit.Test;
import static org.junit.Assert.*;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;

public class PhysicalInventoryTest {
    private McTableDO row(long id,long task,String host,String name) {
        return McTableDO.builder().id(id).taskId(task).datasourceId(task).physicalEndpoint(host)
                .dbName("BASIN").schemaName("RIVER").tableName(name).datasourceType("DM8").build();
    }

    @Test public void physicalIdentityBeforePagingAndDistinctProvenance() {
        List<McTableDO> records=new ArrayList<>();
        for(int i=0;i<30;i++) records.add(row(i+1,2,"east","GAUGE_"+i));
        for(int i=0;i<11;i++) records.add(row(i+31,5,"east","gauge_"+i));
        PageResult<McTableDO> result=PhysicalInventory.page(records,1,5);
        assertEquals(30L,(long)result.getTotal());
        assertEquals(5,result.getRows().size());
        assertEquals("2, 5",result.getRows().get(0).getSourceTasks());
        records.add(row(42,7,"west","GAUGE_0"));
        records.add(records.get(0));
        McTableDO different=row(43,8,"east","GAUGE_0");
        different.setSchemaName("LAKE");
        records.add(different);
        result=PhysicalInventory.page(records,4,10);
        assertEquals(32L,(long)result.getTotal());
        assertEquals(2,result.getRows().size());
        assertEquals(2,(int)PhysicalInventory.page(records,1,1).getRows().get(0).getSourceCount());
    }
}
