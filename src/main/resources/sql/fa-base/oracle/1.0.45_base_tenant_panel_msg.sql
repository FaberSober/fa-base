-- ------------------------- info -------------------------
-- @@ver: 1_000_045
-- @@info: 消息租户归属
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_msg ADD tenant_id VARCHAR2(32)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_msg.tenant_id IS '租户ID';

BEGIN EXECUTE IMMEDIATE 'CREATE INDEX idx_base_msg_to_tenant_read ON base_msg (to_user_id, tenant_id, is_read)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

