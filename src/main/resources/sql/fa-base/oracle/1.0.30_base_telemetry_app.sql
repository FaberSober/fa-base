-- ------------------------- info -------------------------
-- @@ver: 1_000_030
-- @@info: 增加 Telemetry 应用、客户端异常、业务统计事件和每日聚合统计表及菜单
-- ------------------------- info -------------------------

CREATE TABLE base_telemetry_app (
  id NUMBER(19) NOT NULL,
  app_key VARCHAR2(64) NOT NULL,
  app_code VARCHAR2(64) NOT NULL,
  app_name VARCHAR2(128) NOT NULL,
  client_type VARCHAR2(16) NOT NULL,
  enabled NUMBER(1) DEFAULT 1 NOT NULL,
  remark VARCHAR2(500),
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  deleted NUMBER(1) DEFAULT 0 NOT NULL,
  CONSTRAINT pk_base_telemetry_app PRIMARY KEY (id),
  CONSTRAINT uk_telemetry_app_key UNIQUE (app_key),
  CONSTRAINT uk_telemetry_app_code UNIQUE (app_code)
);

CREATE SEQUENCE base_telemetry_app_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_telemetry_app_bi BEFORE INSERT ON base_telemetry_app FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_telemetry_app_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE OR REPLACE TRIGGER trg_telemetry_app_upd BEFORE UPDATE ON base_telemetry_app FOR EACH ROW BEGIN :NEW.upd_time := CURRENT_TIMESTAMP; END;

CREATE TABLE base_client_error_issue (
  id NUMBER(19) NOT NULL,
  app_id NUMBER(19) NOT NULL,
  client_type VARCHAR2(16) NOT NULL,
  fingerprint VARCHAR2(64) NOT NULL,
  title VARCHAR2(500) NOT NULL,
  error_type VARCHAR2(128) NOT NULL,
  status VARCHAR2(16) DEFAULT 'OPEN' NOT NULL,
  first_seen_time TIMESTAMP NOT NULL,
  last_seen_time TIMESTAMP NOT NULL,
  event_count NUMBER(19) DEFAULT 0 NOT NULL,
  user_count NUMBER(19) DEFAULT 0 NOT NULL,
  latest_release VARCHAR2(128),
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT pk_client_error_issue PRIMARY KEY (id),
  CONSTRAINT uk_cli_err_issue_fp UNIQUE (app_id, client_type, fingerprint)
);

CREATE SEQUENCE base_client_error_issue_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_cli_err_issue_bi BEFORE INSERT ON base_client_error_issue FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_client_error_issue_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE OR REPLACE TRIGGER trg_cli_err_issue_upd BEFORE UPDATE ON base_client_error_issue FOR EACH ROW BEGIN :NEW.update_time := CURRENT_TIMESTAMP; END;

CREATE INDEX idx_cli_err_issue_filter ON base_client_error_issue (app_id, client_type, status, last_seen_time);

CREATE TABLE base_client_error_event (
  id NUMBER(19) NOT NULL,
  app_id NUMBER(19) NOT NULL,
  issue_id NUMBER(19) NOT NULL,
  client_type VARCHAR2(16) NOT NULL,
  environment VARCHAR2(16) NOT NULL,
  release VARCHAR2(128) NOT NULL,
  session_id VARCHAR2(64) NOT NULL,
  user_id VARCHAR2(64),
  tenant_id VARCHAR2(64),
  error_type VARCHAR2(128) NOT NULL,
  message VARCHAR2(2000) NOT NULL,
  stack CLOB,
  breadcrumbs CLOB,
  context CLOB,
  occur_time TIMESTAMP NOT NULL,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  CONSTRAINT pk_client_error_event PRIMARY KEY (id)
);

CREATE SEQUENCE base_client_error_event_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_cli_err_event_bi BEFORE INSERT ON base_client_error_event FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_client_error_event_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE INDEX idx_cli_err_evt_issue_time ON base_client_error_event (issue_id, occur_time);

CREATE INDEX idx_cli_err_evt_filter ON base_client_error_event (app_id, client_type, environment, occur_time);

CREATE INDEX idx_cli_err_evt_user ON base_client_error_event (user_id);

CREATE TABLE base_stat_event (
  id NUMBER(19) NOT NULL,
  app_id NUMBER(19) NOT NULL,
  client_type VARCHAR2(16) NOT NULL,
  environment VARCHAR2(16) NOT NULL,
  release VARCHAR2(128) NOT NULL,
  session_id VARCHAR2(64) NOT NULL,
  user_id VARCHAR2(64),
  tenant_id VARCHAR2(64),
  event_type VARCHAR2(32) NOT NULL,
  event_code VARCHAR2(128) NOT NULL,
  module VARCHAR2(128),
  biz_type VARCHAR2(128),
  biz_id VARCHAR2(128),
  result VARCHAR2(32),
  duration NUMBER(19),
  properties CLOB,
  context CLOB,
  occur_time TIMESTAMP NOT NULL,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  CONSTRAINT pk_base_stat_event PRIMARY KEY (id)
);

