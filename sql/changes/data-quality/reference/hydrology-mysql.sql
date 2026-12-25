-- Install in the hydrology inspection schema, with the existing data reader as invoker.
CREATE SQL SECURITY INVOKER VIEW dq_station_registry AS
SELECT station_code, CAST(status AS CHAR) AS active_flag FROM hydrology.hyd_station;
CREATE SQL SECURITY INVOKER VIEW dq_water_daily AS
SELECT station_code, obs_date AS stat_date, AVG(water_level_m) AS avg_level
FROM hydrology.hyd_water_level
WHERE station_code IS NOT NULL AND obs_date IS NOT NULL AND water_level_m IS NOT NULL
GROUP BY station_code, obs_date;
