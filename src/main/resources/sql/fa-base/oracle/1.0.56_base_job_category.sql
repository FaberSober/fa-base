-- ------------------------- info -------------------------
-- @@ver: 1_000_056
-- @@info: 定时任务分类
-- ------------------------- info -------------------------

ALTER TABLE base_job ADD category_id NUMBER(10);
COMMENT ON COLUMN base_job.category_id IS '定时任务分类ID';
CREATE INDEX idx_base_job_category ON base_job (category_id);
