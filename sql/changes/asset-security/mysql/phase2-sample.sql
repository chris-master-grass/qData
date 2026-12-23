SET NAMES utf8mb4;
-- 仅适用于 qData 演示库。用约束检查保留编号，冲突时停止，不覆盖同名配置。
DROP TEMPORARY TABLE IF EXISTS d62_check;
CREATE TEMPORARY TABLE d62_check (ok TINYINT NOT NULL CHECK(ok=1));
START TRANSACTION;
-- 样本中的 7 条历史绑定引用分类 16，不能让普通新增分类自动占用这个编号。
INSERT INTO d62_check SELECT COUNT(*)=7 FROM dg_desensitize_assetcolumn WHERE data_category_id=16 AND del_flag='0';
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_data_category WHERE id=16 AND NOT(create_by<=>'D6-2');
INSERT INTO d62_check SELECT COUNT(*)=1 FROM system_menu WHERE menu_id=2350 AND path='security' AND parent_id=2314;
INSERT INTO d62_check SELECT COUNT(*)=0 FROM system_menu WHERE menu_id BETWEEN 86200 AND 86234 AND NOT(create_by<=>'D6-2');
INSERT INTO d62_check SELECT COUNT(*)=0 FROM system_menu WHERE NOT(create_by<=>'D6-2') AND
 (component IN ('dg/safety/dataLevel/index','dg/safety/dataCategory/index','dg/safety/sensitiveList/index')
 OR (parent_id=2350 AND path IN ('dataLevel','dataCategory','sensitiveList')));
INSERT INTO d62_check SELECT COUNT(*)=0 FROM system_role_menu WHERE menu_id BETWEEN 86200 AND 86234;
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_data_category_cat WHERE (id IN (300,301,302,303,399,400,401,402) OR code IN ('A05','A05A01','A05A02','A05A03','A07','A07A03','A07A04','A08')) AND NOT(create_by<=>'D6-2');
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_data_level WHERE id IN (3,4,5,6,7) AND NOT(create_by<=>'D6-2');
INSERT INTO d62_check SELECT COUNT(*)=5 FROM dg_data_category WHERE del_flag='0' AND
    ((id IN (7,8,9) AND cat_code='A05A03' AND cat_id IN (302,303)) OR (id IN (10,11) AND cat_code='A05A01' AND cat_id IN (302,301)));

-- 目录名来自已登记的分类描述，保留编码与一致的已有目录 ID。
INSERT INTO dg_data_category_cat (id,parent_id,code,name,sort_order,create_by) VALUES
(300,0,'A05','保险信息',5,'D6-2'),
(301,300,'A05A01','保单基本信息',1,'D6-2'),
(302,300,'A05A02','理赔案件信息',2,'D6-2'),
(303,300,'A05A03','财产险标的信息',3,'D6-2'),
(399,0,'A07','交易信息',7,'D6-2'),
(401,399,'A07A03','交易对手信息',3,'D6-2'),
(400,399,'A07A04','交易金额信息',4,'D6-2'),
(402,0,'A08','水文信息',8,'D6-2')
ON DUPLICATE KEY UPDATE id=dg_data_category_cat.id;

UPDATE dg_data_category SET cat_id=303 WHERE id IN (7,8,9) AND cat_id=302 AND cat_code='A05A03' AND del_flag='0';
UPDATE dg_data_category SET cat_id=301 WHERE id IN (10,11) AND cat_id=302 AND cat_code='A05A01' AND del_flag='0';

-- 原始样本只包含分级引用，沿用原始编号临时显示，不代表正式敏感度或明文查看许可。
INSERT INTO dg_data_level (id,name,short_name,sensitive_level,sort_order,description,create_by) VALUES
(3,'原分级 3（待确认）','PENDING3',3,3,'原分级定义缺失，待业务确认','D6-2'),
(4,'原分级 4（待确认）','PENDING4',4,4,'原分级定义缺失，待业务确认','D6-2'),
(5,'原分级 5（待确认）','PENDING5',5,5,'原分级定义缺失，待业务确认','D6-2'),
(6,'原分级 6（待确认）','PENDING6',6,6,'原分级定义缺失，待业务确认','D6-2')
ON DUPLICATE KEY UPDATE id=dg_data_level.id;

