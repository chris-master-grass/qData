package tech.qiantong.qdata.module.mc.service.metadata.impl;

import java.util.*;
import java.util.stream.Collectors;
import tech.qiantong.qdata.common.core.page.PageResult;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;

final class PhysicalInventory {
    private static List<String> identity(McTableDO row) {
        String schema=row.getSchemaName();
        if(schema==null || schema.trim().isEmpty())schema=row.getDbName();
        String endpoint=row.getPhysicalEndpoint();
        if(endpoint==null)endpoint="source:"+row.getDatasourceId();
        List<String> key=Arrays.asList(endpoint,row.getDbName(),schema,row.getTableName());
        if("DM8".equalsIgnoreCase(row.getDatasourceType()))
            key.replaceAll(s->s==null?null:s.toUpperCase(Locale.ROOT));
        return key;
    }

    static PageResult<McTableDO> page(List<McTableDO> visible,int number,int size) {
        Map<List<String>,Map<Long,McTableDO>> groups=new LinkedHashMap<>();
        for(McTableDO table:visible)groups.computeIfAbsent(identity(table),k->new TreeMap<>()).put(table.getId(),table);
        List<McTableDO> result=new ArrayList<>();
        long offset=size<1?0:(long)(Math.max(1,number)-1)*size;
        for(Map<Long,McTableDO> group:groups.values()) {
            if(offset-->0)continue;
            if(size>0 && result.size()==size)break;
            McTableDO row=group.values().iterator().next();
            row.setSourceCount(group.size());
            row.setSourceTasks(group.values().stream().map(McTableDO::getTaskId).filter(Objects::nonNull)
                    .distinct().sorted().map(String::valueOf).collect(Collectors.joining(", ")));
            result.add(row);
        }
        return new PageResult<>(result,(long)groups.size());
    }
}
