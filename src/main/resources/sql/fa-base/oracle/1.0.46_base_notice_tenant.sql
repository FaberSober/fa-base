-- ------------------------- info -------------------------
-- @@ver: 1_000_046
-- @@info: 系统公告租户隔离，历史公告保留空租户
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_notice ADD tenant_id VARCHAR2(32)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_notice.tenant_id IS '租户ID';

BEGIN EXECUTE IMMEDIATE 'CREATE INDEX idx_base_notice_tenant_id ON base_notice (tenant_id)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

