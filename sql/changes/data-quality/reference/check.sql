-- Run as the quality reader. Each count must be zero. Missing objects/columns are errors.
SELECT COUNT(*) AS invalid_stations FROM dq_station_registry
 WHERE station_code IS NULL OR active_flag IS NULL OR active_flag NOT IN ('0','1');
SELECT COUNT(*) AS duplicate_stations FROM
 (SELECT station_code FROM dq_station_registry GROUP BY station_code HAVING COUNT(*)>1) repeated_stations;
SELECT COUNT(*) AS invalid_readings FROM dq_water_daily
 WHERE station_code IS NULL OR stat_date IS NULL OR avg_level IS NULL;
SELECT COUNT(*) AS duplicate_readings FROM
 (SELECT station_code,stat_date FROM dq_water_daily GROUP BY station_code,stat_date HAVING COUNT(*)>1) repeated_days;
