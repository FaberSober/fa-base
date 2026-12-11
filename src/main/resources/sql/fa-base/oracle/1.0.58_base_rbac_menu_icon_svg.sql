-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单 SVG 图标
-- ------------------------- info -------------------------

BEGIN EXECUTE IMMEDIATE 'ALTER TABLE base_rbac_menu ADD icon_svg CLOB'; EXCEPTION WHEN OTHERS THEN IF SQLCODE != -1430 THEN RAISE; END IF; END;
COMMENT ON COLUMN base_rbac_menu.icon_svg IS '自定义 SVG 图标';
