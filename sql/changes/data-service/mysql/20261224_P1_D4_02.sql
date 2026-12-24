-- Reviewed definitions only. Seed no grants. A mapping contains the physical origin of each returned alias.
CREATE TABLE ds_output_review (
  api_id BIGINT NOT NULL PRIMARY KEY, api_version VARCHAR(128) NOT NULL, source_id BIGINT NOT NULL,
  config_snapshot LONGTEXT NOT NULL, request_snapshot LONGTEXT NOT NULL, response_snapshot LONGTEXT NOT NULL,
  field_mapping JSON NOT NULL, policy_version VARCHAR(64) NOT NULL,
  reviewer_id BIGINT NULL, approved_at DATETIME NULL, enabled TINYINT NOT NULL DEFAULT 0,
  CHECK (enabled=0 OR (reviewer_id>0 AND reviewer_id IS NOT NULL AND approved_at IS NOT NULL))
);
