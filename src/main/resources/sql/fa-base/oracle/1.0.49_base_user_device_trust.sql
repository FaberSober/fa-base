-- ------------------------- info -------------------------
-- @@ver: 1_000_049
-- @@info: 为用户设备增加信任状态字段
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_user_device ADD trust_token_hash CHAR(64)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_user_device.trust_token_hash IS '信任令牌哈希';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_user_device ADD trusted_at TIMESTAMP';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_user_device.trusted_at IS '信任建立时间';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_user_device ADD trust_expires_at TIMESTAMP';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_user_device.trust_expires_at IS '信任到期时间';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_user_device ADD trust_revoked_at TIMESTAMP';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_user_device.trust_revoked_at IS '信任撤销时间';

BEGIN EXECUTE IMMEDIATE 'CREATE UNIQUE INDEX uk_base_user_device_trust_hash ON base_user_device (trust_token_hash)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

