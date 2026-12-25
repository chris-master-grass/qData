-- Classification is per physical field, including a level with no usable masking binding.
-- Never filter disabled bindings out of this join: they must block raw output.
CREATE SQL SECURITY INVOKER VIEW dg_field_policy AS
SELECT TRIM(a.datasource_id) AS source_id, LOWER(TRIM(a.table_name)) AS table_name,
       LOWER(TRIM(c.column_name)) AS column_name,
       CASE WHEN COUNT(*) <> 1 OR MIN(a.valid_flag) <> '1' OR MIN(c.valid_flag) <> '1' THEN -1
            WHEN COUNT(b.assetcolumn_id) = 1 THEN
                CASE WHEN MIN(b.asset_id) = MIN(a.id) AND MIN(b.valid_flag) = '1'
                          AND MIN(b.data_category_id) > 0 THEN MIN(b.data_category_id) ELSE -1 END
            WHEN MAX(COALESCE(NULLIF(TRIM(c.sensitive_level_id), ''), '0') <> '0') = 1 THEN -1
            ELSE 0 END AS policy_category
FROM da_asset a JOIN da_asset_column c ON c.asset_id = a.id AND c.del_flag = '0'
LEFT JOIN dg_desensitize_assetcolumn b ON b.assetcolumn_id = c.id AND b.del_flag = '0'
WHERE a.del_flag = '0'
GROUP BY TRIM(a.datasource_id), LOWER(TRIM(a.table_name)), LOWER(TRIM(c.column_name));
