-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单图标配置
-- ------------------------- info -------------------------

ALTER TABLE "base_rbac_menu" ADD COLUMN IF NOT EXISTS "icon_config" jsonb;
COMMENT ON COLUMN "base_rbac_menu"."icon_config" IS '网页端菜单图标配置';
