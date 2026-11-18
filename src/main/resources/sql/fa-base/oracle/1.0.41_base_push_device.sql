-- ------------------------- info -------------------------
-- @@ver: 1_000_041
-- @@info: 增加推送设备绑定表
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'CREATE TABLE base_push_device (
  id NUMBER(19) NOT NULL,
  user_id VARCHAR2(32) NOT NULL,
  provider VARCHAR2(32) NOT NULL,
  client_id VARCHAR2(255) NOT NULL,
  app_id VARCHAR2(128) NOT NULL,
  platform VARCHAR2(32) NOT NULL,
  environment VARCHAR2(16) NOT NULL,
  enabled NUMBER(1) DEFAULT 1 NOT NULL,
  last_seen_time TIMESTAMP,
  invalid_time TIMESTAMP,
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  deleted NUMBER(1) DEFAULT 0 NOT NULL,
  CONSTRAINT pk_base_push_device PRIMARY KEY (id)
)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

BEGIN EXECUTE IMMEDIATE 'CREATE SEQUENCE base_push_device_seq START WITH 1 INCREMENT BY 1 NOCACHE';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

CREATE OR REPLACE TRIGGER trg_base_push_device_bi BEFORE INSERT ON base_push_device
FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_push_device_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

BEGIN EXECUTE IMMEDIATE 'CREATE UNIQUE INDEX uk_base_push_device_binding ON base_push_device (provider, client_id, app_id, environment)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

BEGIN EXECUTE IMMEDIATE 'CREATE INDEX idx_base_push_device_user ON base_push_device (user_id, enabled)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

COMMENT ON TABLE base_push_device IS 'BASE-推送设备';
COMMENT ON COLUMN base_push_device.id IS 'ID';
COMMENT ON COLUMN base_push_device.user_id IS '用户ID';
COMMENT ON COLUMN base_push_device.provider IS '推送服务商';
COMMENT ON COLUMN base_push_device.client_id IS 'Push Client ID';
COMMENT ON COLUMN base_push_device.app_id IS '应用ID';
COMMENT ON COLUMN base_push_device.platform IS '平台';
COMMENT ON COLUMN base_push_device.environment IS '推送环境';
COMMENT ON COLUMN base_push_device.enabled IS '是否启用';
COMMENT ON COLUMN base_push_device.last_seen_time IS '最后上报时间';
COMMENT ON COLUMN base_push_device.invalid_time IS '失效时间';
COMMENT ON COLUMN base_push_device.crt_time IS '创建时间';
COMMENT ON COLUMN base_push_device.crt_user IS '创建用户ID';
COMMENT ON COLUMN base_push_device.crt_name IS '创建用户';
COMMENT ON COLUMN base_push_device.crt_host IS '创建IP';
COMMENT ON COLUMN base_push_device.upd_time IS '更新时间';
COMMENT ON COLUMN base_push_device.upd_user IS '更新用户ID';
COMMENT ON COLUMN base_push_device.upd_name IS '更新用户';
COMMENT ON COLUMN base_push_device.upd_host IS '更新IP';
COMMENT ON COLUMN base_push_device.deleted IS '逻辑删除';
