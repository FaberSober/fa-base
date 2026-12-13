-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单图标配置
-- ------------------------- info -------------------------

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_rbac_menu' AND LOWER(COLUMN_NAME) = 'icon_config';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_rbac_menu ADD icon_config CLOB';
    END IF;
END;

COMMENT ON COLUMN base_rbac_menu.icon_config IS '网页端菜单图标配置';
