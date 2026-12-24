-- Archive and retire API rules and user exemptions first. Keep legacy whitelist readers offline.
UPDATE dg_desensitize_whitelist SET valid_flag='0' WHERE del_flag='0';
DELETE FROM system_dict_data WHERE dict_type='dg_application_scene' AND dict_value='3' AND create_by='P1-D6-03';
ALTER TABLE dg_desensitize_whitelist DROP COLUMN preview_approved;
