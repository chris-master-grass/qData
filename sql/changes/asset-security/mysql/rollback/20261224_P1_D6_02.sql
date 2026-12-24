-- Stop writers. Reject rollback while any active category requires the new semantics.
DROP PROCEDURE IF EXISTS p1_d6_restore_single;
DELIMITER //
CREATE PROCEDURE p1_d6_restore_single()
BEGIN
  IF EXISTS(SELECT 1 FROM dg_desensitize_rule WHERE del_flag='0' GROUP BY data_category_id HAVING COUNT(*)>1)
    OR EXISTS(SELECT 1 FROM dg_desensitize_rule WHERE replace_rule='NULL' OR effective_from IS NOT NULL OR effective_until IS NOT NULL)
  THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Resolve new rules and time windows before rollback';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='dg_desensitize_rule' AND index_name='uq_rule_category')
  THEN ALTER TABLE dg_desensitize_rule ADD UNIQUE INDEX uq_rule_category ((CASE WHEN del_flag='0' THEN data_category_id END));
  END IF;
  ALTER TABLE dg_desensitize_rule DROP INDEX ix_rule_resolution, DROP COLUMN effective_from, DROP COLUMN effective_until;
END //
DELIMITER ;
CALL p1_d6_restore_single();
DROP PROCEDURE p1_d6_restore_single;
