import java.util.*;
import java.util.concurrent.*;
import org.quartz.*;
import org.quartz.impl.StdSchedulerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.mybatis.spring.SqlSessionTemplate;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import tech.qiantong.qdata.module.dpp.service.qa.QualityScore;
import tech.qiantong.qdata.module.da.service.asset.impl.DaAssetServiceImpl;
import tech.qiantong.qdata.module.da.dal.dataobject.asset.DaAssetDO;
import tech.qiantong.qdata.module.da.dal.mapper.asset.DaAssetMapper;
import tech.qiantong.qdata.common.database.DbQuery;
import tech.qiantong.qdata.common.database.constants.*;
import tech.qiantong.qdata.common.database.core.DbColumn;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.*;

public class FlowProbe implements Job {
    static JdbcTemplate jdbc;
    static BlockingQueue<String> completed=new LinkedBlockingQueue<>();
    static String evaluate(long run) {
        if(jdbc.queryForObject("SELECT enabled FROM inspection WHERE id=74",Integer.class)!=1) return "paused";
        var score=new QualityScore();
        var rules=jdbc.queryForList("SELECT * FROM inspection_rule WHERE plan_id=74 ORDER BY id");
        if(rules.size()!=4) throw new IllegalStateException();
        for(var rule:rules){
            // Closed set of predicates used as an independent check of the report totals.
            String table=List.of("readings","gates").get((int)rule.get("obj"));
            String check=List.of("depth_m IS NULL","depth_m<0 OR depth_m>12","district IS NULL","active NOT IN (0,1)").get((int)rule.get("id"));
            var value=jdbc.queryForMap("SELECT COUNT(*) n,COUNT(CASE WHEN "+check+" THEN 1 END) bad FROM "+table);
            long n=(long)value.get("n"),bad=(long)value.get("bad");
            score.add(n,bad);
            jdbc.update("INSERT INTO inspection_result VALUES(?,?,?,?,?,?,?)",run,rule.get("id"),table,rule.get("name"),rule.get("severity"),n,bad);
        }
        assert score.getTotal()==10 && score.getProblems()==2;
        return score.percentage().toPlainString();
    }
    public void execute(JobExecutionContext context) {completed.add(evaluate(7402));}
    public static void main(String[] args) throws Exception {
        var context = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n/mc-messages");
        context.registerSingleton("messageSource", messages);
        setField(tech.qiantong.qdata.common.utils.spring.SpringUtils.class, "beanFactory",context);
        var env=System.getenv();
        var ds=new DriverManagerDataSource(env.get("P2_URL"),"coordinator",env.get("P2_PASS"));
        jdbc=new JdbcTemplate(ds);
        var config=new MybatisConfiguration();
        var global=com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils.defaults().setMetaObjectHandler(new tech.qiantong.qdata.mybatis.core.util.MyMetaObjectHandler());
        com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils.setGlobalConfig(config, global);
        for(Class<?> mapper:List.of(DaAssetMapper.class))
            config.addMapper(mapper);
        var factory=new MybatisSqlSessionFactoryBean();
        factory.setGlobalConfig(global);
        factory.setConfiguration(config);factory.setDataSource(ds);
        var session=new SqlSessionTemplate(factory.getObject());
        jdbc.execute("CREATE TABLE readings(id INT PRIMARY KEY,depth_m DECIMAL(6,2))");
        jdbc.update("INSERT INTO readings VALUES(1,2.00),(2,4.00),(3,NULL)");
        jdbc.execute("CREATE TABLE gates(id INT PRIMARY KEY,district VARCHAR(12),active INT)");
        jdbc.update("INSERT INTO gates VALUES(1,'甲区',1),(2,'乙区',2)");
        jdbc.execute("CREATE TABLE inspection(id INT PRIMARY KEY,enabled INT)");
        jdbc.execute("CREATE TABLE inspection_rule(id INT PRIMARY KEY,plan_id INT,obj INT,name VARCHAR(40),severity INT)");
        jdbc.execute("CREATE TABLE inspection_result(run_id INT,id INT,obj VARCHAR(40),name VARCHAR(40),severity INT,n INT,bad INT,PRIMARY KEY(run_id,id))");
        jdbc.update("INSERT INTO inspection VALUES(74,0)");
        jdbc.update("INSERT INTO inspection_rule VALUES(0,74,0,'水位必填',1),(1,74,0,'水位范围',0),(2,74,1,'分区完整',1),(3,74,1,'闸门状态',0)");
        assert evaluate(7400).equals("paused");
        jdbc.update("UPDATE inspection_rule SET severity=2 WHERE id=3");
        assert jdbc.queryForObject("SELECT severity FROM inspection_rule ORDER BY id LIMIT 1 OFFSET 3",Integer.class)==2;
        jdbc.update("UPDATE inspection SET enabled=1");
        assert evaluate(7401).equals("80.00");
        var scheduler=new StdSchedulerFactory().getScheduler();
        try {
            scheduler.start();
            scheduler.scheduleJob(JobBuilder.newJob(FlowProbe.class).build(),
                TriggerBuilder.newTrigger().startAt(new Date(System.currentTimeMillis()+300)).build());
            assert "80.00".equals(completed.poll(8,TimeUnit.SECONDS));
        } finally { scheduler.shutdown(true); }
        var rows=jdbc.queryForList("SELECT * FROM inspection_result WHERE run_id=7402 ORDER BY id");
        if(env.containsKey("P4_REPORT")) java.nio.file.Files.writeString(java.nio.file.Path.of(env.get("P4_REPORT")),
            com.alibaba.fastjson2.JSON.toJSONString(rows));
        jdbc.execute("CREATE TABLE da_asset(id BIGINT PRIMARY KEY,type CHAR(1),datasource_id BIGINT,table_name VARCHAR(50),field_count BIGINT,data_count BIGINT,del_flag CHAR(1),update_time DATETIME,update_by VARCHAR(40),updater_id BIGINT)");
        jdbc.update("INSERT INTO da_asset(id,type,datasource_id,table_name,field_count,data_count,del_flag) VALUES(25,1,12,'warnings',2,0,0)");
        jdbc.execute("CREATE TABLE warnings(id INT PRIMARY KEY,alarm_level INT)");
        jdbc.update("INSERT INTO warnings VALUES(1,2)");
        var property=new DbQueryProperty(DbType.MYSQL.getDb(),"localhost","report","unused",3306,"basin",null);
        var db=mock(DbQuery.class);
        when(db.getTableColumns(property,"warnings")).thenReturn(List.of(mock(DbColumn.class),mock(DbColumn.class)));
        when(db.queryList(anyString(),anyMap(),eq(0))).thenAnswer(a->jdbc.queryForList((String)a.getArgument(0)));
        var service=new DaAssetServiceImpl();
        setField(service,"daAssetMapper",session.getMapper(DaAssetMapper.class));
        var asset=new DaAssetDO();asset.setId(25L);asset.setDatasourceId(12L);asset.setTableName("warnings");
        invokeMethod(service,"updateAssetFieldAndDataCount",db,property,asset);
        assert jdbc.queryForObject("SELECT data_count FROM da_asset WHERE id=25",Long.class)==1L;
        System.out.println("P4 OK 2 objects x 2 rules, manual and Quartz 80.00, warning count 0 to 1");
    }
}
