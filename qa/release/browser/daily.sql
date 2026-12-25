CREATE TABLE basin.qx_review(site_id VARCHAR(8),obs_day DATE,review_level DECIMAL(6,2),record_status VARCHAR(8));
INSERT INTO basin.qx_review VALUES
('A','2026-12-01',3,'VALID'),('B','2026-12-01',8,'VALID'),('A','2026-12-01',2.95,'ARCHIVE');
CREATE TABLE basin.qx_daily(
 rid INT PRIMARY KEY, station_ref VARCHAR(8), zone_ref VARCHAR(8), obs_text VARCHAR(16),
 depth_m DECIMAL(8,3), gate_state VARCHAR(15), site VARCHAR(8), start_at DATETIME,end_at DATETIME,
 radio_code VARCHAR(20), phone VARCHAR(20), observer VARCHAR(20), note VARCHAR(20), batch_id VARCHAR(20),
 east_m INT,north_m INT,work_state VARCHAR(20),finished VARCHAR(20),min_m DECIMAL(6,2),avg_m DECIMAL(6,2),
 max_m DECIMAL(6,2),flow_m3s INT,station_day DATE,slot_id VARCHAR(5),parent_code VARCHAR(5), measured_m DECIMAL(6,2));
INSERT INTO basin.qx_daily VALUES
(1,'A01','QX','2026-12-01',3.04,'OPEN','A','2026-12-01 08:00','2026-12-01 08:15','Q1',NULL,'周明','正常','D01',418,316,'已完成','08:15',2,3,4,9,'2026-12-01','01','A',3),
(2,'B01','QX','2026-12-01',8.02,'CLOSED','B','2026-12-01 08:00','2026-12-01 08:15',NULL,'025-55160318','刘宁','正常','D02',429,317,'已完成','08:15',7,8,9,10,'2026-12-01','02','B',8),
(3,'A02','QX','2026-12-01',3.12,'OPEN','A','2026-12-01 16:00','2026-12-01 16:15','Q1',NULL,'周明','已复核','D03',418,316,'已完成','16:15',2,3,4,11,'2026-12-01','03','A',3),
(4,'??','Q','2025-02-29',13.321,'FAULT','X','2026-12-01 16:00','2026-12-01 15:50','Q2','025-55160136',NULL,'未知','D03',NULL,NULL,'已完成',NULL,5,3,6,100,'2026-12-01','03','X',8);
INSERT INTO dpp_quality_task(id,task_name,cat_code,status,priority,worker_group,contact_id,strategy,cycle)
VALUES(85,'青溪河道日测综合复核','A01',1,'medium','default','1','PARALLEL','0 15 6 * * ?');
INSERT INTO dpp_quality_task_obj(id,task_id,name,datasource_id,table_name) VALUES(851,85,'青溪日测记录',7,'qx_daily');
ALTER TABLE basin.qx_daily ADD depth_text VARCHAR(9);
UPDATE basin.qx_daily SET depth_text=CASE WHEN rid=4 THEN '13.321' ELSE CAST(CAST(depth_m AS DECIMAL(6,2)) AS CHAR) END;
