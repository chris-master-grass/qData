CREATE TABLE ds_output_event (
  id BIGINT AUTO_INCREMENT PRIMARY KEY, api_id BIGINT NOT NULL, api_version VARCHAR(128) NOT NULL,
  source_id BIGINT NOT NULL, policy_version VARCHAR(64) NOT NULL,
  action VARCHAR(16) NOT NULL, actor_id BIGINT NOT NULL, created_at DATETIME(6) DEFAULT CURRENT_TIMESTAMP(6),
  config_snapshot LONGTEXT NOT NULL, request_snapshot LONGTEXT NOT NULL, response_snapshot LONGTEXT NOT NULL,
  field_mapping JSON NOT NULL, INDEX ix_review_history (api_id,id)
);
INSERT INTO ds_output_event(api_id,api_version,source_id,policy_version,action,actor_id,created_at,
    config_snapshot,request_snapshot,response_snapshot,field_mapping)
SELECT api_id,api_version,source_id,policy_version,IF(enabled=1,'APPROVED','REVOKED'),COALESCE(reviewer_id,0),
    approved_at,config_snapshot,request_snapshot,response_snapshot,field_mapping FROM ds_output_review;
ALTER TABLE ds_api_log ADD request_id VARCHAR(36), ADD policy_version VARCHAR(64),
    ADD UNIQUE INDEX uq_ds_request(request_id), ADD INDEX ix_ds_policy(policy_version);
INSERT INTO system_menu(menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
SELECT 'API 字段审核',parent_id,9,'#','',1,0,'F','0','0','ds:api:review','#','qData',NOW()
FROM system_menu WHERE perms='ds:api:edit' LIMIT 1;
