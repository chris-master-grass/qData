import java.util.*;
import tech.qiantong.qdata.common.database.utils.AesEncryptUtil;
import tech.qiantong.qdata.common.database.*;
import tech.qiantong.qdata.module.da.api.datasource.dto.DaDatasourceRespDTO;
import tech.qiantong.qdata.module.da.api.service.asset.IDaDatasourceApiService;
import tech.qiantong.qdata.module.ds.service.api.impl.DsApiServiceImpl;
import java.time.*;
import java.nio.file.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import com.alibaba.fastjson2.JSON;
import tech.qiantong.qdata.server.ReviewedQueryPolicy;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.*;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.dataLevel.DgDataLevelMapper;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.*;
import tech.qiantong.qdata.module.dg.service.whitelist.IDgDesensitizeWhitelistService;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;
import org.springframework.mock.web.*;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import tech.qiantong.qdata.redis.config.RedisConfig;
import tech.qiantong.qdata.module.ds.handler.*;
import tech.qiantong.qdata.module.ds.dal.mapper.api.DsApiMapper;
import tech.qiantong.qdata.module.ds.dal.dataobject.apiLog.DsApiLogDO;
import tech.qiantong.qdata.module.ds.annotation.handler.DsCheckClientTokenInterceptor;
import tech.qiantong.qdata.module.ds.service.api.impl.ApiMappingEngine;
import tech.qiantong.qdata.module.ds.async.AsyncTask;
import tech.qiantong.qdata.common.exception.ServiceException;
import static org.springframework.test.util.ReflectionTestUtils.getField;
import org.mybatis.spring.SqlSessionTemplate;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;

