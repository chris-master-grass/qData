package tech.qiantong.qdata.module.mc.controller.admin.tableLog;

import java.util.*;
import tech.qiantong.qdata.module.mc.controller.admin.columnLog.vo.McColumnLogRespVO;

public final class SnapshotDiff {
    private SnapshotDiff() {}

    private static Map<String,Map<String,Object>> index(List<McColumnLogRespVO> fields) {
        Map<String,Map<String,Object>> result = new TreeMap<>();
        for (McColumnLogRespVO col : fields) {
            Map<String,Object> properties = new LinkedHashMap<>();
            properties.put("type", col.getColumnType());
            properties.put("length", col.getColumnLength());
            properties.put("precision", col.getColumnPrecision());
            properties.put("scale", col.getColumnScale());
            properties.put("nullable", "0".equals(col.getNullableFlag()) ? "YES" :
                    "1".equals(col.getNullableFlag()) ? "NO" : null);
            properties.put("default", col.getDefaultValue());
            properties.put("comment", col.getColumnComment());
            properties.put("primaryKey", col.getPkFlag());
            properties.put("foreignKey", col.getFkFlag());
            if (result.put(col.getColumnName(),properties)!=null) throw new IllegalStateException("Duplicate column");
        }
        return result;
    }

    public static List<Map<String,Object>> compare(List<McColumnLogRespVO> from, List<McColumnLogRespVO> to) {
        Map<String,Map<String,Object>> a=index(from), b=index(to);
        Set<String> names=new TreeSet<>(a.keySet());
        names.addAll(b.keySet());
        List<Map<String,Object>> result=new ArrayList<>();
        for(String name:names) {
            if (Objects.equals(a.get(name), b.get(name))) continue;
            Map<String,Object> change=new LinkedHashMap<>();
            change.put("field",name);
            change.put("kind",!a.containsKey(name)?"ADD":!b.containsKey(name)?"DELETE":"MODIFY");
            Map<String,Object> before=new LinkedHashMap<>(), after=new LinkedHashMap<>();
            for(String key:a.getOrDefault(name,b.get(name)).keySet()) {
                Object oldValue=a.getOrDefault(name,Collections.emptyMap()).get(key);
                Object newValue=b.getOrDefault(name,Collections.emptyMap()).get(key);
                if (Objects.equals(oldValue,newValue)) continue;
                before.put(key,oldValue);
                after.put(key,newValue);
            }
            change.put("before",before);
            change.put("after",after);
            result.add(change);
        }
        return result;
    }
}