CREATE SEQUENCE base_stat_event_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_base_stat_event_bi BEFORE INSERT ON base_stat_event FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_stat_event_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE INDEX idx_stat_evt_filter ON base_stat_event (app_id, client_type, environment, occur_time);

CREATE INDEX idx_stat_evt_code_time ON base_stat_event (event_code, occur_time);

CREATE INDEX idx_stat_evt_user ON base_stat_event (user_id, occur_time);

CREATE TABLE base_stat_daily (
  id NUMBER(19) NOT NULL,
  stat_date DATE NOT NULL,
  app_id NUMBER(19) NOT NULL,
  client_type VARCHAR2(16) NOT NULL,
  environment VARCHAR2(16) NOT NULL,
  event_type VARCHAR2(32) NOT NULL,
  event_code VARCHAR2(128) NOT NULL,
  module VARCHAR2(128),
  pv NUMBER(19) DEFAULT 0 NOT NULL,
  uv NUMBER(19) DEFAULT 0 NOT NULL,
  success_count NUMBER(19) DEFAULT 0 NOT NULL,
  fail_count NUMBER(19) DEFAULT 0 NOT NULL,
  avg_duration BINARY_DOUBLE,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT pk_base_stat_daily PRIMARY KEY (id)
);

CREATE SEQUENCE base_stat_daily_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_base_stat_daily_bi BEFORE INSERT ON base_stat_daily FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_stat_daily_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE OR REPLACE TRIGGER trg_base_stat_daily_upd BEFORE UPDATE ON base_stat_daily FOR EACH ROW BEGIN :NEW.update_time := CURRENT_TIMESTAMP; END;

CREATE INDEX idx_stat_daily_filter ON base_stat_daily (stat_date, app_id, client_type, environment);

CREATE INDEX idx_stat_daily_code ON base_stat_daily (event_code, stat_date);

INSERT INTO base_rbac_menu (id, parent_id, name, sort, "LEVEL", icon, status, link_type, link_url, crt_time, crt_user, crt_name, crt_host, upd_time, upd_user, upd_name, upd_host, deleted)
SELECT 10030000, 12000000, 'Telemetry', 5, 1, 'mdi:chart-line', 1, 1, '/admin/system/telemetry', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', NULL, NULL, NULL, NULL, 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_rbac_menu WHERE id = 10030000 OR link_url = '/admin/system/telemetry');

INSERT INTO base_rbac_menu (id, parent_id, name, sort, "LEVEL", icon, status, link_type, link_url, crt_time, crt_user, crt_name, crt_host, upd_time, upd_user, upd_name, upd_host, deleted)
SELECT 10030001, 10030000, '统计看板', 0, 1, NULL, 1, 1, '/admin/system/telemetry/dashboard', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', NULL, NULL, NULL, NULL, 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_rbac_menu WHERE id = 10030001 OR link_url = '/admin/system/telemetry/dashboard');

INSERT INTO base_rbac_menu (id, parent_id, name, sort, "LEVEL", icon, status, link_type, link_url, crt_time, crt_user, crt_name, crt_host, upd_time, upd_user, upd_name, upd_host, deleted)
SELECT 10030002, 10030000, '异常 Issue', 1, 1, NULL, 1, 1, '/admin/system/telemetry/issue', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', NULL, NULL, NULL, NULL, 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_rbac_menu WHERE id = 10030002 OR link_url = '/admin/system/telemetry/issue');

INSERT INTO base_rbac_menu (id, parent_id, name, sort, "LEVEL", icon, status, link_type, link_url, crt_time, crt_user, crt_name, crt_host, upd_time, upd_user, upd_name, upd_host, deleted)
SELECT 10030003, 10030000, '异常事件', 2, 1, NULL, 1, 1, '/admin/system/telemetry/event', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', NULL, NULL, NULL, NULL, 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_rbac_menu WHERE id = 10030003 OR link_url = '/admin/system/telemetry/event');

INSERT INTO base_rbac_menu (id, parent_id, name, sort, "LEVEL", icon, status, link_type, link_url, crt_time, crt_user, crt_name, crt_host, upd_time, upd_user, upd_name, upd_host, deleted)
SELECT 10030004, 10030000, '业务事件', 3, 1, NULL, 1, 1, '/admin/system/telemetry/stat-event', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', NULL, NULL, NULL, NULL, 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_rbac_menu WHERE id = 10030004 OR link_url = '/admin/system/telemetry/stat-event');

INSERT INTO base_rbac_menu (id, parent_id, name, sort, "LEVEL", icon, status, link_type, link_url, crt_time, crt_user, crt_name, crt_host, upd_time, upd_user, upd_name, upd_host, deleted)
SELECT 10030005, 10030000, '应用管理', 4, 1, NULL, 1, 1, '/admin/system/telemetry/app', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', NULL, NULL, NULL, NULL, 0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_rbac_menu WHERE id = 10030005 OR link_url = '/admin/system/telemetry/app');
