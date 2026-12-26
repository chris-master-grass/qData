package tech.qiantong.qdata.module.da.service.asset;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.common.utils.SecurityUtils;

import java.util.*;

@Service
@RequiredArgsConstructor
public class AssetPublicationService {
    private final JdbcTemplate db;

    @Data
    public static class Request {
        private Long revision;
        private Long categoryId;
        private String displayName;
        private String updateFrequency;
        private String deliveryStatus;
        private String deliveryForm;
        private String description;
    }

    private static final String CATEGORIES = "SELECT id,name,code FROM att_asset_cat WHERE del_flag='0' AND valid_flag='1'";
    private static final String ACCESS = " AND (? OR EXISTS (SELECT 1 FROM da_asset_project_rel r " +
            "JOIN att_project p ON p.id=r.project_id AND p.code=r.project_code AND p.valid_flag='1' AND p.del_flag='0' " +
            "JOIN att_project_user_rel u ON u.project_id=p.id AND u.valid_flag='1' AND u.del_flag='0' " +
            "WHERE r.asset_id=a.id AND r.valid_flag='1' AND r.del_flag='0' AND u.user_id=?))";

    private Map<String,Object> asset(Long id, boolean lock) {
        Long actor = SecurityUtils.getUserId();
        List<Map<String,Object>> rows = db.queryForList(
                "SELECT a.name,a.status,a.type,a.cat_code AS catCode,a.table_comment AS tableComment," +
                "a.create_type AS createType,a.datasource_id AS sourceId,a.table_name AS physicalName," +
                "t.db_name AS databaseName,t.schema_name AS schemaName,o.resolved " +
                "FROM da_asset a LEFT JOIN dg_asset_origin o ON o.asset_id=a.id LEFT JOIN mc_table t ON t.id=a.table_id " +
                "WHERE a.id=? AND a.del_flag='0' AND a.valid_flag='1'" + ACCESS + (lock ? " FOR UPDATE" : ""),
                id, SecurityUtils.isAdmin(actor), actor);
        if (rows.size()!=1) throw new AccessDeniedException("Asset unavailable");
        return rows.get(0);
    }

    public Map<String,Object> lineageOrigin(Long id) {
        Map<String,Object> row = asset(id, false);
        if (!"1".equals(row.get("type")) || !"1".equals(String.valueOf(row.get("resolved"))))
            throw new AccessDeniedException("Asset origin unavailable");
        Long actor = SecurityUtils.getUserId();
        if (!SecurityUtils.isAdmin(actor) && db.queryForObject("SELECT COUNT(*) FROM da_datasource_project_rel r " +
                "JOIN att_project p ON p.id=r.project_id AND p.code=r.project_code AND p.valid_flag='1' AND p.del_flag='0' " +
                "JOIN att_project_user_rel u ON u.project_id=p.id AND u.valid_flag='1' AND u.del_flag='0' " +
                "WHERE r.datasource_id=? AND r.valid_flag='1' AND u.user_id=?", Long.class, row.get("sourceId"), actor)==0)
            throw new AccessDeniedException("Source unavailable");
        return row;
    }

    private Map<String,Object> profile(Long id, Map<String,Object> asset) {
        List<Map<String,Object>> saved = db.queryForList("SELECT category_id AS categoryId,display_name AS displayName," +
                "update_frequency AS updateFrequency,delivery_status AS deliveryStatus,delivery_form AS deliveryForm," +
                "description,revision FROM da_asset_publication WHERE asset_id=?", id);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("revision", 0L);
        result.put("displayName", asset.get("name"));
        result.put("description", asset.get("tableComment"));
        result.put("status", asset.get("status"));
        result.put("catCode", asset.get("catCode"));
        if (!saved.isEmpty()) result.putAll(saved.get(0));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String,Object> read(Long id) {
        Map<String,Object> result = profile(id, asset(id, false));
        result.put("categories", db.queryForList(CATEGORIES + " ORDER BY code,id"));
        return result;
    }

    private static String valid(String value, int limit, String... allowed) {
        if (value==null || value.trim().isEmpty() || value.trim().length()>limit ||
                (allowed.length>0 && !Arrays.asList(allowed).contains(value)))
            throw new ServiceException("da.publication.invalid", "请核对集市展示信息和交付选项");
        return value.trim();
    }

    @Transactional(rollbackFor = Exception.class)
    public long change(Long id, Request input, boolean publish) {
        Map<String,Object> row = asset(id, true);
        long revision = ((Number)profile(id,row).get("revision")).longValue();
        if (!Objects.equals(input.revision, revision) || !(publish ? "1" : "2").equals(row.get("status")))
            throw new ServiceException("da.publication.stale", "发布状态已变化，请刷新后重新操作");
        Long actor = SecurityUtils.getUserId();
        if (publish) {
            if ("1".equals(row.get("createType")) || ("1".equals(row.get("type")) && !"1".equals(String.valueOf(row.get("resolved"))))
                    || db.queryForList(CATEGORIES + " AND id=? FOR UPDATE", input.categoryId).size()!=1)
                throw new ServiceException("da.publication.category", "请确认资产已登记、来源有效且集市类目可用");
            db.update("INSERT INTO da_asset_publication(asset_id,category_id,display_name,update_frequency,delivery_status," +
                    "delivery_form,description,revision,changed_by,changed_at) VALUES(?,?,?,?,?,?,?,?,?,NOW(6)) " +
                    "ON DUPLICATE KEY UPDATE category_id=VALUES(category_id),display_name=VALUES(display_name)," +
                    "update_frequency=VALUES(update_frequency),delivery_status=VALUES(delivery_status)," +
                    "delivery_form=VALUES(delivery_form),description=VALUES(description),revision=VALUES(revision)," +
                    "changed_by=VALUES(changed_by),changed_at=NOW(6)", id, input.categoryId, valid(input.displayName,128),
                    valid(input.updateFrequency,24,"REALTIME","HOURLY","DAILY","WEEKLY","MONTHLY","ON_DEMAND"),
                    valid(input.deliveryStatus,24,"READY","ON_REQUEST"),
                    valid(input.deliveryForm,24,"TABLE","API","FILE"),valid(input.description,1024),revision+1,actor);
        } else if (revision>0) {
            db.update("UPDATE da_asset_publication SET revision=revision+1,changed_by=?,changed_at=NOW(6) WHERE asset_id=?", actor,id);
        }
        db.update("UPDATE da_asset SET status=?,updater_id=?,update_time=NOW(6) WHERE id=?", publish?"2":"1",actor,id);
        return publish || revision>0 ? revision+1 : 0;
    }
}
