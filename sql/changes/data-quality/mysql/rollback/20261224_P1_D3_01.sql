-- MySQL 8. Run as one session, only after deploying the four executable strategies.
START TRANSACTION;
SELECT COUNT(*), COUNT(DISTINCT code) INTO @p1_found, @p1_distinct
FROM att_audit_rule WHERE del_flag='0' AND valid_flag='1' AND (
      (code='109' AND name='日期时间格式校验' AND strategy_key='DATE_FORMAT_VALIDATION') OR
      (code='203' AND name='必填字段非空校验' AND strategy_key='REQUIRED_VALIDATION') OR
      (code='204' AND name='非法占位值识别' AND strategy_key='PLACEHOLDER_VALIDATION') OR
      (code='310' AND name='单字段唯一性校验' AND strategy_key='SINGLE_UNIQUENESS_VALIDATION')) FOR UPDATE;
UPDATE att_audit_rule SET valid_flag='0', strategy_key=NULL
WHERE @p1_found=4 AND @p1_distinct=4 AND del_flag='0' AND valid_flag='1' AND (
      (code='109' AND name='日期时间格式校验' AND strategy_key='DATE_FORMAT_VALIDATION') OR
      (code='203' AND name='必填字段非空校验' AND strategy_key='REQUIRED_VALIDATION') OR
      (code='204' AND name='非法占位值识别' AND strategy_key='PLACEHOLDER_VALIDATION') OR
      (code='310' AND name='单字段唯一性校验' AND strategy_key='SINGLE_UNIQUENESS_VALIDATION'));
SELECT ROW_COUNT() AS changed_rows, @p1_found AS matched_rows;
COMMIT;