class AccessProbe {
    static String path="/water/daily";
    static RequestHandler handler=new RequestHandler();
    static final List<String> audit=new ArrayList<>(List.of("sequence,client,api,http,success,shared_rows"));
    static DsApiLogDO last;
    static int call(String id) {
        last=null;
        var req=new MockHttpServletRequest("GET",path);
        req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,path);
        req.setAttribute(DsCheckClientTokenInterceptor.CLIENT_ID,id);
        var res=new MockHttpServletResponse();
        try {
            Object answer=handler.invoke(req,res,null,Map.of("obs_date","2026-12-01","client_token","private"),null);
            assert answer.toString().contains("water_level_m");
        } catch(ServiceException e) {
            assert e.getCode()==res.getStatus();
        }
        assert last!=null && last.getStatus()==(res.getStatus()==200?1:0);
        assert last.getApiId()==13L && last.getCallerId().equals(id);
        int shared=last.getCallerSize();
        assert shared==(res.getStatus()==200?3:0);
        audit.add(audit.size()+","+id+","+last.getApiId()+","+res.getStatus()+","+last.getStatus()+","+shared);
        return res.getStatus();
    }
    public static void main(String[] args) throws Exception {
        var context = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n/mc-messages");
        context.registerSingleton("messageSource", messages);
        setField(tech.qiantong.qdata.common.utils.spring.SpringUtils.class, "beanFactory",context);
        var env=System.getenv();
        var ds=new DriverManagerDataSource(env.get("P2_URL"),"coordinator",env.get("P2_PASS"));
        var jdbc=new JdbcTemplate(ds);
        var config=new MybatisConfiguration();
        var global=com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils.defaults().setMetaObjectHandler(new tech.qiantong.qdata.mybatis.core.util.MyMetaObjectHandler());
        com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils.setGlobalConfig(config, global);
        for(Class<?> mapper:List.of(DsApiMapper.class))
            config.addMapper(mapper);
        var factory=new MybatisSqlSessionFactoryBean();
        factory.setGlobalConfig(global);
        factory.setConfiguration(config);factory.setDataSource(ds);
        var session=new SqlSessionTemplate(factory.getObject());
        var factoryRedis=new LettuceConnectionFactory("127.0.0.1",Integer.parseInt(env.get("P4_REDIS")));
        factoryRedis.afterPropertiesSet();
        boolean closed=false;
        try {
            var cfg=new RedisConfig();
            var redis=cfg.redisTemplate(factoryRedis);
            var guard=new ApiAccessGuard();
            setField(guard,"redis",redis);setField(guard,"limitScript",cfg.limitScript());
            setField(guard,"dsApiMapper",session.getMapper(DsApiMapper.class));
            setField(handler,"accessGuard",guard);
            setField(handler,"clientApi",mock(tech.qiantong.qdata.module.att.api.client.ClientApi.class));
            var logs=mock(AsyncTask.class);
            doAnswer(a->{
                DsApiLogDO log=a.getArgument(0);
                last=log;
                assert !String.valueOf(log.getCallerParams()).contains("private");
                jdbc.update("INSERT INTO ds_api_log VALUES(?,?,?,0)",log.getCallerStartDate(),log.getStatus(),log.getCallerSize());
                return null;
            }).when(logs).doTask(any(DsApiLogDO.class));
            setField(handler,"asyncTask",logs);
            var doc=JSON.parseObject(Files.readString(Path.of("qa/p4/level.json")));
            var api=new DsApiDO();
            api.setId(doc.getLong("id"));api.setCatId(71L);api.setCatCode(doc.getString("category"));
            api.setApiVersion(doc.getString("version"));api.setApiServiceType("1");api.setResDataType("2");
            api.setConfigJson(doc.getString("config"));api.setReqParams(doc.getString("request"));
            api.setResParams(doc.getString("response"));api.setResParamsList();
            api.setExecuteConfig(JSON.parseObject(api.getConfigJson(),ExecuteConfig.class));
            jdbc.update("INSERT INTO ds_api(id,api_version,config_json,req_params,res_params,limit_json) SELECT ?,?,?,?,?,limit_json FROM ds_api WHERE id=12",
                api.getId(),api.getApiVersion(),api.getConfigJson(),api.getReqParams(),api.getResParams());
            jdbc.update("INSERT INTO ds_output_review SELECT id,api_version,12,config_json,req_params,res_params,?,'B4',308,NOW(),1 FROM ds_api WHERE id=13",doc.getString("review"));
            jdbc.update("UPDATE att_client_api_rel SET api_id=13 WHERE api_id=12");
            path=doc.getString("path");
            var mappings=(Map<String,DsApiDO>)getField(MappingHandlerMapping.class,"mappings");
            mappings.put(MappingHandlerMapping.buildMappingKey("GET",path),api);
            handler.setObjectMapper(new com.fasterxml.jackson.databind.ObjectMapper());
            handler.setRequestInterceptor(new RequestInterceptor(null));
            var engine=new ApiMappingEngine();
            var preview=new DsApiServiceImpl();
            var sources=mock(IDaDatasourceApiService.class);
            var source=new DaDatasourceRespDTO();
            source.setDatasourceType("MySql");source.setDatasourceConfig("{\"dbname\":\"basin\",\"username\":\"report\",\"password\":\""+AesEncryptUtil.encrypt(UUID.randomUUID().toString())+"\"}");
            when(sources.getDatasourceById(12L)).thenReturn(source);
            var provider=mock(DataSourceFactory.class);
            var db=mock(DbQuery.class);
            when(provider.createDbQuery(any())).thenReturn(db);
            var sql=new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc);
            when(db.queryList(anyString(),anyMap(),anyInt())).thenAnswer(a->{
                String statement=a.getArgument(0);
                Map<String,Object> params=a.getArgument(1);
                assert params.size()==1 && !params.containsKey("client_token");
                return sql.queryForList(statement,params);
            });
            var policy=new ReviewedQueryPolicy(jdbc,new OutputPolicyService(mock(DgDataCategoryMapper.class),
                    mock(DgDataLevelMapper.class),mock(IDgDesensitizeRuleService.class),mock(IDgDesensitizeWhitelistService.class)));
            for(Object target:List.of(engine,preview)) {
                setField(target,"iDaDatasourceApiService",sources);
                setField(target,"dataSourceFactory",provider);
                setField(target,"resultPolicy",policy);
            }
            handler.setApiMappingEngine(engine);
            String key="qdata:ds:limit:301:13:60";
            var actor=new tech.qiantong.qdata.common.core.domain.model.LoginUser();actor.setUserId(301L);
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(actor,null));
            api.setParams(new HashMap<>(Map.of("obs_date","2026-12-01")));
            // The previous fixture declared wizard mode for a reviewed SQL script.
            // A mismatched service type must be rejected even with the same version.
            try {preview.serviceTesting(api);throw new AssertionError();} catch(ServiceException denied){assert denied.getCode()==403;}
            api.setApiServiceType(api.getExecuteConfig().getApiServiceType());
            assert ((List<?>)preview.serviceTesting(api)).size()==3;
            assert !redis.hasKey(key);
            jdbc.update("UPDATE ds_output_review SET enabled=0 WHERE api_id=13");
            try {preview.serviceTesting(api);throw new AssertionError();} catch(ServiceException denied){assert denied.getCode()==403;}
            jdbc.update("UPDATE ds_output_review SET enabled=1 WHERE api_id=13");
            for (String change:List.of("start_time=start_time+interval 1 day","end_time=end_time-interval 1 day","status=0")) {
                jdbc.update("UPDATE att_client_api_rel SET "+change+" WHERE client_id=301");
                assert call("301")==403;
                jdbc.update("UPDATE att_client_api_rel SET start_time=?,end_time=?,status=1",LocalDate.now(ZoneId.of("Asia/Shanghai")),LocalDate.now(ZoneId.of("Asia/Shanghai")));
            }
            for (String table:List.of("att_client","ds_api")) {
                String flag=table.equals("ds_api")?"status":"valid_flag";
                jdbc.update("UPDATE "+table+" SET "+flag+"=0");
                assert call("301")==403;
                jdbc.update("UPDATE "+table+" SET "+flag+"=1");
            }
            assert !redis.hasKey(key);
            for(int i=0;i<60;i++) assert call("301")==200;
            assert call("301")==429;
            assert call("302")==200;
            guard.check("301",11L);
            assert redis.hasKey("qdata:ds:limit:301:11:60");
            long ttl=redis.getExpire(key,java.util.concurrent.TimeUnit.MILLISECONDS);
            assert ttl>0 && ttl<=60000;
            Thread.sleep(ttl+150);
            assert call("301")==200;
            factoryRedis.destroy();closed=true;
            assert call("301")==503;
            jdbc.update("DELETE FROM att_client_api_rel");
            assert call("301")==403;
            jdbc.update("DELETE FROM att_client");
            assert audit.size()==71;
            if(env.containsKey("P4_CALLS")) Files.write(Path.of(env.get("P4_CALLS")),audit);
            System.out.println("Access OK 62 successes, 6 forbidden, 1 unavailable, 1 throttled, 186 shared rows");
        } finally {if(!closed) factoryRedis.destroy();}
    }
}
