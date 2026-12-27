import java.util.*;
import tech.qiantong.qdata.common.database.utils.AesEncryptUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import com.mongodb.client.result.UpdateResult;
import tech.qiantong.qdata.common.database.*;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.quality.controller.quality.vo.CheckErrorDataReqDTO;
import tech.qiantong.qdata.quality.dal.dataobject.quality.CheckErrorData;
import tech.qiantong.qdata.quality.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.quality.dal.dataobject.qa.*;
import tech.qiantong.qdata.quality.service.datasource.IDaDatasourceQualityService;
import tech.qiantong.qdata.quality.service.qa.*;
import tech.qiantong.qdata.quality.service.quality.impl.QualityTaskExecutorServiceImpl;
import static org.mockito.Mockito.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class RepairProbe {
    public static void main(String[] args) throws Exception {
        var ds=new DriverManagerDataSource(System.getenv("P2_URL"),"coordinator",System.getenv("P2_PASS"));
        var jdbc=new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE gauge_review(site INT, depth_m INT CHECK(depth_m>=0))");
        jdbc.update("INSERT INTO gauge_review VALUES (1,13),(2,12),(2,12)");
        var executor=new QualityTaskExecutorServiceImpl();
        var objects=mock(IDppQualityTaskObjService.class);
        var rules=mock(IDppQualityTaskEvaluateService.class);
        var sources=mock(IDaDatasourceQualityService.class);
        var evaluations=mock(IDppEvaluateLogService.class);
        var db=mock(DataSourceFactory.class);
        var query=mock(DbQuery.class);
        var mongo=mock(MongoTemplate.class);
        setField(executor,"iDppQualityTaskObjService",objects);
        setField(executor,"iDppQualityTaskEvaluateService",rules);
        setField(executor,"iDaDatasourceQualityService",sources);
        setField(executor,"dataSourceFactory",db);
        setField(executor,"iDppEvaluateLogService",evaluations);
        setField(executor,"mongoTemplate",mongo);
        var obj=new DppQualityTaskObjDO();
        obj.setId(2L);obj.setDatasourceId(3L);obj.setTableName("gauge_review");
        when(objects.getDppQualityTaskObjById(2L)).thenReturn(obj);
        var report=new DppEvaluateLogDO();
        report.setId(9L);report.setEvaluateId("8");report.setTableName("gauge_review");report.setColumnName("depth_m");
        when(evaluations.getDppEvaluateLogById(9L)).thenReturn(report);
        var rule=new DppQualityTaskEvaluateDO();rule.setObjId(2L);
        when(rules.getDppQualityTaskEvaluateById(8L)).thenReturn(rule);
        var source=new DaDatasourceDO();
        source.setDatasourceType(DbType.MYSQL.getDb());
        source.setDatasourceConfig("{\"dbname\":\"basin\",\"username\":\"report\",\"password\":\""+AesEncryptUtil.encrypt(UUID.randomUUID().toString())+"\"}");
        when(sources.getDaDatasourceById(3L)).thenReturn(source);
        when(db.createDbQuery(any())).thenReturn(query);
        when(query.getConnection()).thenAnswer(a->ds.getConnection());
        var error=new CheckErrorData(); error.setId("c");
        when(mongo.findOne(any(Query.class),eq(CheckErrorData.class))).thenReturn(error);
        when(mongo.updateFirst(any(Query.class),any(Update.class),eq(CheckErrorData.class))).thenReturn(UpdateResult.acknowledged(1,1L,null));
        var req=new CheckErrorDataReqDTO();
        req.setReportId("9");req.setId("a");req.setDatasourceId(3L);req.setTableName("gauge_review");
        req.setUpdateType("2");req.setRemark("现场复核探头标定");
        assert executor.updateErrorData(req);
        req.setUpdateType("3");req.setErrorDataId(List.of("a","a"));
        assert !executor.updateErrorData(req);
        req.setErrorDataId(List.of("a","b"));
        verify(mongo,never()).updateMulti(any(Query.class),any(Update.class),eq(CheckErrorData.class));
        // The batch now claims pending documents atomically. A partial claim cannot mark
        // any record ignored and has to release its own token before the next attempt.
        var one = UpdateResult.acknowledged(1,1L,null);
        var both = UpdateResult.acknowledged(2,2L,null);
        when(mongo.updateMulti(any(Query.class),any(Update.class),eq(CheckErrorData.class)))
                .thenReturn(one,UpdateResult.acknowledged(0,0L,null),one,both,both,both);
        assert !executor.updateErrorData(req);
        var ops = org.mockito.ArgumentCaptor.forClass(Update.class);
        verify(mongo,times(3)).updateMulti(any(Query.class),ops.capture(),eq(CheckErrorData.class));
        var changes = ops.getAllValues();
        assert changes.get(0).modifies("ignore_batch");
        assert changes.get(1).getUpdateObject().get("$set",org.bson.Document.class).getInteger("repair")==0;
        assert changes.get(2).getUpdateObject().containsKey("$unset");
        assert executor.updateErrorData(req);
        verify(mongo,times(6)).updateMulti(any(Query.class),any(Update.class),eq(CheckErrorData.class));
        req.setUpdateType("1");
        for(int i:new int[]{2,1}) {
            error.setDataJsonStr("{\"site\":"+i+",\"depth_m\":"+(14-i)+"}");
            req.setOldData(Map.of("id","c","dataJsonStr",error.getDataJsonStr()));
            req.setKeyWordData(Map.of("depth_m",-1));
            assert !executor.updateErrorData(req);
            req.setKeyWordData(Map.of("depth_m",4));
            assert executor.updateErrorData(req)==(i==1);
            assert !executor.updateErrorData(req);
        }
        assert jdbc.queryForObject("SELECT COUNT(*) FROM gauge_review WHERE site=2 AND depth_m=12",Integer.class)==2;
        assert jdbc.queryForObject("SELECT depth_m FROM gauge_review WHERE site=1",Integer.class)==4;
        verify(mongo,times(3)).updateFirst(any(Query.class),any(Update.class),eq(CheckErrorData.class));
        if (System.getenv("P1_MONGO") != null) {
            try (var client = com.mongodb.client.MongoClients.create(System.getenv("P1_MONGO"))) {
                MongoTemplate actual = new MongoTemplate(client, "quality_check");
                for (int i : new int[]{3,4,5,6}) {
                    String issue = "gauge-" + i;
                    jdbc.update("INSERT INTO gauge_review VALUES (?,13)", i);
                    String original = "{\"site\":" + i + ",\"depth_m\":13}";
                    actual.save(CheckErrorData.builder().id(issue).reportId("9").dataJsonStr(original)
                        .repair(0).reasonCode("OUTLIER").build());
                    req.setOldData(Map.of("id",issue,"dataJsonStr",original));
                    var interrupted = mock(MongoTemplate.class, delegatesTo(actual));
                    doAnswer(call -> {
                        Query selector = call.getArgument(0);
                        Update change = call.getArgument(1);
                        if (i==6) throw new IllegalStateException("intent unavailable");
                        if (change.getUpdateObject().toString().contains("APPLIED"))
                            throw new IllegalStateException("post-commit outage");
                        var result = actual.updateFirst(selector,change,CheckErrorData.class);
                        if (i==4) throw new IllegalStateException("lost acknowledgement");
                        return result;
                    }).when(interrupted).updateFirst(any(Query.class),any(Update.class),eq(CheckErrorData.class));
                    setField(executor,"mongoTemplate",interrupted);
                    assert !executor.updateErrorData(req);
                    setField(executor,"mongoTemplate",actual);
                    var doc = actual.findById(issue,CheckErrorData.class);
                    if (i==6) {
                        assert doc.getRepairState()==null;
                        assert jdbc.queryForObject("SELECT depth_m FROM gauge_review WHERE site=6",Integer.class)==13;
                        continue;
                    }
                    assert "PENDING".equals(doc.getRepairState());
                    req.setUpdateType("3");req.setErrorDataId(List.of(issue));
                    assert !executor.updateErrorData(req);
                    req.setUpdateType("1");
                    if (i==5) jdbc.update("UPDATE gauge_review SET depth_m=7 WHERE site=5");
                    actual.updateFirst(Query.query(Criteria.where("id").is(issue)),new Update()
                        .set("repair_checked",new Date(0)),CheckErrorData.class);
                    executor.reconcileRepairs();
                    executor.reconcileRepairs();
                    doc=actual.findById(issue,CheckErrorData.class);
                    assert "OUTLIER".equals(doc.getReasonCode());
                    assert doc.getRepairState().equals(i==3?"APPLIED":i==4?"ROLLED_BACK":"CONFLICT");
                    assert jdbc.queryForObject("SELECT depth_m FROM gauge_review WHERE site=?",Integer.class,i)
                        ==(i==3?4:i==4?13:7);
                    if(i==4) assert executor.updateErrorData(req);
                    assert !executor.updateErrorData(req);
                }
            }
            System.out.println("P4 OK FIX-06 intent failure, lost acknowledgement, commit recovery, conflict, replay and ignore guard");
        }
        System.out.println("P4 OK remark, ignore two, repair one, duplicate rollback, constraint rollback, stale rejection");
    }
}
