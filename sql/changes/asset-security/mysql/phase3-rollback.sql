-- 仅回退 D6-3 新增的菜单与字典。存在授权或已配置策略时停止，先人工核对。
DROP TEMPORARY TABLE IF EXISTS d63_check;
CREATE TEMPORARY TABLE d63_check (ok TINYINT NOT NULL CHECK (ok=1));
START TRANSACTION;
INSERT INTO d63_check SELECT COUNT(*)=0 FROM system_role_menu r JOIN system_menu m ON m.menu_id=r.menu_id WHERE m.create_by='D6-3';
INSERT INTO d63_check SELECT COUNT(*)=0 FROM dg_desensitize_rule WHERE del_flag='0';
INSERT INTO d63_check SELECT COUNT(*)=0 FROM dg_desensitize_whitelist WHERE del_flag='0';
DELETE FROM system_menu WHERE create_by='D6-3' AND menu_id BETWEEN 86240 AND 86260;
DELETE FROM system_dict_data WHERE create_by='D6-3' AND dict_type IN ('dg_application_scene','dg_mask_type','dg_replace_rule','effective_category_type');
DELETE FROM system_dict_type WHERE create_by='D6-3' AND dict_type IN ('dg_application_scene','dg_mask_type','dg_replace_rule','effective_category_type');
COMMIT;
DROP TEMPORARY TABLE d63_check;
