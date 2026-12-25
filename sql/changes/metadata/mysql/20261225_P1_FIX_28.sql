ALTER TABLE mc_task_instance
  ADD COLUMN workflow_instance_id BIGINT NULL COMMENT 'DolphinScheduler workflow instance',
  ADD UNIQUE KEY uq_mc_workflow (task_id,workflow_instance_id);
