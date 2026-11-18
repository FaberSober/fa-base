-- ------------------------- info -------------------------
-- @@ver: 1_000_051
-- @@info: 为短信登录验证码增加消费状态和失败次数
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_sms_code ADD consumed NUMBER(1) DEFAULT 0 NOT NULL';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_sms_code.consumed IS '验证码是否已消费';

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_sms_code ADD failed_attempts NUMBER(10) DEFAULT 0 NOT NULL';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN base_sms_code.failed_attempts IS '验证码失败次数';

