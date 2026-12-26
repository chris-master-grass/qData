ALTER TABLE mc_table
  ADD COLUMN last_collected_at DATETIME(6) NULL COMMENT '最近成功核验时间',
  ADD COLUMN header_pending TINYINT NOT NULL DEFAULT 0 COMMENT '仅采集表头，待核对字段';
CREATE TABLE mc_table_header_event (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  table_id BIGINT NOT NULL, task_id BIGINT NOT NULL, instance_id BIGINT NOT NULL,
  old_kind VARCHAR(8), new_kind VARCHAR(8),
  old_comment LONGTEXT, new_comment LONGTEXT,
  recorded_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  UNIQUE KEY uq_header_instance(table_id,instance_id)
);
