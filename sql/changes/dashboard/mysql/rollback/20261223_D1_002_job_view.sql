-- Manual rollback only. Keep unrelated grants and any node still in use.
START TRANSACTION;
SET @d1_menu = NULL;
SELECT menu_id INTO @d1_menu FROM system_menu
WHERE perms = 'dpp:jobTask:list' AND parent_id = 2477 AND menu_type = 'F'
  AND remark = '20261223_D1_002_job_view'
FOR UPDATE;

DELETE FROM system_role_menu
WHERE menu_id = @d1_menu AND (role_id, project_id) IN ((10, 1), (15, 2), (16, 3));

SELECT COUNT(*) INTO @d1_children FROM system_menu WHERE parent_id = @d1_menu;
DELETE FROM system_menu
WHERE menu_id = @d1_menu AND @d1_children = 0
  AND NOT EXISTS (SELECT 1 FROM system_role_menu WHERE menu_id = @d1_menu);
COMMIT;
