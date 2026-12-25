package tech.qiantong.qdata.server;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tech.qiantong.qdata.common.core.domain.CommonResult;
import tech.qiantong.qdata.common.database.DialectFactory;
import tech.qiantong.qdata.common.database.constants.DbQueryProperty;
import tech.qiantong.qdata.common.database.constants.DbType;
import tech.qiantong.qdata.common.utils.SecurityUtils;
import tech.qiantong.qdata.module.da.dal.dataobject.datasource.DaDatasourceDO;
import tech.qiantong.qdata.module.da.dal.mapper.datasource.DaDatasourceMapper;
import tech.qiantong.qdata.module.mc.dal.dataobject.metadata.McTableDO;
import tech.qiantong.qdata.module.mc.dal.mapper.metadata.McTableMapper;
import tech.qiantong.qdata.neo4j.dto.LineageDTO;
import tech.qiantong.qdata.neo4j.service.LineageDataService;

/** Resolve the graph root on the server. A metadata ID is not an asset ID. */
@RestController
@RequiredArgsConstructor
public class MetadataLineageController {
    private final McTableMapper tables;
    private final DaDatasourceMapper sources;
    private final LineageDataService graph;

    @GetMapping("/mc/table/{id}/lineage")
    @PreAuthorize("@ss.hasPermi('mc:metadata:table:query')")
    public CommonResult<LineageDTO> lineage(@PathVariable("id") Long id) {
        Long actor=SecurityUtils.getUserId();
        McTableDO table=tables.visibleTable(id,actor,SecurityUtils.isAdmin(actor));
        if(table==null)throw new AccessDeniedException("Table unavailable");
        DaDatasourceDO source=sources.selectById(table.getDatasourceId());
        if(source==null)throw new AccessDeniedException("Source unavailable");
        DbQueryProperty config=new DbQueryProperty(source.getDatasourceType(),source.getIp(),source.getPort(),source.getDatasourceConfig());
        config.setDbName(table.getDbName());
        if(table.getSchemaName()!=null)config.setSid(table.getSchemaName());
        String name=DialectFactory.getDialect(DbType.getDbType(config.getDbType())).getTableName(config,table.getTableName());
        return CommonResult.success(graph.lineage(config.trainToHostPort(),name));
    }
}
