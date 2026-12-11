-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单 SVG 图标
-- ------------------------- info -------------------------

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_rbac_menu' AND LOWER(COLUMN_NAME) = 'icon_svg';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_rbac_menu ADD icon_svg CLOB';
    END IF;
END;

COMMENT ON COLUMN base_rbac_menu.icon_svg IS '自定义 SVG 图标';
