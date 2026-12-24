-- Null-safe upgrade. Old memberships do not gain any new privilege.
ALTER TABLE dg_desensitize_whitelist ADD COLUMN preview_approved TINYINT(1) NOT NULL DEFAULT 0;
INSERT INTO system_dict_data(dict_sort,dict_label,dict_value,dict_type,create_by,create_time)
SELECT 3,'API 输出','3','dg_application_scene','P1-D6-03',NOW()
WHERE NOT EXISTS (SELECT 1 FROM system_dict_data WHERE dict_type='dg_application_scene' AND dict_value='3');
