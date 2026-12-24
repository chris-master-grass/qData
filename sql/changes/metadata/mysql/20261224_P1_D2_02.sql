-- Stop collectors before applying. Existing rows have no verifiable expected field count.
ALTER TABLE mc_table_log ADD COLUMN snapshot_size INT NULL,
    ADD UNIQUE INDEX uq_mc_snapshot_run (instance_id,task_id,db_id,table_name);
