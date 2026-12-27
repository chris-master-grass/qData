import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.mybatis.spring.SqlSessionTemplate;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import tech.qiantong.qdata.module.mc.controller.admin.task.vo.McTaskRespVO;
import tech.qiantong.qdata.module.mc.controller.admin.metadata.vo.*;
import tech.qiantong.qdata.module.mc.service.task.impl.McTaskServiceImpl;
import tech.qiantong.qdata.module.mc.service.task.IMcTaskInstanceLogService;
import tech.qiantong.qdata.module.mc.service.metadata.impl.*;
import tech.qiantong.qdata.module.mc.service.tableLog.impl.McTableLogServiceImpl;
import tech.qiantong.qdata.module.mc.service.columnLog.impl.McColumnLogServiceImpl;
import tech.qiantong.qdata.module.mc.dal.mapper.tableLog.McTableLogMapper;
import tech.qiantong.qdata.module.mc.dal.mapper.columnLog.McColumnLogMapper;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.*;
import tech.qiantong.qdata.module.mc.dal.dataobject.task.McTaskInstanceDO;
import tech.qiantong.qdata.common.database.core.DbColumn;
import tech.qiantong.qdata.redis.service.IRedisService;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.*;

/** Run only inside the temporary schema provisioned by the acceptance runner. */
public class SnapshotProbe {
    static final McTaskServiceImpl collector = new McTaskServiceImpl();
    static TransactionTemplate transaction;
    static JdbcTemplate jdbc;

