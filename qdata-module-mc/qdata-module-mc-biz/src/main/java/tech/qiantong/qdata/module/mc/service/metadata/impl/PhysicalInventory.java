package tech.qiantong.qdata.module.mc.service.metadata.impl;

import java.util.*;
import java.util.function.Function;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McColumnDO;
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

    private static Date observed(McTableDO t) {
        if (t.getLastCollectedAt()!=null) return t.getLastCollectedAt();
        return t.getUpdateTime()!=null ? t.getUpdateTime() : t.getCreateTime();
    }

    private static final Comparator<McTableDO> LATEST = Comparator
        .comparing((McTableDO t) -> !Boolean.FALSE.equals(t.getValidFlag()) &&
                (t.getMissingStatus()==null || t.getMissingStatus()==0))
        .thenComparing(PhysicalInventory::observed, Comparator.nullsFirst(Comparator.naturalOrder()))
        .thenComparing(McTableDO::getId);

    private static Map<String,Object> describe(McTableDO t) {
        Map<String,Object> values=new LinkedHashMap<>();
        values.put("id",t.getId());
        values.put("taskId",t.getTaskId());
        values.put("taskName",t.getTaskName());
        values.put("datasourceName",t.getDatasourceName());
        values.put("version",t.getVersion());
        values.put("releasedVersion",t.getReleasedVersion());
        values.put("status",t.getStatus());
        values.put("missingStatus",t.getMissingStatus());
        values.put("headerPending",t.getHeaderPending());
        values.put("cronExpression",t.getCronExpression());
        values.put("scheduleStatus",t.getScheduleStatus());
        values.put("scheduleEngine",t.getScheduleEngine());
        values.put("columnCount",t.getColumnCount());
        values.put("lastCollectedAt",t.getLastCollectedAt());
        values.put("observedAt",observed(t));
        return values;
    }

    static PageResult<McTableDO> page(List<McTableDO> visible,int number,int size) {
        return page(visible,number,size,ids -> Collections.emptyList());
    }

    static PageResult<McTableDO> page(List<McTableDO> visible,int number,int size,
                                      Function<Set<Long>,List<McColumnDO>> columns) {
        Map<List<String>,Map<Long,McTableDO>> groups=new LinkedHashMap<>();
        for(McTableDO table:visible)groups.computeIfAbsent(identity(table),k->new TreeMap<>()).put(table.getId(),table);
        List<McTableDO> result=new ArrayList<>();
        long offset=size<1?0:(long)(Math.max(1,number)-1)*size;
        for(Map<Long,McTableDO> group:groups.values()) {
            if(offset-->0)continue;
            if(size>0 && result.size()==size)break;
            McTableDO row=Collections.max(group.values(),LATEST);
            row.setSourceRecords(group.values().stream().sorted(LATEST.reversed())
                    .map(PhysicalInventory::describe).collect(Collectors.toList()));
            row.setReleaseConflict(group.values().stream().map(t->Arrays.asList(t.getStatus(),t.getReleasedVersion()))
                    .distinct().count()>1);
            row.setStructureConflict(group.values().stream().map(t->Arrays.asList(t.getObjectKind(),t.getColumnCount(),
                    t.getHeaderPending(),t.getTbIndex(),t.getTableComment())).distinct().count()>1);
            row.setSourceCount(group.size());
            row.setSourceTasks(group.values().stream().map(McTableDO::getTaskId).filter(Objects::nonNull)
                    .distinct().sorted().map(String::valueOf).collect(Collectors.joining(", ")));
            result.add(row);
        }
        // Compare field definitions only for duplicates on the requested page. Counts or local
        // version numbers alone cannot identify different types, keys or defaults.
        Set<Long> ids=new HashSet<>();
        for (McTableDO row:result)
            if (row.getSourceCount()>1) ids.addAll(groups.get(identity(row)).keySet());
        if (!ids.isEmpty()) {
            Map<Long,Set<List<?>>> fields=new HashMap<>();
            for (McColumnDO c:columns.apply(ids)) {
                fields.computeIfAbsent(c.getTableId(),k->new HashSet<>()).add(Arrays.asList(
                        c.getColumnName(),c.getColumnType(),c.getColumnLength(),c.getColumnPrecision(),
                        c.getColumnScale(),c.getNullableFlag(),c.getDefaultValue(),c.getColumnComment(),c.getPkFlag(),c.getFkFlag()));
            }
            for (McTableDO row:result) {
                if (row.getSourceCount()>1 && groups.get(identity(row)).keySet().stream()
                        .map(fields::get).distinct().count()>1) row.setStructureConflict(true);
            }
        }
        return new PageResult<>(result,(long)groups.size());
    }
}
