-- MySQL 5.7+，在 1.0.59 升级完成后手动执行。请在同一连接中运行整个文件。
-- 将 NULL 改成目标月份，例如 '2026-11'。每次只处理一个已成功归档的月份。
-- 时间按数据库会话时区分日，请保持与应用一致。重复执行覆盖对应分组，不累加、不删除日志。
-- 旧日志没有租户信息，归入 ~，不会按用户当前租户推断历史归属。
SET @api_month = NULL;

SET @api_table = (
    SELECT archive_table
    FROM base_log_archive
    WHERE log_type = 'API' AND status = 'SUCCESS'
      AND archive_month = @api_month
      AND @api_month REGEXP '^[0-9]{4}-(0[1-9]|1[0-2])$'
      AND BINARY archive_table = BINARY CONCAT('base_log_api_', REPLACE(@api_month, '-', '_'))
);

SET @api_from = STR_TO_DATE(CONCAT(@api_month, '-01'), '%Y-%m-%d');
SET @api_until = DATE_ADD(@api_from, INTERVAL 1 MONTH);
SET @api_sql = IF(@api_table IS NULL,
    'SELECT ''未执行：请指定已成功归档的月份（YYYY-MM）'' AS message',
    CONCAT(
    'INSERT INTO base_stat_api_daily
        (stat_date, tenant_id, user_id, total_count, success_count, fail_count, total_duration, max_duration)
     SELECT DATE(crt_time), COALESCE(tenant_id, ''~''), COALESCE(crt_user, ''~''), COUNT(*),
            SUM(CASE WHEN ret_status NOT IN (200, 401) THEN 0 ELSE 1 END),
            SUM(CASE WHEN ret_status NOT IN (200, 401) THEN 1 ELSE 0 END),
            COALESCE(SUM(duration), 0), COALESCE(MAX(duration), 0)
     FROM `', @api_table, '`
     WHERE crt_time >= @api_from AND crt_time < @api_until
     GROUP BY DATE(crt_time), COALESCE(tenant_id, ''~''), COALESCE(crt_user, ''~'')
     ON DUPLICATE KEY UPDATE
        total_count = VALUES(total_count), success_count = VALUES(success_count),
        fail_count = VALUES(fail_count), total_duration = VALUES(total_duration),
        max_duration = VALUES(max_duration), upd_time = CURRENT_TIMESTAMP'
    )
);
PREPARE api_daily_backfill FROM @api_sql;
EXECUTE api_daily_backfill;
DEALLOCATE PREPARE api_daily_backfill;

SELECT stat_date, SUM(total_count) AS calls, SUM(fail_count) AS errors
FROM base_stat_api_daily
WHERE @api_table IS NOT NULL AND stat_date >= @api_from AND stat_date < @api_until
GROUP BY stat_date ORDER BY stat_date;
