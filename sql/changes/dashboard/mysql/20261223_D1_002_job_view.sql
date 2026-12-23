-- MySQL 8, qData 1.6.6. Run in one connection, stop on errors and roll back.
-- Only the three existing project administrator roles may view the D1 job metrics.
-- Rollback: rollback/20261223_D1_002_job_view.sql. Sign in again after either change.
START TRANSACTION;

-- Serialize deployments on the existing DPP operations folder.
SET @d1_parent = NULL;
SELECT menu_id INTO @d1_parent
FROM system_menu
WHERE menu_id = 2477 AND parent_id = 2397 AND path = 'instance'
  AND menu_type = 'M' AND status = '0'
FOR UPDATE;

-- Match the project, role and role key together. Never grant to a global role.
SELECT COUNT(*) INTO @d1_targets
FROM system_role r JOIN att_project p ON p.id = r.project_id
WHERE r.role_name = '项目管理员' AND r.status = '0' AND r.del_flag = '0'
  AND p.valid_flag = '1' AND p.del_flag = '0'
  AND (r.role_id, r.role_key, p.id, p.name) IN (
      (10, 'gly',        1, '基础数据组'),
      (15, 'jcss-admin', 2, '监测数据组'),
      (16, 'yesj-admin', 3, '业务数据组')
  )
FOR UPDATE;

-- Leave any previously registered permission and all existing grants untouched.
SELECT COUNT(*) INTO @d1_existing FROM system_menu WHERE perms = 'dpp:jobTask:list';
INSERT INTO system_menu
    (menu_name, parent_id, order_num, path, menu_type, visible, status,
     perms, icon, create_by, create_time, remark)
SELECT '查看作业统计', @d1_parent, 90, '#', 'F', '0', '0',
       'dpp:jobTask:list', '#', 'D1', CURRENT_TIMESTAMP, '20261223_D1_002_job_view'
FROM DUAL
WHERE @d1_parent IS NOT NULL AND @d1_targets = 3 AND @d1_existing = 0;

SET @d1_menu = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);
INSERT INTO system_role_menu (role_id, menu_id, project_id)
SELECT role_id, @d1_menu, project_id FROM system_role
WHERE @d1_menu IS NOT NULL AND (role_id, project_id) IN ((10, 1), (15, 2), (16, 3));

COMMIT;

-- Expect one active F permission and exactly (project, role) = (1,10), (2,15), (3,16).
-- If prerequisites differ or a conflicting permission exists, review before retrying.
SELECT m.menu_id, m.menu_type, m.status, m.remark, rm.project_id, rm.role_id
FROM system_menu m LEFT JOIN system_role_menu rm ON rm.menu_id = m.menu_id
WHERE m.perms = 'dpp:jobTask:list'
ORDER BY rm.project_id, rm.role_id;
