-- Only for the five reconciled registrations in the local handover, after backup verification.
-- Execute as one batch with abort-on-error. A failed guard disconnects before COMMIT.
CREATE TEMPORARY TABLE handover_guard (ok TINYINT NOT NULL CHECK(ok=1));
START TRANSACTION;
INSERT INTO handover_guard SELECT COUNT(*)=18 FROM qa_release_ledger WHERE state='applied';
INSERT INTO handover_guard SELECT COUNT(*)=5 FROM mc_db WHERE del_flag=0;
INSERT INTO handover_guard SELECT COUNT(*)=5 FROM mc_db b
 JOIN mc_task t ON t.id=b.task_id AND t.datasource_id=b.datasource_id AND t.del_flag=0
 JOIN da_datasource d ON d.id=t.datasource_id AND d.del_flag=0
 WHERE b.del_flag=0 AND d.datasource_type='DM8' AND t.db_type='DM8'
 AND d.ip='127.0.0.1' AND d.port=15236 AND b.schema_name IS NULL
 AND (b.id,t.id,d.id,BINARY b.db_name) IN
 ((1,1,1,'ods'),(2,4,4,'ads'),(3,3,3,'dws'),(4,2,2,'dwd'),(5,5,1,'DWD'));
INSERT INTO handover_guard SELECT COUNT(*)=41 FROM mc_table WHERE del_flag=0;
INSERT INTO handover_guard SELECT COUNT(*)=332 FROM mc_column WHERE del_flag=0;

UPDATE mc_db b JOIN da_datasource d ON d.id=b.datasource_id
SET b.db_type=d.datasource_type,b.ip=d.ip,b.port=d.port,b.datasource_config=d.datasource_config
WHERE b.id BETWEEN 1 AND 5 AND b.del_flag=0 AND d.del_flag=0 AND d.datasource_type='DM8'
 AND NOT (b.db_type<=>d.datasource_type AND b.ip<=>d.ip AND b.port<=>d.port
 AND BINARY b.datasource_config<=>BINARY d.datasource_config);

-- Use the local five-dimension dictionary. Keep past run results and disabled templates intact.
CREATE TEMPORARY TABLE handover_dim (code VARCHAR(32) PRIMARY KEY, dim CHAR(1) NOT NULL)
 CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
INSERT INTO handover_dim VALUES
 ('203','1'),('204','1'),('205','1'),('206','1'),('207','1'),
 ('110','2'),('306','2'),('308','2'),
 ('112','3'),('118','3'),('307','3'),('310','3'),('311','3'),('403','3'),('404','3'),
 ('107','4'),('108','4'),('109','4'),('111','4'),('115','5');
INSERT INTO handover_guard SELECT COUNT(*)=20 AND COUNT(DISTINCT r.code)=20
 FROM att_audit_rule r JOIN handover_dim m ON m.code=r.code
 WHERE r.del_flag=0 AND r.valid_flag=1 AND r.strategy_key IS NOT NULL;
UPDATE att_audit_rule r JOIN handover_dim m ON m.code=r.code SET r.quality_dim=m.dim
 WHERE r.del_flag=0 AND r.valid_flag=1 AND NOT (r.quality_dim<=>m.dim);
UPDATE dpp_quality_task_evaluate e JOIN dpp_quality_task t ON t.id=e.task_id
 JOIN handover_dim m ON m.code=e.rule_code SET e.dimension_type=m.dim
 WHERE t.del_flag=0 AND e.del_flag=0 AND NOT (e.dimension_type<=>m.dim);

-- Task 12 checks uniqueness on the same table as task 8, which owns asset 4's single
-- quality card. Keep task 12 independent instead of assigning two tasks to that card.
UPDATE dpp_quality_task t JOIN dpp_quality_task_obj o ON o.task_id=t.id AND o.del_flag=0
 JOIN da_asset a ON a.id=4 AND a.datasource_id=o.datasource_id AND UPPER(a.table_name)=UPPER(o.table_name)
 JOIN dpp_quality_task owner_task ON owner_task.id=8 AND owner_task.asset_id=a.id AND owner_task.del_flag=0
 LEFT JOIN da_asset missing ON missing.id=t.asset_id
 SET t.asset_id=NULL,t.asset_flag='0'
 WHERE t.id=12 AND t.del_flag=0 AND t.asset_flag='1' AND t.asset_id=35 AND missing.id IS NULL
 AND a.del_flag=0 AND o.datasource_id=1 AND UPPER(o.table_name)='ODS_HYD_WATER_LEVEL';
INSERT INTO handover_guard SELECT COUNT(*)=0 FROM dpp_quality_task t
 LEFT JOIN da_asset a ON a.id=t.asset_id AND a.del_flag=0
 WHERE t.del_flag=0 AND t.asset_flag='1' AND a.id IS NULL;

-- Backfill already listed tables only. Do not change publication, grant or review state.
INSERT INTO da_asset_publication
 (asset_id,category_id,display_name,update_frequency,delivery_status,delivery_form,description,revision,changed_by,changed_at)
 SELECT a.id,c.id,a.table_comment,
 CASE WHEN a.id IN (15,25) THEN 'ON_DEMAND' WHEN a.id BETWEEN 19 AND 23 THEN 'MONTHLY' ELSE 'DAILY' END,
 'ON_REQUEST','TABLE',CONCAT(a.table_comment,'。按项目权限申请表数据，交付前复核字段范围。'),1,0,NOW(6)
 FROM da_asset a JOIN att_asset_cat c ON c.code=a.cat_code AND c.del_flag=0
 JOIN dg_asset_origin o ON o.asset_id=a.id AND o.resolved=1
 LEFT JOIN da_asset_publication p ON p.asset_id=a.id
 WHERE a.id IN (1,3,4,15,16,17,18,19,20,21,22,23,24,25)
 AND a.del_flag=0 AND a.status='2' AND a.type=1 AND a.create_type=2 AND p.asset_id IS NULL;
INSERT INTO handover_guard SELECT COUNT(*)=14 FROM da_asset_publication p
 JOIN da_asset a ON a.id=p.asset_id JOIN att_asset_cat c ON c.id=p.category_id AND c.code=a.cat_code
 WHERE a.del_flag=0 AND a.status='2' AND a.type=1 AND a.create_type=2;
COMMIT;
