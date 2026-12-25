-- Stop rather than discard any idempotency records.
SET @rollback_mc = IF(EXISTS(SELECT 1 FROM mc_task_instance WHERE workflow_instance_id IS NOT NULL),
  'SELECT * FROM qdata_stop_archive_workflow_instances_first',
  'ALTER TABLE mc_task_instance DROP INDEX uq_mc_workflow, DROP COLUMN workflow_instance_id');
PREPARE rollback_mc FROM @rollback_mc;
EXECUTE rollback_mc;
DEALLOCATE PREPARE rollback_mc;
