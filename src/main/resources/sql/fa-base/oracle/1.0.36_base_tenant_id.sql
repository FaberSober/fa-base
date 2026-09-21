-- ------------------------- info -------------------------
-- @@ver: 1_000_036
-- @@info: 统一 Telemetry 租户ID字段类型，增加租户权限范围和查询索引
-- ------------------------- info -------------------------

ALTER TABLE base_client_error_event MODIFY (tenant_id VARCHAR2(32));

ALTER TABLE base_stat_event MODIFY (tenant_id VARCHAR2(32));

CREATE TABLE tn_tenant_permission (
  id NUMBER(10) NOT NULL,
  tenant_id VARCHAR2(32) NOT NULL,
  menu_id NUMBER(10) NOT NULL,
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  deleted NUMBER(1) DEFAULT 0 NOT NULL,
  CONSTRAINT pk_tn_tenant_permission PRIMARY KEY (id)
);

CREATE SEQUENCE tn_tenant_permission_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_tn_tenant_permission_bi BEFORE INSERT ON tn_tenant_permission FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT tn_tenant_permission_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE OR REPLACE TRIGGER trg_tn_tenant_permission_upd BEFORE UPDATE ON tn_tenant_permission FOR EACH ROW BEGIN :NEW.upd_time := CURRENT_TIMESTAMP; END;

CREATE UNIQUE INDEX uk_tn_tenant_perm_tenant_menu
  ON tn_tenant_permission (tenant_id, menu_id);

CREATE INDEX idx_tn_tenant_perm_menu_id
  ON tn_tenant_permission (menu_id);

COMMENT ON TABLE tn_tenant_permission IS '租户权限范围';

COMMENT ON COLUMN tn_tenant_permission.id IS 'ID';

COMMENT ON COLUMN tn_tenant_permission.tenant_id IS '租户ID';

COMMENT ON COLUMN tn_tenant_permission.menu_id IS '权限ID';

COMMENT ON COLUMN tn_tenant_permission.crt_time IS '创建时间';

COMMENT ON COLUMN tn_tenant_permission.crt_user IS '创建用户ID';

COMMENT ON COLUMN tn_tenant_permission.crt_name IS '创建用户';

COMMENT ON COLUMN tn_tenant_permission.crt_host IS '创建IP';

COMMENT ON COLUMN tn_tenant_permission.upd_time IS '更新时间';

COMMENT ON COLUMN tn_tenant_permission.upd_user IS '更新用户ID';

COMMENT ON COLUMN tn_tenant_permission.upd_name IS '更新用户';

COMMENT ON COLUMN tn_tenant_permission.upd_host IS '更新IP';

COMMENT ON COLUMN tn_tenant_permission.deleted IS '是否删除';

CREATE INDEX idx_base_department_tenant_id ON base_department (tenant_id);

CREATE INDEX idx_base_rbac_role_tenant_id ON base_rbac_role (tenant_id);
