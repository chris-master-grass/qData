-- MySQL 8 / DM8. Execute in the observation database using the reference owner.
-- Deliberately do not replace existing objects or grant access to any new principal.
CREATE VIEW dq_station_registry AS
SELECT station_code, active_flag FROM station_registry;
CREATE VIEW dq_water_daily AS
SELECT station_code, obs_date AS stat_date, AVG(water_level_m) AS avg_level
FROM water_observation
WHERE station_code IS NOT NULL AND obs_date IS NOT NULL AND water_level_m IS NOT NULL
GROUP BY station_code, obs_date;
