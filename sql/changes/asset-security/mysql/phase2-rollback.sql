-- D6 第二阶段回退。使用 mysql 客户端遇错停止，停写并备份后执行。
-- 仅针对本次首次补齐的样本库。新增业务记录、角色授权或目录改动时先人工核对。
-- 七张表整体改名保留，回退不删除规则、白名单等业务数据。
SET NAMES utf8mb4;
DROP TEMPORARY TABLE IF EXISTS d62_rollback_check;
CREATE TEMPORARY TABLE d62_rollback_check (ok TINYINT NOT NULL CHECK(ok=1));
INSERT INTO d62_rollback_check SELECT COUNT(*)=7 FROM information_schema.tables
WHERE table_schema=DATABASE() AND table_comment LIKE 'D6-2 %' AND table_name IN
('dg_data_category_cat','dg_data_level','dg_sensitive_level','dg_desensitize_rule',
 'dg_desensitize_interval','dg_desensitize_whitelist','dg_desensitize_user_rel');
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM information_schema.tables
WHERE table_schema=DATABASE() AND table_name LIKE 'd62_saved_%';
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM system_role_menu WHERE menu_id BETWEEN 86200 AND 86234;
INSERT INTO d62_rollback_check SELECT COUNT(*)=20 FROM system_menu WHERE menu_id BETWEEN 86200 AND 86234 AND create_by='D6-2';
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM dg_data_category WHERE id>13 AND id<>16;
INSERT INTO d62_rollback_check SELECT COUNT(*)=1 FROM dg_data_category
WHERE id=16 AND cat_id=402 AND cat_code='A08' AND data_level_id=7 AND valid_flag='0' AND del_flag='0'
  AND name='待确认水文字段' AND create_by='D6-2' AND updater_id IS NULL AND update_time=create_time;
INSERT INTO d62_rollback_check SELECT COUNT(*)=5 FROM dg_data_category WHERE del_flag='0' AND
 ((id IN (7,8,9) AND cat_code='A05A03' AND cat_id=303) OR (id IN (10,11) AND cat_code='A05A01' AND cat_id=301));
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM dg_desensitize_assetcolumn WHERE id>13;
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM dg_desensitize_rule;
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM dg_desensitize_whitelist;
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM dg_data_level WHERE NOT(create_by<=>'D6-2');
INSERT INTO d62_rollback_check SELECT COUNT(*)=0 FROM dg_data_category_cat WHERE NOT(create_by<=>'D6-2');

START TRANSACTION;
DELETE FROM system_menu WHERE menu_id BETWEEN 86200 AND 86234 AND create_by='D6-2';
DELETE FROM system_dict_data WHERE dict_type='dg_data_priority' AND create_by='D6-2';
DELETE FROM system_dict_type WHERE dict_type='dg_data_priority' AND create_by='D6-2'
 AND NOT EXISTS (SELECT 1 FROM system_dict_data WHERE dict_type='dg_data_priority');
DELETE FROM dg_data_category WHERE id=16 AND create_by='D6-2' AND valid_flag='0' AND name='待确认水文字段';
UPDATE dg_data_category SET cat_id=302 WHERE id IN (7,8,9,10,11) AND cat_id IN (301,303);
COMMIT;

RENAME TABLE dg_data_category_cat TO d62_saved_data_category_cat,
             dg_data_level TO d62_saved_data_level,
             dg_sensitive_level TO d62_saved_sensitive_level,
             dg_desensitize_rule TO d62_saved_desensitize_rule,
             dg_desensitize_interval TO d62_saved_desensitize_interval,
             dg_desensitize_whitelist TO d62_saved_desensitize_whitelist,
             dg_desensitize_user_rel TO d62_saved_desensitize_user_rel;
DROP TEMPORARY TABLE d62_rollback_check;
