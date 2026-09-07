-- ------------------------- info -------------------------
-- @@ver: 1_000_029
-- @@info: 增加日志归档元数据表、请求日志索引和月度归档定时任务
-- ------------------------- info -------------------------

CREATE TABLE base_log_archive (
  id NUMBER(19) NOT NULL,
  log_type VARCHAR2(32) NOT NULL,
  source_table VARCHAR2(128) NOT NULL,
  archive_table VARCHAR2(128) NOT NULL,
  archive_month VARCHAR2(7) NOT NULL,
  data_start_time TIMESTAMP,
  data_end_time TIMESTAMP,
  row_count NUMBER(19) DEFAULT 0 NOT NULL,
  status VARCHAR2(16) NOT NULL,
  archive_time TIMESTAMP,
  error_message CLOB,
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  CONSTRAINT pk_base_log_archive PRIMARY KEY (id),
  CONSTRAINT uk_log_arch_type_month UNIQUE (log_type, archive_month)
);

CREATE SEQUENCE base_log_archive_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_base_log_arch_bi BEFORE INSERT ON base_log_archive FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_log_archive_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE OR REPLACE TRIGGER trg_base_log_arch_upd BEFORE UPDATE ON base_log_archive FOR EACH ROW BEGIN :NEW.upd_time := CURRENT_TIMESTAMP; END;

CREATE INDEX idx_log_arch_sta_month ON base_log_archive (status, archive_month);

CREATE INDEX idx_base_log_api_crt_time ON base_log_api (crt_time);

CREATE INDEX idx_base_log_api_usr_crt ON base_log_api (crt_user, crt_time);

INSERT INTO base_job (job_name, cron, status, clazz_path, job_desc, crt_time, crt_user, crt_name, crt_host, deleted)
SELECT '按月归档请求日志', '0 0 0 1 * ?', 1, 'com.faber.api.base.admin.jobs.JobLogArchive', '每月归档上一个自然月的请求日志', CURRENT_TIMESTAMP, '1', 'admin', '127.0.0.1', 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_job WHERE clazz_path = 'com.faber.api.base.admin.jobs.JobLogArchive');
