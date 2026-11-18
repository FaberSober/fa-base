-- ------------------------- info -------------------------
-- @@ver: 1_000_052
-- @@info: 定时任务增加详细日志开关和执行日志相对路径
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_job ADD detail_log_enabled NUMBER(1) DEFAULT 0 NOT NULL';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_job.detail_log_enabled IS '是否记录详细日志:0否/1是';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD log_path VARCHAR2(255)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_job_log.log_path IS '本次执行日志相对路径';
