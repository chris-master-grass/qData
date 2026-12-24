-- MySQL 8. Run as one session, only after deploying the four executable strategies.
START TRANSACTION;
SELECT COUNT(*), COUNT(DISTINCT code) INTO @p1_found, @p1_distinct
FROM att_audit_rule WHERE del_flag='0' AND valid_flag='0' AND (
      (code='118' AND name='互斥字段冲突校验' AND strategy_key IS NULL) OR
      (code='206' AND name='整记录缺失检查校验' AND strategy_key IS NULL) OR
      (code='207' AND name='条件字段完整性校验' AND strategy_key IS NULL) OR
      (code='307' AND name='数值字段逻辑值合法校验' AND strategy_key IS NULL)) FOR UPDATE;
UPDATE att_audit_rule SET valid_flag='1', strategy_key=CASE code
      WHEN '118' THEN 'MUTUALLY_EXCLUSIVE'
      WHEN '206' THEN 'EMPTY_RECORD'
      WHEN '207' THEN 'CONDITIONAL_REQUIRED'
      WHEN '307' THEN 'ORDERED_NUMBERS' END
WHERE @p1_found=4 AND @p1_distinct=4 AND del_flag='0' AND valid_flag='0' AND (
      (code='118' AND name='互斥字段冲突校验' AND strategy_key IS NULL) OR
      (code='206' AND name='整记录缺失检查校验' AND strategy_key IS NULL) OR
      (code='207' AND name='条件字段完整性校验' AND strategy_key IS NULL) OR
      (code='307' AND name='数值字段逻辑值合法校验' AND strategy_key IS NULL));
SELECT ROW_COUNT() AS changed_rows, @p1_found AS matched_rows;
COMMIT;
