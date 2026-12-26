package tech.qiantong.qdata.module.ds.service.api.impl;

import com.alibaba.fastjson2.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.*;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import tech.qiantong.qdata.module.ds.dal.mapper.api.DsApiMapper;
import tech.qiantong.qdata.module.ds.service.api.QueryResultPolicy;

/** Serialise transitions on the definition. Only approved snapshots can be used by the query engine. */
@Service
public class ApiReviews {
    private final JdbcTemplate db;
    private final DsApiMapper mapper;
    private final QueryResultPolicy policy;

    public ApiReviews(JdbcTemplate db, DsApiMapper mapper, QueryResultPolicy policy) {
        this.db = db;
        this.mapper = mapper;
        this.policy = policy;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new ServiceException("ds.error.review", reason);
    }

    DsApiDO locked(Long id) {
        check(id != null && !db.queryForList("SELECT id FROM ds_api WHERE id=? AND del_flag=0 FOR UPDATE", id).isEmpty(),
                "API 不存在");
        return mapper.selectById(id);
    }

    static boolean query(DsApiDO api) {
        return "1".equals(api.getApiServiceType()) || "2".equals(api.getApiServiceType());
    }

    private DsApiDO definition(Long id) {
        DsApiDO api = locked(id);
        check(query(api), "仅支持查询服务");
        api.setExecuteConfig(JSON.parseObject(api.getConfigJson(), ExecuteConfig.class));
        api.setResParamsList();
        check(api.getExecuteConfig()!=null && api.getResParamsList()!=null && !api.getResParamsList().isEmpty(),
                "请先配置数据源和返回字段");
        return api;
    }

    void publish(DsApiDO api, Long actor) {
        if (!query(api)) return;
        requirePolicy(definition(api.getId()), actor);
    }

    private void requirePolicy(DsApiDO api, Long actor) {
        check(policy.resolve(api, null, actor)!=null, "请先完成当前配置的字段审核并核对脱敏策略");
    }

    private void event(long id, String action, long actor) {
        check(db.update("INSERT INTO ds_output_event(api_id,api_version,source_id,policy_version,action,actor_id,"+
                "config_snapshot,request_snapshot,response_snapshot,field_mapping) SELECT api_id,api_version,source_id,"+
                "policy_version,?,?,config_snapshot,request_snapshot,response_snapshot,field_mapping FROM ds_output_review WHERE api_id=?",
                action,actor,id)==1,"未找到审核记录");
    }

    void invalidate(long id, long actor) {
        if (!db.queryForList("SELECT api_id FROM ds_output_review WHERE api_id=?",id).isEmpty()) {
            db.update("UPDATE ds_output_review SET enabled=0 WHERE api_id=?",id);
            event(id,"INVALIDATED",actor);
        }
    }

    private List<Map<String,Object>> history(long id) {
        return db.queryForList("SELECT id,api_version AS apiVersion,source_id AS sourceId,policy_version AS policyVersion,"+
                "action,actor_id AS actorId,created_at AS createdAt,CAST(field_mapping AS CHAR) AS mapping "+
                "FROM ds_output_event WHERE api_id=? ORDER BY id DESC",id);
    }

    @Transactional
    public Map<String,Object> read(long id) {
        DsApiDO api=definition(id);
        Map<String,Object> data=new LinkedHashMap<>();
        data.put("history",history(id));
        data.put("fields",api.getResParamsList());
        data.put("config",api.getExecuteConfig());
        try {
            data.put("origins",SqlOrigins.inspect(db,api.getExecuteConfig(),api.getResParamsList()));
        } catch (IllegalArgumentException unsupported) {
            data.put("originError",unsupported.getMessage());
        }
        data.put("status",api.getStatus());
        data.put("apiVersion",api.getApiVersion());
        data.put("revision",revision(id));
        data.put("categories",db.queryForList("SELECT id,name FROM dg_data_category WHERE del_flag=0 AND valid_flag=1 ORDER BY name,id"));
        return data;
    }

