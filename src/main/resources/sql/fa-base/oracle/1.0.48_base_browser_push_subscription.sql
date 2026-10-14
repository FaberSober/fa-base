-- ------------------------- info -------------------------
-- @@ver: 1_000_048
-- @@info: 增加浏览器 Web Push 订阅表
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'CREATE TABLE base_browser_push_subscription (
  id NUMBER(19) NOT NULL,
  user_id VARCHAR2(32) NOT NULL,
  endpoint_hash CHAR(64) NOT NULL,
  endpoint CLOB NOT NULL,
  p256dh VARCHAR2(128) NOT NULL,
  auth VARCHAR2(64) NOT NULL,
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  CONSTRAINT pk_base_browser_push_sub PRIMARY KEY (id)
)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

BEGIN EXECUTE IMMEDIATE 'CREATE SEQUENCE base_browser_push_sub_seq START WITH 1 INCREMENT BY 1 NOCACHE';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

CREATE OR REPLACE TRIGGER trg_base_browser_push_sub_bi BEFORE INSERT ON base_browser_push_subscription
FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_browser_push_sub_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

BEGIN EXECUTE IMMEDIATE 'CREATE UNIQUE INDEX uk_base_browser_push_sub_hash ON base_browser_push_subscription (endpoint_hash)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

BEGIN EXECUTE IMMEDIATE 'CREATE INDEX idx_base_browser_push_sub_user ON base_browser_push_subscription (user_id)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

COMMENT ON TABLE base_browser_push_subscription IS 'BASE-浏览器推送订阅';
COMMENT ON COLUMN base_browser_push_subscription.id IS 'ID';
COMMENT ON COLUMN base_browser_push_subscription.user_id IS '用户ID';
COMMENT ON COLUMN base_browser_push_subscription.endpoint_hash IS '推送地址SHA-256';
COMMENT ON COLUMN base_browser_push_subscription.endpoint IS '浏览器推送地址';
COMMENT ON COLUMN base_browser_push_subscription.p256dh IS '客户端公钥';
COMMENT ON COLUMN base_browser_push_subscription.auth IS '客户端认证密钥';
COMMENT ON COLUMN base_browser_push_subscription.crt_time IS '创建时间';
COMMENT ON COLUMN base_browser_push_subscription.crt_user IS '创建用户ID';
COMMENT ON COLUMN base_browser_push_subscription.crt_name IS '创建用户';
COMMENT ON COLUMN base_browser_push_subscription.crt_host IS '创建IP';
COMMENT ON COLUMN base_browser_push_subscription.upd_time IS '更新时间';
COMMENT ON COLUMN base_browser_push_subscription.upd_user IS '更新用户ID';
COMMENT ON COLUMN base_browser_push_subscription.upd_name IS '更新用户';
COMMENT ON COLUMN base_browser_push_subscription.upd_host IS '更新IP';
