-- MySQL 8. Run in one connection. An unexpected route or changed policy skips the entire group.
START TRANSACTION;
SET @d4_limit = '{"enable":"1","times":60,"seconds":60}';
SELECT COUNT(*) INTO @d4_matches FROM ds_api
WHERE del_flag = '0' AND valid_flag = '1' AND status = '1' AND req_method = '2'
  AND ((id = 9 AND api_url = '/api/water/stations' AND api_service_type = '1')
    OR (id = 10 AND api_url = '/api/water/level/station/daily/list' AND api_service_type = '2')
    OR (id = 11 AND api_url = '/api/water/level/latestMonth/agv/detail' AND api_service_type = '2'))
  AND BINARY limit_json = BINARY @d4_limit
FOR UPDATE;
UPDATE ds_api SET limit_json = NULL
WHERE @d4_matches = 3 AND id IN (9, 10, 11) AND BINARY limit_json = BINARY @d4_limit;
SELECT @d4_matches AS matched_apis, ROW_COUNT() AS changed_apis;
COMMIT;
SELECT id, limit_json FROM ds_api WHERE id IN (9, 10, 11) ORDER BY id;
