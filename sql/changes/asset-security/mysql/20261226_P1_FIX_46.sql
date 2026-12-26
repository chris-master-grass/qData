-- Resolve a registered asset through its source and, when present, its exact metadata row.
-- A stale link must not silently inherit the classification of the default database.
CREATE SQL SECURITY INVOKER VIEW dg_asset_origin AS
SELECT a.id AS asset_id, TRIM(a.datasource_id) AS source_id, LOWER(TRIM(a.table_name)) AS table_name,
       CASE WHEN a.valid_flag='1' AND d.id IS NOT NULL AND
          (NULLIF(TRIM(a.table_id),'') IS NULL OR a.table_id='0' OR t.id IS NOT NULL)
          THEN 1 ELSE 0 END AS resolved,
       LOWER(COALESCE(NULLIF(TRIM(t.db_name),''),s.default_db)) AS database_name,
       LOWER(COALESCE(NULLIF(TRIM(t.schema_name),''),IF(s.default_db=s.default_schema,NULLIF(TRIM(t.db_name),''),NULL),s.default_schema)) AS schema_name,
       LOWER(s.default_db) AS default_db, LOWER(s.default_schema) AS default_schema
FROM da_asset a
LEFT JOIN da_datasource d ON CAST(d.id AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci=TRIM(a.datasource_id) AND d.del_flag='0' AND d.valid_flag='1'
LEFT JOIN (
  SELECT id, NULLIF(TRIM(cfg->>'$.dbname'),'') COLLATE utf8mb4_unicode_ci AS default_db,
    CASE WHEN LOWER(datasource_type) IN ('postgresql','kingbase8','sqlserver','sql_server')
      THEN NULLIF(TRIM(cfg->>'$.sid'),'') COLLATE utf8mb4_unicode_ci ELSE NULLIF(TRIM(cfg->>'$.dbname'),'') COLLATE utf8mb4_unicode_ci END AS default_schema
  FROM (SELECT id,datasource_type,IF(JSON_VALID(datasource_config),datasource_config,'{}') cfg FROM da_datasource) config
) s ON s.id=d.id
LEFT JOIN mc_table t ON CAST(t.id AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci=TRIM(a.table_id) AND t.datasource_id=d.id
  AND LOWER(TRIM(t.table_name)) COLLATE utf8mb4_unicode_ci=LOWER(TRIM(a.table_name)) AND t.del_flag='0' AND t.valid_flag='1'
WHERE a.del_flag='0';

CREATE SQL SECURITY INVOKER VIEW dg_scoped_field_policy AS
SELECT o.source_id, o.database_name, o.schema_name, o.table_name, LOWER(TRIM(c.column_name)) AS column_name,
       MIN(o.asset_id) AS asset_id,
       MIN(o.resolved=1 AND o.database_name IS NOT NULL AND o.schema_name IS NOT NULL) AS resolved,
       MIN(o.database_name=o.default_db AND o.schema_name=o.default_schema) AS default_scope,
       CASE WHEN COUNT(*)<>1 OR MIN(o.resolved)=0 OR o.database_name IS NULL OR o.schema_name IS NULL
                 OR MIN(c.valid_flag)<>'1' THEN -1
            WHEN COUNT(b.assetcolumn_id)=1 THEN
              CASE WHEN MIN(b.asset_id)=MIN(o.asset_id) AND MIN(b.valid_flag)='1'
                     AND MIN(b.data_category_id)>0 THEN MIN(b.data_category_id) ELSE -1 END
            WHEN MAX(COALESCE(NULLIF(TRIM(c.sensitive_level_id),''),'0')<>'0')=1 THEN -1
            ELSE 0 END AS policy_category
FROM dg_asset_origin o JOIN da_asset_column c ON c.asset_id=o.asset_id AND c.del_flag='0'
LEFT JOIN dg_desensitize_assetcolumn b ON b.assetcolumn_id=c.id AND b.del_flag='0'
GROUP BY o.source_id,o.database_name,o.schema_name,o.table_name,LOWER(TRIM(c.column_name));
