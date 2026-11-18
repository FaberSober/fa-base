-- ------------------------- info -------------------------
-- @@ver: 1_000_050
-- @@info: 为短信验证码增加用途隔离
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_sms_code ADD purpose VARCHAR2(20) DEFAULT ''GENERAL'' NOT NULL';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_sms_code.purpose IS '验证码用途';

BEGIN EXECUTE IMMEDIATE 'CREATE INDEX idx_base_sms_code_purpose_time ON base_sms_code (phone, purpose, crt_time)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -955 THEN RAISE; END IF;
END;

