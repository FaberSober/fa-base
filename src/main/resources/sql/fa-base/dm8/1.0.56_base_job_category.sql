-- ------------------------- info -------------------------
-- @@ver: 1_000_056
-- @@info: 定时任务分类
-- ------------------------- info -------------------------

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(COLUMN_NAME) = 'category_id';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job ADD category_id int NULL';
    END IF;
END;

COMMENT ON COLUMN base_job.category_id IS '定时任务分类ID';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_INDEXES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(INDEX_NAME) = 'idx_base_job_category';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE INDEX idx_base_job_category ON base_job (category_id)';
    END IF;
END;
