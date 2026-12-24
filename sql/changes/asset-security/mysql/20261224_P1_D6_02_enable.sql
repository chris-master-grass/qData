-- Only after all old readers have drained. Then enable qdata.mask.multiple on all writers.
ALTER TABLE dg_desensitize_rule DROP INDEX uq_rule_category;
