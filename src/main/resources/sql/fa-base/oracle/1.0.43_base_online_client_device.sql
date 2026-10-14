-- ------------------------- info -------------------------
-- @@ver: 1_000_043
-- @@info: 扩展多客户端设备登记
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_user_device ADD client_type VARCHAR2(16)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_user_device.client_type IS '客户端类型';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_log_login ADD client_type VARCHAR2(16)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_log_login.client_type IS '客户端类型';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_log_login ADD device_id VARCHAR2(128)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_log_login.device_id IS '客户端实例ID';

BEGIN EXECUTE IMMEDIATE 'CREATE INDEX idx_base_user_device_client ON base_user_device (user_id, client_type, device_id)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

