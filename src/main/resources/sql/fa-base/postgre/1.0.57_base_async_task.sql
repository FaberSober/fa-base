-- ------------------------- info -------------------------
-- @@ver: 1_000_057
-- @@info: 通用异步任务表
-- ------------------------- info -------------------------

CREATE TABLE IF NOT EXISTS "base_async_task" (
  "id" varchar(32) NOT NULL,
  "biz_type" varchar(64) NOT NULL,
  "biz_id" varchar(64) DEFAULT NULL,
  "task_name" varchar(255) NOT NULL,
  "file_id" varchar(32) DEFAULT NULL,
  "status" varchar(16) NOT NULL DEFAULT 'PENDING',
  "total" integer NOT NULL DEFAULT 0,
  "processed" integer NOT NULL DEFAULT 0,
  "success_count" integer NOT NULL DEFAULT 0,
  "fail_count" integer NOT NULL DEFAULT 0,
  "params_json" text DEFAULT NULL,
  "result_json" text DEFAULT NULL,
  "error_msg" varchar(1000) DEFAULT NULL,
  "begin_time" timestamp NULL DEFAULT NULL,
  "end_time" timestamp NULL DEFAULT NULL,
  "crt_time" timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "crt_user" varchar(32) NOT NULL,
  "crt_name" varchar(255) NOT NULL,
  "crt_host" varchar(255) DEFAULT NULL,
  "upd_time" timestamp NULL DEFAULT NULL,
  "upd_user" varchar(32) DEFAULT NULL,
  "upd_name" varchar(255) DEFAULT NULL,
  "upd_host" varchar(255) DEFAULT NULL,
  PRIMARY KEY ("id")
);
CREATE INDEX IF NOT EXISTS "idx_base_async_task_biz" ON "base_async_task" ("biz_type", "crt_time");
CREATE INDEX IF NOT EXISTS "idx_base_async_task_biz_id" ON "base_async_task" ("biz_type", "biz_id");
CREATE INDEX IF NOT EXISTS "idx_base_async_task_user" ON "base_async_task" ("crt_user", "crt_time");

COMMENT ON TABLE "base_async_task" IS 'BASE-通用异步任务';
COMMENT ON COLUMN "base_async_task"."id" IS '任务ID';
COMMENT ON COLUMN "base_async_task"."biz_type" IS '业务类型';
COMMENT ON COLUMN "base_async_task"."biz_id" IS '关联业务ID';
COMMENT ON COLUMN "base_async_task"."task_name" IS '任务名称';
COMMENT ON COLUMN "base_async_task"."file_id" IS '关联文件ID';
COMMENT ON COLUMN "base_async_task"."status" IS '任务状态:PENDING/RUNNING/SUCCESS/FAILED/CANCELLED';
COMMENT ON COLUMN "base_async_task"."total" IS '总数量';
COMMENT ON COLUMN "base_async_task"."processed" IS '已处理数量';
COMMENT ON COLUMN "base_async_task"."success_count" IS '成功数量';
COMMENT ON COLUMN "base_async_task"."fail_count" IS '失败数量';
COMMENT ON COLUMN "base_async_task"."params_json" IS '任务入参JSON';
COMMENT ON COLUMN "base_async_task"."result_json" IS '结果摘要JSON';
COMMENT ON COLUMN "base_async_task"."error_msg" IS '失败原因';
COMMENT ON COLUMN "base_async_task"."begin_time" IS '开始时间';
COMMENT ON COLUMN "base_async_task"."end_time" IS '结束时间';
