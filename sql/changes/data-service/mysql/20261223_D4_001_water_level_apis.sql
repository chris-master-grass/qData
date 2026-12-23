-- MySQL 8 / qData. See the matching verification notes and rollback script before deployment.
-- Run in one connection, stop on any error and roll back. Only a matching pair is changed.
START TRANSACTION;
SET @d4_targets = 0;
SELECT COUNT(*) INTO @d4_targets
FROM ds_api
WHERE del_flag = '0' AND status = '1' AND api_service_type = '2' AND req_method = '2'
  AND ((id = 10 AND name = '水文监测水位日报查询服务' AND res_data_type = '3')
    OR (id = 11 AND name = '水资源最近一月平均水位数据服务' AND res_data_type = '2'))
  AND SHA2(JSON_ARRAY(JSON_EXTRACT(config_json, '$'), JSON_EXTRACT(req_params, '$'),
                      JSON_EXTRACT(res_params, '$'), description), 256)
      = CASE id
          WHEN 10 THEN '9fdd84218bb75edd9b2139bb8134f670e9696087d4fe5a88ccf12ba338d13f79'
          WHEN 11 THEN 'e69e291390bb47339c5d84f399e77f904e0127ca860223d98a579aa43638e141'
        END
FOR UPDATE;

SELECT COUNT(*) INTO @d4_sources FROM da_datasource
WHERE del_flag = '0' AND ((id = 3 AND datasource_type = 'DM8' AND datasource_name = '数据中台主题库')
   OR (id = 7 AND datasource_type = 'MySql' AND datasource_name = '水文监测管理系统（第三方库）'));
SET @d4_targets = IF(@d4_sources = 2, @d4_targets, 0);

SET @d4_options = '[]';

SET @d4_sql = 'SELECT STAT_DATE, STATION_CODE, AVG_LEVEL, P95_LEVEL, MAX_LEVEL, MIN_LEVEL
FROM DWS.DWS_WATER_LEVEL_DAILY_AGG
WHERE 1 = 1
${ AND STAT_DATE = :STAT_DATE }
${ AND STATION_CODE = :STATION_CODE }
ORDER BY STAT_DATE DESC, STATION_CODE, STATION_ID';
SET @d4_req = '[
  {"paramName":"STAT_DATE","paramComment":"统计日期（YYYY-MM-DD）","nullable":"1","paramType":"1","whereType":"1","paramValue":""},
  {"paramName":"STATION_CODE","paramComment":"站点编码","nullable":"1","paramType":"1","whereType":"1","paramValue":""}
]';
SET @d4_res = '[
  {"fieldName":"STAT_DATE","fieldComment":"统计日期","dataType":"VARCHAR","fieldAliasName":""},
  {"fieldName":"STATION_CODE","fieldComment":"站点编码","dataType":"VARCHAR","fieldAliasName":""},
  {"fieldName":"AVG_LEVEL","fieldComment":"日平均水位","dataType":"VARCHAR","fieldAliasName":""},
  {"fieldName":"P95_LEVEL","fieldComment":"水位第95百分位数","dataType":"VARCHAR","fieldAliasName":""},
  {"fieldName":"MAX_LEVEL","fieldComment":"日最高水位","dataType":"VARCHAR","fieldAliasName":""},
  {"fieldName":"MIN_LEVEL","fieldComment":"日最低水位","dataType":"VARCHAR","fieldAliasName":""}
]';

UPDATE ds_api
SET config_json = JSON_SET(config_json,
        '$.sourceId', 3, '$.filteredTableOptions', CAST(@d4_options AS JSON),
        '$.sqlText', @d4_sql, '$.lastSqlText', @d4_sql,
        '$.reqParams', CAST(@d4_req AS JSON), '$.resParams', CAST(@d4_res AS JSON)),
    req_params = @d4_req, res_params = @d4_res,
    description = '【SQL脚本式，分页】查询水位日报，可按统计日期和站点编码筛选，按日期降序、站点编码和站点 ID 升序分页。'
WHERE id = 10 AND @d4_targets = 2;


SET @d4_sql = 'SELECT station_code, CAST(DATE(obs_date) AS CHAR) AS stat_date, AVG(water_level_m) AS avg_water_level
FROM hydrology.hyd_water_level
WHERE obs_date >= CURDATE() - INTERVAL 29 DAY
  AND obs_date < CURDATE() + INTERVAL 1 DAY
${ AND station_code = :station_code }
GROUP BY station_code, stat_date
ORDER BY station_code, stat_date';
SET @d4_req = '[
  {"paramName":"station_code","paramComment":"站点编码","nullable":"1","paramType":"1","whereType":"1","paramValue":""}
]';
SET @d4_res = '[
  {"fieldName":"station_code","fieldComment":"站点编码","dataType":"varchar","fieldAliasName":""},
  {"fieldName":"stat_date","fieldComment":"统计日期（YYYY-MM-DD）","dataType":"varchar","fieldAliasName":""},
  {"fieldName":"avg_water_level","fieldComment":"日平均水位（米）","dataType":"decimal","fieldAliasName":""}
]';

UPDATE ds_api
SET config_json = JSON_SET(config_json,
        '$.sqlText', @d4_sql, '$.lastSqlText', @d4_sql,
        '$.reqParams', CAST(@d4_req AS JSON), '$.resParams', CAST(@d4_res AS JSON)),
    req_params = @d4_req, res_params = @d4_res,
    description = '【SQL脚本式，列表】按数据库当前日期查询含当天的最近30个自然日，按站点和日期计算日平均水位（米），可按站点编码筛选。'
WHERE id = 11 AND @d4_targets = 2;

SELECT @d4_targets AS matched_apis;
COMMIT;
