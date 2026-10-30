-- ------------------------- info -------------------------
-- @@ver: 1_000_052
-- @@info: 定时任务增加详细日志开关和执行日志相对路径
-- ------------------------- info -------------------------

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(COLUMN_NAME) = 'detail_log_enabled';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job ADD detail_log_enabled tinyint DEFAULT 0 NOT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job.detail_log_enabled IS '是否记录详细日志:0否/1是';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'log_path';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD log_path varchar(255)';
    END IF;
END;

COMMENT ON COLUMN base_job_log.log_path IS '本次执行日志相对路径';
