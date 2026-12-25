import java.util.*;
import java.io.*;
import java.time.*;
import java.nio.file.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.http.ResponseEntity;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import cn.hutool.json.JSONObject;
import com.alibaba.fastjson2.JSON;
import tech.qiantong.qdata.server.ReviewedQueryPolicy;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.*;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.DgDataCategoryMapper;
import tech.qiantong.qdata.module.dg.dal.mapper.dataLevel.DgDataLevelMapper;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataLevel.DgDataLevelDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.DgDataCategoryDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeList.DgDesensitizeAssetcolumnDO;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeRules.*;
import tech.qiantong.qdata.module.dg.dal.dataobject.whitelist.*;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.*;
import tech.qiantong.qdata.module.dg.service.desensitizeList.IDgDesensitizeAssetcolumnService;
import tech.qiantong.qdata.module.dg.service.whitelist.IDgDesensitizeWhitelistService;
import tech.qiantong.qdata.module.da.dal.mapper.assetColumn.DaAssetColumnMapper;
import tech.qiantong.qdata.module.da.dal.dataobject.assetColumn.DaAssetColumnDO;
import tech.qiantong.qdata.module.da.controller.admin.asset.DaAssetController;
import tech.qiantong.qdata.module.da.service.asset.impl.DaAssetServiceImpl;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class OutputProbe {
    static DgDesensitizeRuleDO rule(String scene) {
        var r=new DgDesensitizeRuleDO();
        r.setId(81L);r.setDataCategoryId(51L);r.setApplicationScene(scene);r.setValidFlag(true);
        r.setMaskType("2");r.setReplaceRule("4".equals(scene)?"NULL":"CUSTOM");r.setReplaceContent("****");
        var range=new DgDesensitizeIntervalDO();
        range.setIntervalNo(1L);range.setValidFlag(true);range.setStartNum(3L);range.setEndNum(6L);
        r.setIntervalList(List.of(range));
        return r;
    }
    static DaAssetColumnDO col(long id,String name) {
        var c=new DaAssetColumnDO();c.setColumnName(name);c.setId(id);c.setAssetId(4L);c.setValidFlag(true);
        return c;
    }
    static final Map<String,Object> row=Map.of("station_code","ABCDEFGH","water_level_m","3.12");
    public static void main(String[] args) throws Exception {
        var categories=mock(DgDataCategoryMapper.class);
        var levels=mock(DgDataLevelMapper.class);
        var rules=mock(IDgDesensitizeRuleService.class);
        var white=mock(IDgDesensitizeWhitelistService.class);
        var category=new DgDataCategoryDO();category.setValidFlag(true);category.setDataLevelId(13L);
        when(categories.selectById(51L)).thenReturn(category);
        var level=new DgDataLevelDO();level.setValidFlag(true);level.setShortName("L3");
        when(levels.selectById(13L)).thenReturn(level);
        for(String scene:List.of("1","3","4")) when(rules.resolveRule(51L,scene)).thenReturn(rule(scene));
        var entry=new DgDesensitizeWhitelistDO();
        var member=new DgDesensitizeUserRelDO();
        member.setValidFlag(true);member.setDesensitizeId(71L);member.setEffectiveCategory("1");member.setUserId(301L);
        entry.setId(71L);entry.setDataCategoryId(51L);entry.setEffectiveCategory("1");entry.setValidFlag(true);
        entry.setPreviewApproved(true);entry.setUserList(List.of(member));
        entry.setStartTime(new Date(System.currentTimeMillis()-172800000L));
        entry.setEndTime(new Date(System.currentTimeMillis()+172800000L));
        when(white.getDgDesensitizeWhitelistByCategoryId(51L)).thenReturn(entry);
        var output=new OutputPolicyService(categories,levels,rules,white);
        var env=System.getenv();
        var db=new JdbcTemplate(new DriverManagerDataSource(env.get("P2_URL"),"coordinator",env.get("P2_PASS")));
        var bridge=new ReviewedQueryPolicy(db,output);
        for(long id=9;id<=12;id++) {
            var api=db.queryForObject("SELECT id,api_version,config_json,res_params FROM ds_api WHERE id=?",(rs,n)->{
                var a=new DsApiDO();a.setId(rs.getLong(1));a.setApiVersion(rs.getString(2));
                a.setExecuteConfig(JSON.parseObject(rs.getString(3),ExecuteConfig.class));
                a.setResParamsList(JSON.parseArray(rs.getString(4),ResParam.class));return a;
            },id);
            assert bridge.resolve(api,null,null)==null && bridge.resolve(api,301L,301L)==null;
            Map<String,Object> input=new LinkedHashMap<>();
            for(var p:api.getResParamsList()) input.put(p.getFieldName(),p.getFieldName().toLowerCase().startsWith("station")?"ABCDEFGH":"3.12");
            String key=id<11?"STATION_CODE":"station_code";
            var apply=bridge.resolve(api,301L,null);
            assert apply!=null;
            for(int i=0;i<100;i++) assert "AB****GH".equals(apply.apply(input).get(key));
            assert "AB****GH".equals(bridge.resolve(api,null,301L).apply(input).get(key));
            assert "ABCDEFGH".equals(input.get(key));
            String original=api.getExecuteConfig().getSqlText();
            api.getExecuteConfig().setSqlText("SELECT station_code FROM other_station");
            assert bridge.resolve(api,301L,null)==null;
            api.getExecuteConfig().setSqlText(original);
            db.update("UPDATE ds_output_review SET field_mapping=JSON_REMOVE(field_mapping,'$[0]') WHERE api_id=?",id);
            assert bridge.resolve(api,301L,null)==null;
            api.setApiVersion("obsolete");
            assert bridge.resolve(api,301L,null)==null;
        }
        verify(rules,times(8)).resolveRule(51L,"3");
        verifyNoInteractions(white);
        var assets=new DaAssetServiceImpl(){
            @Override public Map<String,Object> getColumnData(JSONObject req) {
                Map<String,Object> data=new HashMap<>();
                data.put("columns",List.of(Map.of("field","station_code"),Map.of("field","water_level_m")));
                data.put("tableData",List.of(row));return data;
            }
        };
        var fields=mock(DaAssetColumnMapper.class);
        var bindings=mock(IDgDesensitizeAssetcolumnService.class);
        var binding=new DgDesensitizeAssetcolumnDO();binding.setAssetId(4L);binding.setAssetcolumnId(20L);
        binding.setValidFlag(true);binding.setDataCategoryId(51L);
        when(fields.countResolvedFields(anyLong())).thenReturn(2);
        when(fields.findByAssetId(4L)).thenReturn(List.of(col(20L,"station_code"),col(21L,"water_level_m")));
        when(bindings.list(any())).thenReturn(List.of(binding));
        setField(assets,"daAssetColumnMapper",fields);setField(assets,"dgDesensitizeAssetcolumnService",bindings);
        setField(assets,"outputPolicy",output);
        var controller=new DaAssetController(){ @Override public Long getUserId(){return 301L;} };
        setField(controller,"daAssetService",assets);
        JSONObject req=new JSONObject().set("id",4L).set("pageNum",1).set("pageSize",20);
        var preview=DaAssetController.class.getMethod("getPreview",JSONObject.class)
            .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value();
        var export=DaAssetController.class.getMethod("exportPreview",JSONObject.class)
            .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value();
        assert preview.contains("da:asset:query") && !preview.contains("previewExport") &&
            export.contains("da:asset:previewExport") && export.contains("da:asset:query");
        assert controller.getPreview(req).toString().contains("ABCDEFGH");
        assert assets.dataMaskings(4L,List.of(row),302L,"1").get(0).get("station_code").equals("AB****GH");
        byte[] bytes=(byte[])((ResponseEntity<?>)controller.exportPreview(req)).getBody();
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var cells=book.getSheetAt(0).getRow(1);
            assert cells.getCell(0)==null && "3.12".equals(cells.getCell(1).getStringCellValue());
        }
        if(env.get("P3_XLSX")!=null) Files.write(Path.of(env.get("P3_XLSX")),bytes);
        for(int i=0;i<4;i++){
            entry.setDataCategoryId(i==0?52L:51L);entry.setValidFlag(i!=1);entry.setPreviewApproved(i!=2);
            if(i==3) entry.setEndTime(new Date(1));
            assert assets.dataMaskings(4L,List.of(row),301L,"1").get(0).get("station_code").equals("AB****GH");
        }
        if (env.containsKey("P4_RUN")) {
            for (long id:List.of(1L,3L,4L,16L)) {
                binding.setAssetId(id);
                var code=col(20L,"station_code");code.setAssetId(id);
                var levelM=col(21L,"water_level_m");levelM.setAssetId(id);
                when(fields.findByAssetId(id)).thenReturn(List.of(code,levelM));
                req.set("id",id);
                entry.setEndTime(new Date(System.currentTimeMillis()+86400000L));
                when(rules.resolveRule(51L,"1")).thenReturn(null);
                var denied=controller.getPreview(req);
                assert denied.get("data")==null && !denied.toString().contains("ABCDEFGH");
                when(rules.resolveRule(51L,"1")).thenReturn(rule("1"));
                assert controller.getPreview(req).toString().contains("ABCDEFGH");
                assert assets.dataMaskings(id,List.of(row),302L,"1").get(0).get("station_code").equals("AB****GH");
                entry.setEndTime(new Date(1));
                assert controller.getPreview(req).toString().contains("AB****GH");
                assert assets.dataMaskings(id,List.of(row),301L,"4").get(0).get("station_code")==null;
            }
            binding.setAssetId(4L);req.set("id",4L);
            System.out.println("P4 OK preview 1/3/4/16 missing rule, valid exemption, ordinary user, expired, export");
        }
        level.setShortName("PENDING3");
        assert !(controller.exportPreview(req) instanceof ResponseEntity);
        level.setShortName("L3");binding.setAssetcolumnId(22L);
        assert !(controller.exportPreview(req) instanceof ResponseEntity);
        binding.setAssetcolumnId(20L);
        when(rules.resolveRule(51L,"4")).thenThrow(new IllegalStateException("unavailable"));
        assert !(controller.exportPreview(req) instanceof ResponseEntity);
        System.out.println("Output OK 9/10/11/12, 400 rows, 8 resolutions for 8 requests, user exemptions, workbook and denial");
    }
}
