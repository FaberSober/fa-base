-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单图标配置
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_rbac_menu ADD icon_config CLOB'; EXCEPTION WHEN OTHERS THEN IF SQLCODE != -1430 THEN RAISE; END IF; END;
COMMENT ON COLUMN base_rbac_menu.icon_config IS '网页端菜单图标配置';
