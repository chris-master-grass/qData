import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import tech.qiantong.qdata.common.database.utils.AesEncryptUtil;
import cn.hutool.json.JSONObject;
import com.alibaba.fastjson2.JSON;
import tech.qiantong.qdata.common.database.*;
import tech.qiantong.qdata.common.database.core.DbColumn;
import tech.qiantong.qdata.common.core.redis.RedisCache;
import tech.qiantong.qdata.module.da.controller.admin.asset.DaAssetController;
import tech.qiantong.qdata.module.da.controller.admin.asset.vo.DaAssetRespVO;
import tech.qiantong.qdata.module.da.dal.dataobject.assetColumn.DaAssetColumnDO;
import tech.qiantong.qdata.module.da.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.module.da.dal.mapper.datasource.DaDatasourceMapper;
import tech.qiantong.qdata.module.da.dal.mapper.assetColumn.DaAssetColumnMapper;
import tech.qiantong.qdata.module.da.service.asset.impl.DaAssetServiceImpl;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeList.DgDesensitizeAssetcolumnDO;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.OutputPolicyService;
import tech.qiantong.qdata.module.dg.service.desensitizeList.IDgDesensitizeAssetcolumnService;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

/** Real preview endpoint and mapping checks, with database reads supplied by the isolated fixture. */
public class PreviewProbe {
    static JSONObject fixture;
    static String credential;
    static Object preview(JSONObject request) {
        long id=request.getLong("id");
        JSONObject meta=fixture.getJSONObject(String.valueOf(id));
        String table=meta.getStr("table");
        var controller=new DaAssetController(){@Override public Long getUserId(){return 302L;}};
        var assets=new DaAssetServiceImpl(){
            @Override public DaAssetRespVO getDaAssetById(Long assetId) {
                var data=new DaAssetRespVO();data.setType("1");data.setTableName(table);data.setDatasourceId(12L);
                return data;
            }
        };
        var service=mock(IDgDesensitizeAssetcolumnService.class);
        var fields=mock(DaAssetColumnMapper.class);
        var source=mock(DaDatasourceMapper.class);
        var factory=mock(DataSourceFactory.class);
        var db=mock(DbQuery.class);
        var config=new DaDatasourceDO();
        config.setId(12L);config.setDatasourceType("DM8");
        config.setDatasourceConfig("{\"dbname\":\"DWD\",\"username\":\"report\",\"password\":\""+credential+"\"}");
        when(source.selectById(12L)).thenReturn(config);
        when(factory.createDbQuery(any())).thenReturn(db);
        when(db.valid()).thenReturn(true);
        when(db.generateCheckTableExistsSQL(any(),eq(table))).thenReturn(1);
        List<DaAssetColumnDO> columns=new ArrayList<>();
        List<DgDesensitizeAssetcolumnDO> bindings=new ArrayList<>();
        for(String name:meta.getStr("columns").split(",")){
            var field=new DaAssetColumnDO();
            field.setAssetId(id);field.setColumnName(name);field.setId(1L+columns.size());
            field.setValidFlag(true);field.setPkFlag("0");field.setNullableFlag("1");columns.add(field);
            if("STATION_CODE".equals(name) && Set.of(1L,3L,4L,16L).contains(id)){
                var link=new DgDesensitizeAssetcolumnDO();
                link.setAssetId(id);link.setAssetcolumnId(field.getId());link.setDataCategoryId(16L);link.setValidFlag(true);
                bindings.add(link);
            }
        }
        when(fields.countResolvedFields(id)).thenReturn(columns.size());
        when(fields.findByAssetId(id)).thenReturn(columns);
        when(service.list(any())).thenReturn(bindings);
        when(db.getTableColumns(any(tech.qiantong.qdata.common.database.constants.DbQueryProperty.class),eq(table))).thenReturn(columns.stream().map(DaAssetColumnDO::toDbColumn).toList());
        when(db.countNew(eq(table),any(),anyString())).thenReturn(meta.getInt("total"));
        when(db.queryDbColumnByList(anyList(),eq(table),any(),anyString(),any(),anyLong(),anyLong())).thenAnswer(a->{
            String filter=a.getArgument(3);
            if(!filter.isEmpty()) assert filter.equals("\"2025_01\" > '0'");
            long from=a.getArgument(5),size=a.getArgument(6);
            var rows=new ArrayList<Map<String,Object>>();
            for(long i=from;i<Math.min(meta.getInt("total"),from+size);i++){
                Map<String,Object> row=new LinkedHashMap<>();
                for(var field:columns) {
                    String name=field.getColumnName();
                    row.put(name,switch(name){
                        case "STATION_ID","ID" -> 10001+i;
                        case "STATION_CODE" -> String.format("ST%06d",i+1);
                        case "STATION_NAME" -> "北岸断面"+(i+1);
                        default -> 3.5+(i%12)*0.06;
                    });
                }
                rows.add(row);
            }
            return rows;
        });
        setField(assets,"daAssetColumnMapper",fields);setField(assets,"daDatasourceMapper",source);
        setField(assets,"dataSourceFactory",factory);setField(assets,"redisCache",mock(RedisCache.class));
        setField(assets,"dgDesensitizeAssetcolumnService",service);
        setField(assets,"outputPolicy",new OutputPolicyService(
            mock(tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper.class),null,null,null));
        setField(controller,"daAssetService",assets);
        return controller.getPreview(request);
    }
    public static void main(String[] args) throws Exception {
        credential=AesEncryptUtil.encrypt(UUID.randomUUID().toString());
        fixture=new JSONObject(Files.readString(Path.of("qa/p4/assets.json")));
        var http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String nonce=UUID.randomUUID().toString();
        http.createContext("/da/asset/preview",exchange->{
            try(exchange){
                if(!("Bearer "+nonce).equals(exchange.getRequestHeaders().getFirst("Authorization"))){
                    exchange.sendResponseHeaders(401,-1);return;
                }
                JSONObject req=new JSONObject(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                byte[] data=JSON.toJSONBytes(preview(req));
                exchange.sendResponseHeaders(200,data.length);
                exchange.getResponseBody().write(data);
            }
        });
        CatalogProbe.init();
        http.createContext("/dg/",exchange->{
            try(exchange){
                if(!("Bearer "+nonce).equals(exchange.getRequestHeaders().getFirst("Authorization"))){
                    exchange.sendResponseHeaders(401,-1);return;
                }
                byte[] data=JSON.toJSONBytes(CatalogProbe.read(exchange.getRequestURI()));
                exchange.sendResponseHeaders(200,data.length);
                exchange.getResponseBody().write(data);
            } catch (RuntimeException e) {e.printStackTrace();}
        });
        http.start();
        try {
            var process=new ProcessBuilder("node","--test","qa/asset-security/phase1.test.mjs","qa/asset-security/phase2.test.mjs").inheritIO();
            process.environment().put("QDATA_URL","http://127.0.0.1:"+http.getAddress().getPort());
            process.environment().put("QDATA_TOKEN",nonce);
            assert process.start().waitFor()==0;
            System.out.println("P4 OK original preview and catalog tests on loopback, 14 assets, month filter and unknown column rejected");
        } finally {http.stop(0);}
    }
}
