-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单 SVG 图标
-- ------------------------- info -------------------------

ALTER TABLE "base_rbac_menu" ADD COLUMN IF NOT EXISTS "icon_svg" text;
COMMENT ON COLUMN "base_rbac_menu"."icon_svg" IS '自定义 SVG 图标';
