-- D6 第三阶段。依赖 phase2.sql、phase2-sample.sql 和原资产菜单。
-- mysql 客户端遇错停止。仅增加菜单、权限定义和字典，不授予角色或添加业务策略。
SET NAMES utf8mb4;
DROP TEMPORARY TABLE IF EXISTS d63_check;
CREATE TEMPORARY TABLE d63_check (ok TINYINT NOT NULL CHECK (ok=1));
START TRANSACTION;
INSERT INTO d63_check SELECT COUNT(*)=2 FROM system_menu WHERE menu_id IN (2329,2350) AND status='0';
INSERT INTO d63_check SELECT COUNT(*)=1 FROM system_menu WHERE menu_id=86220 AND parent_id=2350;
INSERT INTO d63_check SELECT COUNT(*)=0 FROM system_menu WHERE
    (menu_id IN (86240,86241,86242,86243,86244,86250,86251,86252,86253,86254,86260)
     OR perms LIKE 'dg:desensitizerules:%' OR perms LIKE 'dg:desensitizewhitelist:%'
     OR perms='da:asset:previewExport' OR (parent_id=2350 AND path IN ('desensitizationRules','whitelist')))
    AND COALESCE(create_by,'') <> 'D6-3';
INSERT INTO d63_check SELECT COUNT(*)=0 FROM system_role_menu
WHERE menu_id IN (86240,86241,86242,86243,86244,86250,86251,86252,86253,86254,86260);

INSERT INTO system_menu (menu_id,menu_name,parent_id,order_num,path,component,menu_type,perms,create_by,create_time) VALUES
(86240,'脱敏规则',2350,5,'desensitizationRules','dg/safety/desensitizationRules/index','C','dg:desensitizerules:list','D6-3',NOW()),
(86250,'脱敏白名单',2350,6,'whitelist','dg/safety/whitelist/index','C','dg:desensitizewhitelist:list','D6-3',NOW()),
(86260,'资产预览数据导出',2329,20,'#','','F','da:asset:previewExport','D6-3',NOW())
ON DUPLICATE KEY UPDATE menu_id=system_menu.menu_id;
INSERT INTO system_menu (menu_id,menu_name,parent_id,order_num,path,component,menu_type,perms,create_by,create_time)
SELECT p.id+b.n,CONCAT(p.label,b.label),p.id,b.n,'#','','F',CONCAT(p.prefix,b.action),'D6-3',NOW()
FROM (
 SELECT 86240 id,'脱敏规则' label,'dg:desensitizerules:' prefix UNION ALL
 SELECT 86250,'脱敏白名单','dg:desensitizewhitelist:'
) p CROSS JOIN (
 SELECT 1 n,'查询' label,'query' action UNION ALL SELECT 2,'新增','add'
 UNION ALL SELECT 3,'编辑','edit' UNION ALL SELECT 4,'删除','remove'
) b WHERE NOT EXISTS (SELECT 1 FROM system_menu m WHERE m.menu_id=p.id+b.n);

INSERT INTO d63_check SELECT COUNT(*)=0 FROM system_dict_type WHERE
    dict_type IN ('dg_application_scene','dg_mask_type','dg_replace_rule','effective_category_type')
    AND COALESCE(create_by,'') <> 'D6-3';
INSERT INTO d63_check SELECT COUNT(*)=0 FROM system_dict_data WHERE
    dict_type IN ('dg_application_scene','dg_mask_type','dg_replace_rule','effective_category_type')
    AND COALESCE(create_by,'') <> 'D6-3';
INSERT INTO system_dict_type(dict_name,dict_type,status,create_by,create_time)
SELECT t.label,t.code,'0','D6-3',NOW() FROM (
 SELECT '脱敏应用场景' label,'dg_application_scene' code UNION ALL SELECT '脱敏类型','dg_mask_type'
 UNION ALL SELECT '替换规则','dg_replace_rule' UNION ALL SELECT '白名单生效对象','effective_category_type'
) t WHERE NOT EXISTS (SELECT 1 FROM system_dict_type d WHERE d.dict_type=t.code);
INSERT INTO system_dict_data(dict_sort,dict_label,dict_value,dict_type,create_by,create_time)
SELECT t.n,t.label,t.val,t.code,'D6-3',NOW() FROM (
 SELECT 1 n,'资产预览' label,'1' val,'dg_application_scene' code UNION ALL
 SELECT 2,'资产导出','4','dg_application_scene' UNION ALL SELECT 1,'展示脱敏','2','dg_mask_type'
 UNION ALL SELECT 1,'自定义掩码','CUSTOM','dg_replace_rule' UNION ALL SELECT 1,'用户','1','effective_category_type'
) t WHERE NOT EXISTS (SELECT 1 FROM system_dict_data d WHERE d.dict_type=t.code AND d.dict_value=t.val);

INSERT INTO d63_check SELECT COUNT(*)=11 FROM system_menu WHERE create_by='D6-3';
INSERT INTO d63_check SELECT COUNT(*)=4 FROM system_dict_type WHERE create_by='D6-3';
INSERT INTO d63_check SELECT COUNT(*)=5 FROM system_dict_data WHERE create_by='D6-3';
COMMIT;
DROP TEMPORARY TABLE d63_check;
