-- ------------------------- info -------------------------
-- @@ver: 1_000_058
-- @@info: 网页端菜单图标配置
-- ------------------------- info -------------------------

ALTER TABLE `base_rbac_menu` ADD COLUMN `icon_config` JSON NULL COMMENT '网页端菜单图标配置';
