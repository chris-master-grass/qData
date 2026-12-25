-- Install in the inspection account's schema. No grants or replacement of existing views.
CREATE VIEW dq_station_registry AS
SELECT station_code, CAST(status AS VARCHAR(16)) AS active_flag FROM WATER_TP.STATION;
CREATE VIEW dq_water_daily AS
SELECT station_code, stat_date, avg_level FROM DWS.DWS_WATER_LEVEL_DAILY_AGG;