-- 分类 16 暂不推定风险等级。停用占位分级和分类，防止被选为新绑定或规则。
-- 原有 13 条字段绑定及其启停状态全部保留，不创建白名单。
INSERT INTO dg_data_level (id,name,short_name,sensitive_level,sort_order,valid_flag,description,create_by)
VALUES (7,'未定级（待确认）','UNRATED',NULL,7,'0','仅用于缺失原始分级的历史水文字段','D6-2')
ON DUPLICATE KEY UPDATE id=dg_data_level.id;
INSERT INTO dg_data_category (id,cat_id,cat_code,name,short_name,data_level_id,valid_flag,description,create_by)
VALUES (16,402,'A08','待确认水文字段','PENDING_WATER',7,'0','仅恢复历史绑定关联，确认正式分类及分级前保持预览受限','D6-2')
ON DUPLICATE KEY UPDATE id=dg_data_category.id;
INSERT INTO d62_check SELECT COUNT(*)=1 FROM dg_data_category c JOIN dg_data_level l ON l.id=c.data_level_id
WHERE c.id=16 AND c.name='待确认水文字段' AND c.valid_flag='0' AND c.del_flag='0'
  AND l.id=7 AND l.short_name='UNRATED' AND l.sensitive_level IS NULL AND l.valid_flag='0';
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_desensitize_assetcolumn b
LEFT JOIN dg_data_category c ON c.id=b.data_category_id AND c.del_flag='0'
WHERE b.del_flag='0' AND c.id IS NULL;
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_desensitize_rule WHERE data_category_id=16 AND del_flag='0';
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_desensitize_whitelist WHERE data_category_id=16 AND del_flag='0';

-- 供原有分类页面的优先级选择器使用。编码取自 dg_data_category.priority 的字段注释。
INSERT INTO system_dict_type(dict_name,dict_type,status,create_by,create_time)
SELECT '数据分类优先级','dg_data_priority','0','D6-2',NOW()
WHERE NOT EXISTS (SELECT 1 FROM system_dict_type WHERE dict_type='dg_data_priority');
INSERT INTO system_dict_data(dict_sort,dict_label,dict_value,dict_type,create_by,create_time)
SELECT x.n,x.label,x.val,'dg_data_priority','D6-2',NOW() FROM (
  SELECT 1 n,'最高' label,'HIGHEST' val UNION ALL SELECT 2,'高','HIGH' UNION ALL SELECT 3,'中','MEDIUM'
  UNION ALL SELECT 4,'低','LOW' UNION ALL SELECT 5,'最低','LOWEST'
) x WHERE NOT EXISTS (SELECT 1 FROM system_dict_data d WHERE d.dict_type='dg_data_priority' AND d.dict_value=x.val);

-- 复用数据资产 → 数据安全。菜单和按钮仅声明权限，不写入角色关系。
INSERT INTO system_menu (menu_id,menu_name,parent_id,order_num,path,component,menu_type,perms,create_by,create_time) VALUES
(86200,'数据分级',2350,2,'dataLevel','dg/safety/dataLevel/index','C','dg:datalevel:list','D6-2',NOW()),
(86210,'数据分类',2350,3,'dataCategory','dg/safety/dataCategory/index','C','dg:dataCategory:list','D6-2',NOW()),
(86220,'敏感清单',2350,4,'sensitiveList','dg/safety/sensitiveList/index','C','dg:dgdesensitizelist:list','D6-2',NOW())
ON DUPLICATE KEY UPDATE menu_id=system_menu.menu_id;
INSERT INTO system_menu (menu_id,menu_name,parent_id,order_num,path,component,menu_type,perms,create_by,create_time)
SELECT p.base+b.n,CONCAT(p.label,b.label),p.parent,b.n+IF(p.base=86230,5,0),'#','','F',CONCAT(p.prefix,b.action),'D6-2',NOW()
FROM (
 SELECT 86200 base,86200 parent,'数据分级' label,'dg:datalevel:' prefix UNION ALL
 SELECT 86210,86210,'数据分类','dg:dataCategory:' UNION ALL
 SELECT 86220,86220,'敏感清单','dg:dgdesensitizelist:' UNION ALL
 SELECT 86230,86210,'分类目录','dg:dataCategoryCat:'
) p CROSS JOIN (
 SELECT 0 n,'列表' label,'list' action UNION ALL SELECT 1,'查询','query' UNION ALL SELECT 2,'新增','add'
 UNION ALL SELECT 3,'编辑','edit' UNION ALL SELECT 4,'删除','remove'
) b WHERE (b.n<>0 OR p.base=86230) AND NOT EXISTS (SELECT 1 FROM system_menu m WHERE m.menu_id=p.base+b.n);

INSERT INTO d62_check SELECT COUNT(*)=20 FROM system_menu WHERE menu_id BETWEEN 86200 AND 86234 AND create_by='D6-2';
INSERT INTO d62_check SELECT COUNT(*)=0 FROM dg_data_category c
LEFT JOIN dg_data_category_cat d ON d.id=c.cat_id AND d.code=c.cat_code AND d.del_flag='0'
LEFT JOIN dg_data_level l ON l.id=c.data_level_id AND l.del_flag='0'
WHERE c.del_flag='0' AND (d.id IS NULL OR l.id IS NULL);
COMMIT;
DROP TEMPORARY TABLE d62_check;
