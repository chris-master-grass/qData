-- Existing releases must be verified before pinning. Never infer a historical selection.
ALTER TABLE mc_table ADD COLUMN released_log_id BIGINT NULL, ADD COLUMN released_version INT NULL;
