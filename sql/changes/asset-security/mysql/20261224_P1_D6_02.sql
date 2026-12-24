-- MySQL 8. Expand before deploying the compatible reader. NULL means open-ended.
ALTER TABLE dg_desensitize_rule
  ADD COLUMN effective_from DATETIME NULL,
  ADD COLUMN effective_until DATETIME NULL,
  ADD INDEX ix_rule_resolution(data_category_id, del_flag, valid_flag, sort_order DESC, id);
