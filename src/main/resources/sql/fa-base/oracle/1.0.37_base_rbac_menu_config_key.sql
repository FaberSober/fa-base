-- ------------------------- info -------------------------
-- @@ver: 1_000_037
-- @@info: 增加菜单跨环境同步标识并初始化历史菜单
-- ------------------------- info -------------------------

ALTER TABLE base_rbac_menu ADD config_key VARCHAR2(64);

UPDATE base_rbac_menu
SET config_key = 'legacy:' || NVL(TO_CHAR(scope), '1') || ':' || TO_CHAR(id)
WHERE config_key IS NULL OR config_key = '';

ALTER TABLE base_rbac_menu MODIFY (config_key VARCHAR2(64) NOT NULL);

COMMENT ON COLUMN base_rbac_menu.config_key IS '跨环境菜单配置标识';

CREATE UNIQUE INDEX uk_base_rbac_menu_config_key ON base_rbac_menu (config_key);
