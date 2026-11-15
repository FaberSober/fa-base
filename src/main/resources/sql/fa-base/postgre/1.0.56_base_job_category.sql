-- ------------------------- info -------------------------
-- @@ver: 1_000_056
-- @@info: 定时任务分类
-- ------------------------- info -------------------------

ALTER TABLE "base_job" ADD COLUMN IF NOT EXISTS "category_id" integer;
COMMENT ON COLUMN "base_job"."category_id" IS '定时任务分类ID';
CREATE INDEX IF NOT EXISTS "idx_base_job_category" ON "base_job" ("category_id");
