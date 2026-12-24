-- MySQL 8. Run as one session, only after deploying the four executable strategies.
START TRANSACTION;
SELECT COUNT(*), COUNT(DISTINCT code) INTO @p1_found, @p1_distinct
FROM att_audit_rule WHERE del_flag='0' AND valid_flag='1' AND (
      (code='308' AND name='数值字段异常值识别' AND strategy_key='MEDIAN_DISTANCE') OR
      (code='112' AND name='主数据引用一致性校验' AND strategy_key='ACTIVE_REFERENCE') OR
      (code='403' AND name='跨表字段值一致性校验' AND strategy_key='DAILY_RECONCILE') OR
      (code='404' AND name='外键有效性校验' AND strategy_key='PARENT_EXISTS')) FOR UPDATE;
UPDATE att_audit_rule SET valid_flag='0', strategy_key=NULL
WHERE @p1_found=4 AND @p1_distinct=4 AND del_flag='0' AND valid_flag='1' AND (
      (code='308' AND name='数值字段异常值识别' AND strategy_key='MEDIAN_DISTANCE') OR
      (code='112' AND name='主数据引用一致性校验' AND strategy_key='ACTIVE_REFERENCE') OR
      (code='403' AND name='跨表字段值一致性校验' AND strategy_key='DAILY_RECONCILE') OR
      (code='404' AND name='外键有效性校验' AND strategy_key='PARENT_EXISTS'));
SELECT ROW_COUNT() AS changed_rows, @p1_found AS matched_rows;
COMMIT;
