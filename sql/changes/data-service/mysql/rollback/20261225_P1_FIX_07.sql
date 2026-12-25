-- Archive reviews and logs first. Refuse rollback with business events or permissions in use.
CREATE TEMPORARY TABLE fix07_guard (n BIGINT CHECK(n=0));
INSERT INTO fix07_guard SELECT COUNT(*) FROM ds_output_event;
INSERT INTO fix07_guard SELECT COUNT(*) FROM ds_api_log WHERE request_id IS NOT NULL OR policy_version IS NOT NULL;
INSERT INTO fix07_guard SELECT COUNT(*) FROM system_role_menu r JOIN system_menu m ON r.menu_id=m.menu_id WHERE m.perms='ds:api:review';
DROP TEMPORARY TABLE fix07_guard;
DELETE FROM system_menu WHERE perms='ds:api:review';
ALTER TABLE ds_api_log DROP INDEX uq_ds_request, DROP INDEX ix_ds_policy, DROP COLUMN request_id, DROP COLUMN policy_version;
DROP TABLE ds_output_event;