    static void collect(long run,String... names) {
        McTaskRespVO task = new McTaskRespVO();
        task.setId(700L); task.setDatasourceId(12L);
        McTaskInstanceDO instance = new McTaskInstanceDO();
        instance.setId(run); instance.setTaskId(700L);
        McDbSaveReqVO db = new McDbSaveReqVO();
        db.setId(34L); db.setDbName("basin");
        McTableSaveReqVO table = new McTableSaveReqVO();
        table.setDbName("basin"); table.setDbId(34L); table.setTableName("water_observation");
        table.setDatasourceId(12L); table.setTaskId(700L); table.setVersion(1);
        table.setStatus("0"); table.setCreatorId(301L); table.setCreateBy("水文采集");
        List<DbColumn> fields = new ArrayList<>();
        for(String name:names) fields.add(DbColumn.builder().tableName("water_observation")
                .colName(name).nullable(true).colKey(false).dataType("VARCHAR").dataLength("48").build());
        transaction.execute(status -> invokeMethod(collector,"doProcessSingleTable",task,instance,db,table,fields));
    }
    static int count(String name) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM "+name+" WHERE del_flag='0'",Integer.class);
    }
    public static void main(String[] args) throws Exception {
        var context = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n/mc-messages");
        context.registerSingleton("messageSource", messages);
        setField(tech.qiantong.qdata.common.utils.spring.SpringUtils.class, "beanFactory",context);
        var env=System.getenv();
        var ds=new DriverManagerDataSource(env.get("P2_URL"),"coordinator",env.get("P2_PASS"));
        jdbc=new JdbcTemplate(ds);
        transaction=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var config=new MybatisConfiguration();
        var global=com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils.defaults().setMetaObjectHandler(new tech.qiantong.qdata.mybatis.core.util.MyMetaObjectHandler());
        com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils.setGlobalConfig(config, global);
        for(Class<?> mapper:List.of(McTableMapper.class,McColumnMapper.class,McTableLogMapper.class,McColumnLogMapper.class))
            config.addMapper(mapper);
        var factory=new MybatisSqlSessionFactoryBean();
        factory.setGlobalConfig(global);
        factory.setConfiguration(config);factory.setDataSource(ds);
        var session=new SqlSessionTemplate(factory.getObject());
        var dbs=mock(McDbMapper.class);
        var tables=new McTableServiceImpl();
        var fields=new McColumnServiceImpl();
        var history=new McTableLogServiceImpl();
        var logs=new McColumnLogServiceImpl(session.getMapper(McColumnLogMapper.class));
        setField(tables,"mcTableMapper",session.getMapper(McTableMapper.class));
        setField(tables,"mcDbMapper",dbs);
        setField(fields,"mcColumnMapper",session.getMapper(McColumnMapper.class));
        setField(fields,"mcDbMapper",dbs);
        setField(fields,"tableService",mock(tech.qiantong.qdata.module.mc.service.metadata.IMcTableService.class));
        setField(history,"mcTableLogMapper",session.getMapper(McTableLogMapper.class));
        setField(collector,"mcTableMapper",session.getMapper(McTableMapper.class));
        setField(collector,"mcDbMapper",dbs);
        setField(collector,"mcColumnMapper",session.getMapper(McColumnMapper.class));
        var instanceLogs=mock(IMcTaskInstanceLogService.class);
        setField(collector,"mcTaskInstanceLogService",instanceLogs);
        setField(collector,"redisService",mock(IRedisService.class));
        setField(collector,"mcTableService",tables);setField(collector,"mcColumnService",fields);
        setField(collector,"mcTableLogService",history);setField(collector,"mcColumnLogService",logs);
        var catalog=mock(tech.qiantong.qdata.common.database.DbQuery.class);
        var connection=new tech.qiantong.qdata.module.mc.controller.admin.task.vo.DbQueryContext(catalog,null);
        var scope=new McDbSaveReqVO(); scope.setDbName("basin");
        var task=new McTaskRespVO(); task.setId(700L);
        var run=new McTaskInstanceDO(); run.setId(8500L);
        when(catalog.getTables((tech.qiantong.qdata.common.database.constants.DbQueryProperty)null)).thenThrow(new IllegalStateException("offline")).thenReturn(null).thenReturn(List.of());
        for(int i=0;i<2;i++) {
            try {
                invokeMethod(collector,"executeSingleDatabase",connection,task,run,scope,null);
                throw new AssertionError("failed catalog read marked successful");
            } catch(IllegalStateException expected) {assert expected.getMessage().contains("表清单读取失败");}
        }
        var empty=(tech.qiantong.qdata.module.mc.controller.admin.task.vo.TableProcessResult)
            invokeMethod(collector,"executeSingleDatabase",connection,task,run,scope,null);
        assert empty.getTotalCount()==0 && empty.getDelCount()==0;
        System.out.println("P4 OK FIX-02 catalog failure, null and empty catalog distinguished");
        String[] first={"station_code","observed_at","water_level_m"};
        String[] changed={"station_code","observed_at","water_level_m","quality_flag"};
        setField(tables,"snapshotMapper",session.getMapper(McTableLogMapper.class));
        collect(8601,first);
        transaction.execute(status -> tables.toggle(9101L,"1"));
        jdbc.update("UPDATE mc_column SET business_definition='站点编码' WHERE column_name='station_code'");
        String initialIds = jdbc.queryForObject("SELECT GROUP_CONCAT(id ORDER BY id) FROM mc_column",String.class);
        collect(8602,changed);
        assert initialIds.equals(jdbc.queryForObject("SELECT GROUP_CONCAT(id ORDER BY id) FROM mc_column WHERE del_flag=0 AND column_name<>'quality_flag'",String.class));
        assert "站点编码".equals(jdbc.queryForObject("SELECT business_definition FROM mc_column WHERE del_flag=0 AND column_name='station_code'",String.class));
        assert jdbc.queryForObject("SELECT released_log_id FROM mc_table WHERE status='1'",Long.class)==71001L;
        assert jdbc.queryForObject("SELECT released_version FROM mc_table",Integer.class)==1;
        collect(8603,changed);
        collect(8602,first);
        assert count("mc_table_log")==2 && count("mc_column_log")==7;
        jdbc.execute("CREATE TRIGGER fail_column BEFORE INSERT ON mc_column_log FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='field failure'");
        boolean failed=false;
        try {collect(8604,first);} catch(RuntimeException expected) {failed=true;}
        jdbc.execute("DROP TRIGGER fail_column");
        assert failed && count("mc_table_log")==2 && count("mc_column_log")==7 && count("mc_column")==4;
        verify(instanceLogs,atLeastOnce()).taskInstanceLogAppend(eq(8603L),eq(700L),anyString());
        verify(instanceLogs,atLeastOnce()).taskInstanceLogAppend(eq(8604L),eq(700L),anyString());
        verify(instanceLogs).taskInstanceLogAppend(eq(8602L),eq(700L),contains("already committed"));
        // Replay the original failed change twice in a reversible branch.
        transaction.execute(status -> {
            collect(8604,first);
            collect(8604,first);
            assert count("mc_table_log")==3 && count("mc_column_log")==10;
            assert count("mc_column")==3 && initialIds.equals(jdbc.queryForObject(
                    "SELECT GROUP_CONCAT(id ORDER BY id) FROM mc_column WHERE del_flag=0",String.class));
            status.setRollbackOnly();
            return null;
        });
        collect(8604,changed);
        assert count("mc_table_log")==2;
        for(Long id:jdbc.queryForList("SELECT id FROM mc_table_log",Long.class)) history.verifySnapshot(id);
        var controller=new tech.qiantong.qdata.module.mc.controller.admin.tableLog.McTableLogController(){
            @Override public Long getUserId(){ return 301L; }
        };
        var visibility=mock(McTableMapper.class);
        var visible=new tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO();
        visible.setId(9101L); visible.setDbId(34L); visible.setDatasourceId(12L); visible.setStatus("0");
        when(visibility.visibleTable(9101L,301L,false)).thenReturn(visible);
        setField(controller,"mcTableLogService",history);
        setField(controller,"tableMapper",visibility);
        setField(controller,"instances",mock(tech.qiantong.qdata.module.mc.service.task.IMcTaskInstanceService.class));
        setField(controller,"columnLogs",session.getMapper(McColumnLogMapper.class));
        assert controller.columns(71001L,9101L).getData().size()==3;
        assert controller.columns(71002L,9101L).getData().size()==4;
        try {
            controller.columns(71002L,9102L);
            throw new AssertionError("wrong table accepted");
        } catch(org.springframework.security.access.AccessDeniedException expected) {}
        var diff=controller.compare(9101L,71001L,71002L).getData();
        assert diff.get("changes").toString().contains("quality_flag");
        transaction.execute(status -> tables.toggle(9101L,"1"));
        assert jdbc.queryForObject("SELECT released_log_id FROM mc_table",Long.class)==71002L;
        assert jdbc.queryForObject("SELECT released_version FROM mc_table",Integer.class)==2;
        jdbc.update("UPDATE mc_table_log SET snapshot_size=9 WHERE id=71002");
        try { controller.compare(9101L,71001L,71002L); throw new AssertionError(); }
        catch(tech.qiantong.qdata.common.exception.ServiceException expected) {}
        jdbc.update("UPDATE mc_table_log SET snapshot_size=4 WHERE id=71002");
        jdbc.update("UPDATE mc_table_log SET snapshot_size=NULL WHERE id=71002");
        String ids=jdbc.queryForObject("SELECT GROUP_CONCAT(id ORDER BY id) FROM mc_column WHERE del_flag=0",String.class);
        jdbc.execute("CREATE TRIGGER fail_baseline BEFORE INSERT ON mc_column_log FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='field failure'");
        try {collect(8610,changed);throw new AssertionError("Expected field failure");} catch(RuntimeException expected) {}
        jdbc.execute("DROP TRIGGER fail_baseline");
        assert count("mc_table_log")==2;
        collect(8610,changed); collect(8610,changed); collect(8611,changed);
        assert count("mc_table_log")==3 && count("mc_column_log")==11 && count("mc_column")==4;
        assert ids.equals(jdbc.queryForObject("SELECT GROUP_CONCAT(id ORDER BY id) FROM mc_column WHERE del_flag=0",String.class));
        assert jdbc.queryForObject("SELECT released_log_id FROM mc_table",Long.class)==71002L;
        transaction.execute(status -> tables.toggle(9101L,"1"));
        assert jdbc.queryForObject("SELECT COUNT(*) FROM mc_table t JOIN mc_table_log l ON t.released_log_id=l.id WHERE l.instance_id=8610 AND l.snapshot_size=4 AND t.version=2 AND t.released_version=2",Integer.class)==1;
        System.out.println("P4 OK FIX-03 legacy baseline, rollback, replay, stable ids and repin");
        System.out.println("Release A preserved during B, repin B, incomplete rejected");
        System.out.println("Snapshots OK "+jdbc.queryForList("SELECT table_id,id,instance_id,snapshot_size FROM mc_table_log"));
    }
}
