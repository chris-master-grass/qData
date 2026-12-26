package tech.qiantong.qdata.server;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.*;
import tech.qiantong.qdata.module.ds.service.api.impl.SqlOrigins;
import java.util.function.UnaryOperator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tech.qiantong.qdata.module.dg.service.desensitizeRules.OutputPolicyService;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.ExecuteConfig;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ReqParam;
import tech.qiantong.qdata.module.ds.dal.dataobject.dto.ResParam;
import tech.qiantong.qdata.module.ds.service.api.QueryResultPolicy;

/** Bind each review to the stored definition and the exact executable request (including debug requests). */
@Component
public class ReviewedQueryPolicy implements QueryResultPolicy {
    private final JdbcTemplate db;
    private final OutputPolicyService output;
    public ReviewedQueryPolicy(JdbcTemplate db,OutputPolicyService output) {
        this.db=db;
        this.output=output;
    }
    private static final String REVIEW =
        "SELECT r.config_snapshot,r.request_snapshot,r.response_snapshot,r.field_mapping,r.policy_version "+
        "FROM ds_output_review r JOIN ds_api a ON a.id=r.api_id AND a.del_flag='0' "+
        "AND BINARY a.api_version=BINARY r.api_version AND BINARY a.config_json=BINARY r.config_snapshot "+
        "AND BINARY COALESCE(a.req_params,'[]')=BINARY r.request_snapshot AND BINARY a.res_params=BINARY r.response_snapshot "+
        "WHERE r.enabled=1 AND r.reviewer_id>0 AND r.approved_at<=NOW() AND r.api_id=? "+
        "AND BINARY r.api_version=BINARY ? AND r.source_id=?";

    @Override
    @Transactional(readOnly=true)
    public UnaryOperator<Map<String,Object>> resolve(DsApiDO api, Long clientId, Long userId) {
        if((clientId==null)==(userId==null) || (clientId==null?userId:clientId)<=0 ||
                api==null || api.getId()==null || api.getExecuteConfig()==null || api.getApiVersion()==null ||
                api.getResParamsList()==null || api.getResParamsList().isEmpty()) return null;
        String source=api.getExecuteConfig().getSourceId();
        if(source==null || !source.matches("[1-9][0-9]{0,17}")) return null;
        List<String[]> found=db.query(REVIEW,(rs,n)->new String[]{rs.getString(1),rs.getString(2),
                rs.getString(3),rs.getString(4),rs.getString(5)},api.getId(),api.getApiVersion(),Long.valueOf(source));
        if(found.size()!=1) return null;
        String[] row=found.get(0);
        ExecuteConfig config=JSON.parseObject(row[0],ExecuteConfig.class);
        ExecuteConfig requested=JSON.parseObject(JSON.toJSONString(api.getExecuteConfig()),ExecuteConfig.class);
        if(config.getSqlText()==null) config.setSqlText("");
        if(requested.getSqlText()==null) requested.setSqlText("");
        if(!JSON.toJSONString(config).equals(JSON.toJSONString(requested))
                || !JSON.toJSONString(JSON.parseArray(row[1],ReqParam.class)).equals(JSON.toJSONString(
                    api.getReqParamsList()==null?Collections.emptyList():api.getReqParamsList()))
                || !JSON.toJSONString(JSON.parseArray(row[2],ResParam.class)).equals(JSON.toJSONString(api.getResParamsList()))
                || !row[4].matches("[A-Za-z0-9._-]{1,64}")) return null;

        Set<String> fields=new LinkedHashSet<>();
        for(ResParam col:api.getResParamsList()) {
            if(col==null || col.getFieldName()==null || !fields.add(col.getFieldName())) return null;
        }
        // Recheck physical names on every approval, publication, debug and client request.
        Map<String,Long> classification=new HashMap<>();
        Set<String> unresolved=new HashSet<>();
        db.query("SELECT database_name,schema_name,table_name,column_name,policy_category,resolved "+
                "FROM dg_scoped_field_policy WHERE source_id=?", rs -> {
            String field=rs.getString(3)+"."+rs.getString(4);
            if(!rs.getBoolean(6)) unresolved.add(field);
            else classification.merge(rs.getString(1)+"."+rs.getString(2)+"."+field,rs.getLong(5),(a,b)->-1L);
        },source);
        Set<String> mapped=new HashSet<>();
        Map<String,Long> categories=new LinkedHashMap<>();
        JSONArray mapping=JSON.parseArray(row[3]);
        if(mapping==null) return null;
        if(api.getApiServiceType()!=null && !api.getApiServiceType().equals(config.getApiServiceType())) return null;
        try {
            if(!SqlOrigins.matches(SqlOrigins.inspect(db,config,api.getResParamsList()),mapping))return null;
        } catch(IllegalArgumentException unsupported) {
            return null;
        }
        for(int i=0;i<mapping.size();i++) {
            JSONObject m=mapping.getJSONObject(i);
            if(m==null || !mapped.add(m.getString("alias"))) return null;
            for(String key:Arrays.asList("schema","table","column","alias")) {
                String name=m.getString(key);
                if(name==null || !name.matches("[a-zA-Z_\\p{L}][a-zA-Z_0-9\\p{L}]*")) return null;
            }
            if("1".equals(config.getApiServiceType()) && (!m.getString("table").equals(config.getTableName())
                    || !m.getString("column").equals(m.getString("alias")))) return null;
            if("MASK".equals(m.getString("decision")) && m.getLong("categoryId")!=null && m.getLong("categoryId")>0)
                categories.put(m.getString("alias"),m.getLong("categoryId"));
            else if(!"PUBLIC".equals(m.getString("decision")) || m.containsKey("categoryId")) return null;
            String field=(m.getString("table")+"."+m.getString("column")).toLowerCase(Locale.ROOT);
            if(unresolved.contains(field)) return null;
            String schema=m.getString("schema");
            String database=m.containsKey("database")?m.getString("database"):schema;
            Long current=classification.get((database+"."+schema+".").toLowerCase(Locale.ROOT)+field);
            if(current!=null && !current.equals(categories.getOrDefault(m.getString("alias"),0L))) return null;
        }
        if(!mapped.equals(fields)) return null;
        api.setOutputPolicyVersion(row[4]);
        return output.resolve(clientId,userId,"3",fields,categories);
    }
}
