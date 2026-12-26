-- Run with a SELECT-only account in the candidate MySQL schema. No keys, users or URLs in the output.
START TRANSACTION READ ONLY;
SELECT 'D0.release_columns',COUNT(*) FROM information_schema.columns WHERE table_schema=database()
  AND (table_name,column_name) IN (('mc_table_log','snapshot_size'),('mc_table','released_log_id'),
  ('mc_table','released_version'),('ai_chat_message','question_key'),('dg_desensitize_rule','effective_from'),
  ('dg_desensitize_rule','effective_until'),('dg_desensitize_whitelist','preview_approved'))
UNION ALL SELECT 'D2.collection_columns',COUNT(*) FROM information_schema.columns WHERE table_schema=database()
  AND (table_name,column_name) IN (('mc_task','object_types'),('mc_task','sync_actions'),('mc_task','missing_action'),
  ('mc_table','object_kind'),('mc_table','missing_status'))
UNION ALL SELECT 'D5.catalog_tables',COUNT(*) FROM information_schema.tables WHERE table_schema=database()
  AND table_name IN ('ai_analysis_dataset','ai_analysis_role')
UNION ALL SELECT 'D2.header_columns',COUNT(*) FROM information_schema.columns WHERE table_schema=database()
  AND table_name='mc_table' AND column_name IN ('last_collected_at','header_pending')
UNION ALL SELECT 'D6.scoped_views',COUNT(*) FROM information_schema.views WHERE table_schema=database()
  AND table_name IN ('dg_asset_origin','dg_scoped_field_policy') AND security_type='INVOKER'
UNION ALL SELECT 'D6.publication_columns',COUNT(*) FROM information_schema.columns WHERE table_schema=database()
  AND table_name='da_asset_publication' AND column_name IN ('asset_id','category_id','display_name','update_frequency',
  'delivery_status','delivery_form','description','revision','changed_by','changed_at')
UNION ALL SELECT 'D0.strategy_keys',COUNT(DISTINCT strategy_key) FROM att_audit_rule WHERE del_flag='0' AND valid_flag='1'
UNION ALL SELECT 'D0.review_table',COUNT(*) FROM information_schema.tables WHERE table_schema=database() AND table_name='ds_output_review'
UNION ALL SELECT 'D5.registered',COUNT(*) FROM ai_model WHERE del_flag='0'
UNION ALL SELECT 'D5.enabled',COUNT(*) FROM ai_model WHERE del_flag='0' AND valid_flag='1'
UNION ALL SELECT 'D6.levels_pending',COUNT(*) FROM dg_data_level WHERE del_flag='0' AND (short_name LIKE 'PENDING%' OR short_name='UNRATED')
UNION ALL SELECT 'D6.categories',COUNT(*) FROM dg_data_category WHERE del_flag='0'
UNION ALL SELECT 'D6.bindings',COUNT(*) FROM dg_desensitize_assetcolumn WHERE del_flag='0'
UNION ALL SELECT 'D6.enabled_bindings',COUNT(*) FROM dg_desensitize_assetcolumn WHERE del_flag='0' AND valid_flag='1'
UNION ALL SELECT 'D6.pending_category_16',COUNT(*) FROM dg_desensitize_assetcolumn WHERE del_flag='0' AND data_category_id=16
UNION ALL SELECT 'D6.active_rules',COUNT(*) FROM dg_desensitize_rule WHERE del_flag='0' AND valid_flag='1'
UNION ALL SELECT 'D6.active_whitelist',COUNT(*) FROM dg_desensitize_whitelist WHERE del_flag='0' AND valid_flag='1';
ROLLBACK;
