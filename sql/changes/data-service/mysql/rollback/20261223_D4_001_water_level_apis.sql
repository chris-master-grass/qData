-- MySQL 8 / qData. Restore the original ODS query and unbounded history.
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
          WHEN 10 THEN 'd4fe598673f650457aae96e14d12adbf68302194c8077b3c4cef1619b471d379'
          WHEN 11 THEN '51ae8aff43e70853fc18b03f5259c10677b9c28c335a8437cdb7254b8d3c4f7f'
        END
FOR UPDATE;

SET @d4_options = '[
  {"tableName":"ODS_HYD_DISCHARGE","tableComment":"水文监测流量时序数据"},
  {"tableName":"ODS_HYD_WATER_LEVEL_FLINK_STREAM","tableComment":"水位时序数据（Flink Stream）"},
  {"tableName":"ODS_STATION","tableComment":"站点基础信息表"},
  {"tableName":"ODS_STATION_ALL","tableComment":"水资源多源站点汇总（追加/重建）"},
  {"tableName":"ODS_WATER_LEVEL","tableComment":"水资源水位原始库"},
  {"tableName":"ODS_WR_STATION","tableComment":"水资源站点基础信息"},
  {"tableName":"ODS_WR_WATER_LEVEL","tableComment":"水资源水位原始明细"},
  {"tableName":"ODS_HYD_WATER_LEVEL","tableComment":"水文监测水位时序数据"}
]';

SET @d4_sql = 'SELECT STATION_CODE, STATION_NAME,RIVER_NAME FROM ods.ODS_STATION;';
SET @d4_req = '[]';
SET @d4_res = '[
  {"fieldId":null,"fieldName":"STATION_CODE","fieldComment":"站点编号","dataType":"VARCHAR","exampleValue":null,"fieldAliasName":"","resParamList":null},
  {"fieldId":null,"fieldName":"STATION_NAME","fieldComment":"站点名称","dataType":"VARCHAR","exampleValue":null,"fieldAliasName":"","resParamList":null},
  {"fieldId":null,"fieldName":"RIVER_NAME","fieldComment":"河流名称","dataType":"VARCHAR","exampleValue":null,"fieldAliasName":"","resParamList":null}
]';

UPDATE ds_api
SET config_json = JSON_SET(config_json,
        '$.sourceId', 1, '$.filteredTableOptions', CAST(@d4_options AS JSON),
        '$.sqlText', @d4_sql, '$.lastSqlText', @d4_sql,
        '$.reqParams', CAST(@d4_req AS JSON), '$.resParams', CAST(@d4_res AS JSON)),
    req_params = @d4_req, res_params = @d4_res,
    description = '【SQL脚本式，分页】按日期/站点筛选日均/日报指标，支持排序与分页，用于日报看板与综合统计。'
WHERE id = 10 AND @d4_targets = 2;


SET @d4_sql = 'SELECT
    station_code,
    DATE(obs_date) AS stat_date,
    AVG(water_level_m) AS avg_water_level
FROM hydrology.hyd_water_level
GROUP BY station_code, DATE(obs_date)
ORDER BY station_code, stat_date';
SET @d4_req = '[]';
SET @d4_res = '[
  {"fieldId":null,"fieldName":"station_code","fieldComment":"站点编码（软关联）","dataType":"varchar","exampleValue":null,"fieldAliasName":"","resParamList":null}
]';

UPDATE ds_api
SET config_json = JSON_SET(config_json,
        '$.sqlText', @d4_sql, '$.lastSqlText', @d4_sql,
        '$.reqParams', CAST(@d4_req AS JSON), '$.resParams', CAST(@d4_res AS JSON)),
    req_params = @d4_req, res_params = @d4_res,
    description = '【SQL脚本式-单表，详情】提供最近一个月的平均流量明细，支持按监测站点快速查询，便于应急调度和月度统计。'
WHERE id = 11 AND @d4_targets = 2;

SELECT @d4_targets AS matched_apis;
COMMIT;
