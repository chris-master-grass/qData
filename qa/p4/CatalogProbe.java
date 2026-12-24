import java.util.*;
import java.nio.file.*;
import com.alibaba.fastjson2.JSON;
import tech.qiantong.qdata.common.core.page.PageResult;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;
import tech.qiantong.qdata.module.dg.controller.admin.dataLevel.*;
import tech.qiantong.qdata.module.dg.controller.admin.dataLevel.vo.*;
import tech.qiantong.qdata.module.dg.dal.mapper.dataLevel.*;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataLevel.*;
import tech.qiantong.qdata.module.dg.service.dataLevel.impl.*;
import tech.qiantong.qdata.module.dg.controller.admin.dataCategory.*;
import tech.qiantong.qdata.module.dg.controller.admin.dataCategory.vo.*;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategory.*;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategory.*;
import tech.qiantong.qdata.module.dg.service.dataCategory.impl.*;
import tech.qiantong.qdata.module.dg.controller.admin.dataCategoryCat.*;
import tech.qiantong.qdata.module.dg.controller.admin.dataCategoryCat.vo.*;
import tech.qiantong.qdata.module.dg.dal.mapper.dataCategoryCat.*;
import tech.qiantong.qdata.module.dg.dal.dataobject.dataCategoryCat.*;
import tech.qiantong.qdata.module.dg.service.dataCategoryCat.impl.*;
import tech.qiantong.qdata.module.dg.controller.admin.desensitizeList.*;
import tech.qiantong.qdata.module.dg.controller.admin.desensitizeList.vo.*;
import tech.qiantong.qdata.module.dg.dal.mapper.desensitizeList.*;
import tech.qiantong.qdata.module.dg.dal.dataobject.desensitizeList.*;
import tech.qiantong.qdata.module.dg.service.desensitizeList.impl.*;

/** Controllers and tree construction use the pre-migration catalog, with mapper reads isolated. */
class CatalogProbe {
    static <T> PageResult<T> page(List<T> rows){return new PageResult<>(rows,(long)rows.size());}
    static final DgDataLevelController level=new DgDataLevelController();
    static final DgDataCategoryCatController dir=new DgDataCategoryCatController();
    static final DgDataCategoryController category=new DgDataCategoryController();
    static final DgDesensitizeAssetcolumnController link=new DgDesensitizeAssetcolumnController();
    static void init() throws Exception {
        var data=JSON.parseObject(Files.readString(Path.of("qa/p4/catalog.json")));
        var levels=data.getList("levels",DgDataLevelDO.class);
        var dirs=data.getList("dirs",DgDataCategoryCatDO.class);
        var categories=data.getList("categories",DgDataCategoryDO.class);
        var bindings=data.getList("bindings",DgDesensitizeAssetcolumnDO.class);
        var config=new com.baomidou.mybatisplus.core.MybatisConfiguration();
        for(var mapper:List.of(DgDataCategoryMapper.class,DgDataCategoryCatMapper.class,DgDataLevelMapper.class))
            config.addMapper(mapper);
        var lm=mock(DgDataLevelMapper.class);
        var dm=mock(DgDataCategoryCatMapper.class);
        var cm=mock(DgDataCategoryMapper.class);
        var bm=mock(DgDesensitizeAssetcolumnMapper.class);
        when(lm.selectPage(any(DgDataLevelPageReqVO.class))).thenReturn(page(levels));
        when(lm.selectList(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(
            levels.stream().filter(DgDataLevelDO::getValidFlag).toList());
        when(dm.selectList()).thenReturn(dirs);
        when(dm.selectList(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(
            dirs.stream().filter(DgDataCategoryCatDO::getValidFlag).toList());
        when(cm.selectPage(any(DgDataCategoryPageReqVO.class))).thenReturn(page(categories));
        when(cm.selectJoinList(eq(DgDataCategoryDO.class),any())).thenReturn(
            categories.stream().filter(DgDataCategoryDO::getValidFlag).toList());
        when(bm.selectPage(any(DgDesensitizeAssetcolumnPageReqVO.class))).thenAnswer(a->{
            DgDesensitizeAssetcolumnPageReqVO request=a.getArgument(0);
            return page(bindings.stream().filter(r->request.getAssetId()==null || request.getAssetId().equals(r.getAssetId()))
                .filter(r->request.getDataCategoryId()==null || request.getDataCategoryId().equals(r.getDataCategoryId())).toList());
        });
        when(bm.selectDesensitizeAssetcolumnById(anyLong())).thenAnswer(a->
            bindings.stream().filter(r->r.getId().equals(a.getArgument(0))).findFirst().orElseThrow());
        var ls=new DgDataLevelServiceImpl();setField(ls,"dgDataLevelMapper",lm);setField(level,"dgDataLevelService",ls);
        var ds=new DgDataCategoryCatServiceImpl();setField(ds,"dgDataCategoryCatMapper",dm);setField(dir,"dgDataCategoryCatService",ds);
        var cs=new DgDataCategoryServiceImpl();setField(cs,"dgDataCategoryMapper",cm);
        setField(cs,"dgDataCategoryCatMapper",dm);setField(category,"dgDataCategoryService",cs);
        var bs=new DgDesensitizeAssetcolumnServiceImpl();setField(bs,"dgDesensitizeAssetcolumnMapper",bm);
        setField(link,"dgDesensitizeAssetcolumnService",bs);
    }
    static Object read(java.net.URI uri){
        var query=new HashMap<String,String>();
        if(uri.getQuery()!=null) for(String pair:uri.getQuery().split("&")){
            var kv=pair.split("=");query.put(kv[0],kv[1]);
        }
        return switch(uri.getPath()){
            case "/dg/dataLevel/list" -> level.list(new DgDataLevelPageReqVO());
            case "/dg/dataLevel/listAll" -> level.listAll(new DgDataLevelPageReqVO());
            case "/dg/dataCategoryCat/list" -> dir.list();
            case "/dg/dataCategory/list" -> category.list(new DgDataCategoryPageReqVO());
            case "/dg/dataCategory/selectTree" -> category.selectTree(query.get("type"));
            case "/dg/DgDesensitizeList/list" -> {
                var req=new DgDesensitizeAssetcolumnPageReqVO();
                if(query.containsKey("assetId"))req.setAssetId(Long.valueOf(query.get("assetId")));
                if(query.containsKey("dataCategoryId"))req.setDataCategoryId(Long.valueOf(query.get("dataCategoryId")));
                yield link.list(req);
            }
            case "/dg/DgDesensitizeList/4" -> link.getInfo(4L);
            default -> throw new IllegalArgumentException();
        };
    }
}
