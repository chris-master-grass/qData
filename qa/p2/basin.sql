-- Fixture edition B2.1. All objects live only in a disposable database.
CREATE TABLE station_registry(station_code VARCHAR(16) PRIMARY KEY,station_name VARCHAR(40),district VARCHAR(10),active_flag CHAR(1));
INSERT INTO station_registry VALUES ('A','青溪北闸','甲区','1'),('B','南湾库口','乙区','1'),('C','老桥上游','乙区','0');
CREATE TABLE water_observation(
  station_code VARCHAR(16) NOT NULL, observed_at DATETIME NOT NULL,
  obs_date DATE AS (DATE(observed_at)) STORED, water_level_m DECIMAL(8,3),
  instrument_no VARCHAR(24),quality_flag VARCHAR(12),PRIMARY KEY(station_code,observed_at),
  FOREIGN KEY(station_code) REFERENCES station_registry(station_code));
INSERT INTO water_observation(station_code,observed_at,water_level_m,instrument_no,quality_flag) VALUES
('A','2026-11-30 08:00:00',1.920,'QX-U12','OK'),('B','2026-11-30 08:00:00',7.980,'NW-R03','OK'),
('A','2026-12-01 08:00:00',2.000,'QX-U12','OK'),('A','2026-12-01 18:00:00',4.000,'QX-U12','VERIFIED'),
('B','2026-12-01 08:00:00',8.000,'NW-R03','OK'),('B','2026-12-01 18:00:00',NULL,'NW-R03','MAINTENANCE'),
('A','2026-12-02 08:00:00',3.760,'QX-U12','OK'),('B','2026-12-02 08:00:00',8.030,'NW-R03','OK');
CREATE TABLE att_project(id BIGINT,code VARCHAR(20),valid_flag CHAR(1),del_flag CHAR(1));
CREATE TABLE att_project_user_rel(project_id BIGINT,user_id BIGINT,valid_flag CHAR(1),del_flag CHAR(1));
CREATE TABLE da_datasource_project_rel(project_id BIGINT,project_code VARCHAR(20),datasource_id BIGINT,valid_flag CHAR(1));
CREATE TABLE da_datasource(id BIGINT,valid_flag CHAR(1),del_flag CHAR(1));
INSERT INTO att_project VALUES (71,'BASIN-NORTH','1','0'),(72,'BASIN-SOUTH','1','0');
INSERT INTO att_project_user_rel VALUES(71,301,'1','0'),(72,302,'1','0');
INSERT INTO da_datasource_project_rel VALUES(71,'BASIN-NORTH',12,'1');
ALTER TABLE da_datasource ADD datasource_type VARCHAR(32), ADD datasource_config JSON;
INSERT INTO da_datasource VALUES
(12,'1','0','MySql',JSON_OBJECT('dbname','basin')),
(8,'1','0','MySql',JSON_OBJECT('dbname','WATER_TP')),
(3,'1','0','MySql',JSON_OBJECT('dbname','DWS')),
(7,'1','0','MySql',JSON_OBJECT('dbname','hydrology'));
CREATE TABLE DS_API_LOG(caller_start_date DATETIME,status CHAR(1),caller_size INT,del_flag CHAR(1) DEFAULT '0');
CREATE TABLE DPP_ETL_NODE_INSTANCE(project_id BIGINT,project_code VARCHAR(20),task_type CHAR(1),component_type VARCHAR(4),
    status CHAR(1),end_time DATETIME,del_flag CHAR(1) DEFAULT '0');
CREATE TABLE DPP_ETL_TASK_INSTANCE(project_id BIGINT,project_code VARCHAR(20),task_type CHAR(1),status CHAR(1),end_time DATETIME,del_flag CHAR(1) DEFAULT '0');
INSERT INTO DPP_ETL_TASK_INSTANCE VALUES(71,'BASIN-NORTH','1','7','2026-12-03 00:00:00','0'),
(71,'BASIN-NORTH','1','6','2026-12-03 07:00:00','0'),(71,'BASIN-NORTH','1','7',NULL,'0'),
(71,'BASIN-NORTH','1','7','2026-12-02 23:59:59','0'),(72,'BASIN-SOUTH','1','7','2026-12-03 12:00:00','0');
INSERT INTO DPP_ETL_NODE_INSTANCE VALUES(71,'BASIN-NORTH','1','31','6','2026-12-03 07:00:00','0'),
(72,'BASIN-SOUTH','1','91','7','2026-12-03 08:00:00','0');
CREATE TABLE att_audit_rule(code VARCHAR(16),name VARCHAR(80),strategy_key VARCHAR(60),valid_flag CHAR(1),del_flag CHAR(1));
INSERT INTO att_audit_rule VALUES('118','互斥字段冲突校验',NULL,'0','0'),('206','整记录缺失检查校验',NULL,'0','0'),
('207','条件字段完整性校验',NULL,'0','0'),('307','数值字段逻辑值合法校验',NULL,'0','0');

CREATE TABLE mc_task(id BIGINT PRIMARY KEY);
CREATE TABLE da_asset(id BIGINT PRIMARY KEY,table_id VARCHAR(128),type CHAR(1),datasource_id BIGINT,table_name VARCHAR(50),
 field_count BIGINT,data_count BIGINT,valid_flag CHAR(1) DEFAULT '1',del_flag CHAR(1),update_time DATETIME,
 update_by VARCHAR(40),updater_id BIGINT);
CREATE TABLE da_asset_column(id BIGINT PRIMARY KEY,asset_id BIGINT,column_name VARCHAR(50),
 sensitive_level_id BIGINT,valid_flag CHAR(1),del_flag CHAR(1));
CREATE TABLE dg_desensitize_assetcolumn(asset_id BIGINT,assetcolumn_id BIGINT,data_category_id BIGINT,
 valid_flag CHAR(1),del_flag CHAR(1));
