-- ------------------------- info -------------------------
-- @@ver: 1_000_057
-- @@info: 通用异步任务表
-- ------------------------- info -------------------------

BEGIN
    EXECUTE IMMEDIATE 'CREATE TABLE base_async_task (
  id VARCHAR2(32) NOT NULL,
  biz_type VARCHAR2(64) NOT NULL,
  biz_id VARCHAR2(64),
  task_name VARCHAR2(255) NOT NULL,
  file_id VARCHAR2(32),
  status VARCHAR2(16) DEFAULT ''PENDING'' NOT NULL,
  total NUMBER(10) DEFAULT 0 NOT NULL,
  processed NUMBER(10) DEFAULT 0 NOT NULL,
  success_count NUMBER(10) DEFAULT 0 NOT NULL,
  fail_count NUMBER(10) DEFAULT 0 NOT NULL,
  params_json CLOB,
  result_json CLOB,
  error_msg VARCHAR2(1000),
  begin_time TIMESTAMP,
  end_time TIMESTAMP,
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  PRIMARY KEY (id)
)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;
BEGIN
    EXECUTE IMMEDIATE 'CREATE INDEX idx_base_async_task_biz ON base_async_task (biz_type, crt_time)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;
BEGIN
    EXECUTE IMMEDIATE 'CREATE INDEX idx_base_async_task_biz_id ON base_async_task (biz_type, biz_id)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;
BEGIN
    EXECUTE IMMEDIATE 'CREATE INDEX idx_base_async_task_user ON base_async_task (crt_user, crt_time)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

COMMENT ON TABLE base_async_task IS 'BASE-通用异步任务';
COMMENT ON COLUMN base_async_task.id IS '任务ID';
COMMENT ON COLUMN base_async_task.biz_type IS '业务类型';
COMMENT ON COLUMN base_async_task.biz_id IS '关联业务ID';
COMMENT ON COLUMN base_async_task.task_name IS '任务名称';
COMMENT ON COLUMN base_async_task.file_id IS '关联文件ID';
COMMENT ON COLUMN base_async_task.status IS '任务状态:PENDING/RUNNING/SUCCESS/FAILED/CANCELLED';
COMMENT ON COLUMN base_async_task.total IS '总数量';
COMMENT ON COLUMN base_async_task.processed IS '已处理数量';
COMMENT ON COLUMN base_async_task.success_count IS '成功数量';
COMMENT ON COLUMN base_async_task.fail_count IS '失败数量';
COMMENT ON COLUMN base_async_task.params_json IS '任务入参JSON';
COMMENT ON COLUMN base_async_task.result_json IS '结果摘要JSON';
COMMENT ON COLUMN base_async_task.error_msg IS '失败原因';
COMMENT ON COLUMN base_async_task.begin_time IS '开始时间';
COMMENT ON COLUMN base_async_task.end_time IS '结束时间';