    // Include the event cursor so even a second editor of the same definition cannot overwrite a submission.
    private String revision(long id) {
        return db.queryForObject("SELECT SHA2(JSON_ARRAY(api_version,config_json,req_params,res_params,status,"+
                "(SELECT MAX(id) FROM ds_output_event WHERE api_id=?)),256) FROM ds_api WHERE id=?",String.class,id,id);
    }

    @Transactional
    public void change(long id, String action, String revision, JSONArray mapping, long actor) {
        DsApiDO api=definition(id);
        check(revision(id).equals(revision),"配置已变化，请刷新后重试");
        check(!"1".equals(api.getStatus()),"请先将 API 下线");
        List<Map<String,Object>> records=history(id);
        String last=records.isEmpty()?"":String.valueOf(records.get(0).get("action"));
        if ("APPROVED".equals(action)) {
            check("SUBMITTED".equals(last),"请先提交字段映射");
            check(db.update("UPDATE ds_output_review SET enabled=1,reviewer_id=?,approved_at=NOW() WHERE api_id=? AND enabled=0",
                    actor,id)==1,"当前版本不可审核");
            requirePolicy(api,actor);
        } else if ("REVOKED".equals(action)) {
            check("SUBMITTED".equals(last)||"APPROVED".equals(last),"没有可撤销的审核");
            db.update("UPDATE ds_output_review SET enabled=0 WHERE api_id=?",id);
        } else {
            check("DRAFT".equals(action)||"SUBMITTED".equals(action),"未知操作");
            check(!"APPROVED".equals(last) && !"SUBMITTED".equals(last),"请先撤销原审核");
            validate(api,mapping);
            db.update("DELETE FROM ds_output_review WHERE api_id=?",id);
            db.update("INSERT INTO ds_output_review(api_id,api_version,source_id,config_snapshot,request_snapshot,"+
                    "response_snapshot,field_mapping,policy_version,enabled) SELECT id,api_version,?,config_json,"+
                    "COALESCE(req_params,'[]'),res_params,?,?,0 FROM ds_api WHERE id=?",
                    Long.valueOf(api.getExecuteConfig().getSourceId()),mapping.toJSONString(),UUID.randomUUID().toString(),id);
        }
        event(id,action,actor);
    }

    private void validate(DsApiDO api, JSONArray mapping) {
        ExecuteConfig config=api.getExecuteConfig();
        check(config.getSourceId()!=null && config.getSourceId().matches("[1-9][0-9]{0,17}"),"无效数据源");
        check(config.getApiServiceType()!=null && config.getApiServiceType().equals(api.getApiServiceType()),"服务类型不一致");
        try {
            check(SqlOrigins.matches(SqlOrigins.inspect(db,config,api.getResParamsList()),mapping),"审核映射与实际字段来源不一致");
        } catch (IllegalArgumentException unsupported) {
            throw new ServiceException("ds.error.review",unsupported.getMessage());
        }
        Set<String> fields=new HashSet<>();
        for (ResParam p:api.getResParamsList()) check(fields.add(p.getFieldName()),"返回字段重复");
        check(mapping!=null && mapping.size()==fields.size(),"请逐项确认全部返回字段");
        for (int i=0;i<mapping.size();i++) {
            JSONObject m=mapping.getJSONObject(i);
            check(m!=null && fields.remove(m.getString("alias")),"返回字段不存在或重复");
            for (String key:Arrays.asList("schema","table","column","alias")) {
                String name=m.getString(key);
                check(name!=null && name.matches("[a-zA-Z_\\p{L}][a-zA-Z_0-9\\p{L}]*"),"请填写正确的来源库、表和字段");
            }
            if ("1".equals(config.getApiServiceType())) {
                check(m.getString("table").equals(config.getTableName()) && m.getString("column").equals(m.getString("alias")),
                        "表服务的映射必须匹配实际表和字段");
            }
            if ("MASK".equals(m.getString("decision"))) {
                check(db.queryForObject("SELECT COUNT(*) FROM dg_data_category WHERE id=? AND valid_flag=1 AND del_flag=0",
                        Integer.class,m.getLong("categoryId"))==1,"请指定有效分类");
            } else check("PUBLIC".equals(m.getString("decision"))&&!m.containsKey("categoryId"),"请明确选择公开或脱敏");
        }
    }
}
