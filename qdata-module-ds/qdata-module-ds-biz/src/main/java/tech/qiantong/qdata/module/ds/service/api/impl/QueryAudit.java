package tech.qiantong.qdata.module.ds.service.api.impl;

import java.util.*;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.qiantong.qdata.common.database.core.PageResult;
import tech.qiantong.qdata.module.ds.dal.dataobject.api.DsApiDO;

final class QueryAudit {
    private static final Logger LOG=LoggerFactory.getLogger(QueryAudit.class);
    private QueryAudit() {}
    static Object execute(DsApiDO api,Long client,Long user,Supplier<Object> action) {
        if (api.getAuditRequestId()==null) api.setAuditRequestId(UUID.randomUUID().toString());
        long start=System.nanoTime();
        int count=0;
        boolean success=false;
        api.setOutputPolicyVersion("unresolved");
        try {
            Object result=action.get();
            Object rows=result instanceof PageResult ? ((PageResult<?>)result).getData() : result;
            if ("3".equals(api.getResDataType()) && rows instanceof Map) rows=((Map<?,?>)rows).get("data");
            count=rows==null?0:rows instanceof Collection?((Collection<?>)rows).size():1;
            success=true;
            return result;
        } finally {
            LOG.info("query request={} client={} user={} api={} durationMs={} rows={} success={} policy={}",
                    api.getAuditRequestId(),client,user,api.getId(),(System.nanoTime()-start)/1000000,count,success,api.getOutputPolicyVersion());
        }
    }
}
