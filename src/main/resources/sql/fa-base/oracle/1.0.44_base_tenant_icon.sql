-- ------------------------- info -------------------------
-- @@ver: 1_000_044
-- @@info: 租户图标
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE tn_tenant ADD icon VARCHAR2(512)';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -1430 THEN RAISE; END IF;
END;

COMMENT ON COLUMN tn_tenant.icon IS '租户图标文件ID';

