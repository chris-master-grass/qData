package tech.qiantong.qdata.module.mc.service.task.impl;

import java.sql.*;
import java.util.*;
import tech.qiantong.qdata.common.database.core.DbTable;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.mc.controller.admin.task.vo.DbQueryContext;

/** Scope and change handling are independent. Omitting a kind never means it was dropped. */
final class CollectionPolicy {
    final boolean full, fields, add, update, configured;
    final String missing;
    final Set<String> kinds;

    CollectionPolicy(String mode,String types,String actions,String missing) {
        this.configured=types!=null;
        if(mode!=null && !"1".equals(mode) && !"2".equals(mode)) throw invalid();
        full="2".equals(mode);
        kinds=options(types==null?"TABLE,COLUMN":types,"TABLE","VIEW","COLUMN");
        fields=kinds.remove("COLUMN");
        if(kinds.isEmpty())throw invalid();
        Set<String> changes=options(actions==null?"ADD,UPDATE":actions,"ADD","UPDATE");
        add=changes.contains("ADD");
        update=changes.contains("UPDATE");
        this.missing=missing==null?"KEEP":missing;
        if(!Arrays.asList("KEEP","CONFIRM","DELETE").contains(this.missing))throw invalid();
    }
    private static ServiceException invalid() {
        return new ServiceException("mc.error.collection.policy","请选择增量或全量、采集对象及同步方式");
    }
    private static Set<String> options(String text,String... allowed) {
        Set<String> values=new HashSet<>(Arrays.asList(text.split(",",-1)));
        if(!Arrays.asList(allowed).containsAll(values))throw invalid();
        return values;
    }
    boolean covers(String kind) {
        return kind!=null && kinds.contains(kind);
    }
    // JDBC supplies view information missing from some dialect-specific table lists.
    List<DbTable> catalog(DbQueryContext context,String database,String schema,Map<String,String> found) {
        List<DbTable> result=new ArrayList<>();
        try(Connection connection=context.getDbQuery().getConnection()) {
            DatabaseMetaData meta=connection.getMetaData();
            boolean mysql="MySql".equalsIgnoreCase(context.getProperty().getDbType());
            // Connector/J may omit REMARKS unless useInformationSchema is set.
            if(mysql) {
                try(PreparedStatement query=connection.prepareStatement(
                        "SELECT TABLE_NAME,TABLE_TYPE,TABLE_COMMENT FROM information_schema.tables WHERE table_schema=? ORDER BY TABLE_NAME")) {
                    query.setString(1,database);
                    try(ResultSet rows=query.executeQuery()) {
                        while(rows.next()) {
                            String type="BASE TABLE".equals(rows.getString(2))?"TABLE":rows.getString(2);
                            if(!covers(type)) continue;
                            DbTable table=new DbTable();
                            table.setTableName(rows.getString(1));
                            table.setTableComment(rows.getString(3));
                            if(found.put(table.getTableName(),type)!=null) throw new IllegalStateException("重复的元数据对象");
                            result.add(table);
                        }
                    }
                }
                return result;
            }
            String scope=(schema==null || schema.isEmpty()?database:schema);
            String pattern=scope==null?null:scope.replace("_",meta.getSearchStringEscape()+"_");
            try(ResultSet rows=meta.getTables(connection.getCatalog(),pattern,"%",new String[]{"TABLE","BASE TABLE","VIEW"})) {
                while(rows.next()) {
                    String owner=rows.getString("TABLE_SCHEM");
                    if(owner==null || !owner.equals(scope))continue;
                    String type=rows.getString("TABLE_TYPE");
                    if("BASE TABLE".equals(type))type="TABLE";
                    if(!covers(type))continue;
                    DbTable table=new DbTable();
                    table.setTableName(rows.getString("TABLE_NAME"));
                    table.setTableComment(rows.getString("REMARKS"));
                    if(found.put(table.getTableName(),type)!=null)throw new IllegalStateException("重复的元数据对象");
                    result.add(table);
                }
            }
        } catch(SQLException e) {
            throw new IllegalStateException("采集对象清单读取失败",e);
        }
        return result;
    }
}
