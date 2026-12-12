-- ------------------------- info -------------------------
-- @@ver: 1_000_059
-- @@info: Telemetry 用户 API 每日统计与请求日志及月归档租户标识
-- ------------------------- info -------------------------

BEGIN FOR rec IN (
    SELECT t.table_name FROM all_tables t
    WHERE t.owner = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND REGEXP_LIKE(LOWER(t.table_name), '^base_log_api_[0-9]{4}_(0[1-9]|1[0-2])$')
      AND NOT EXISTS (
          SELECT 1 FROM all_tab_columns c
          WHERE c.owner = t.owner AND c.table_name = t.table_name
            AND LOWER(c.column_name) = 'tenant_id'
      )
) LOOP
    EXECUTE IMMEDIATE 'ALTER TABLE "' || rec.table_name || '" ADD tenant_id VARCHAR(32)';
END LOOP;
END;

ALTER TABLE base_log_api ADD tenant_id VARCHAR(32);

CREATE TABLE base_stat_api_daily (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    stat_date DATE NOT NULL,
    tenant_id VARCHAR(32) NOT NULL,
    user_id VARCHAR(32) NOT NULL,
    total_count BIGINT NOT NULL,
    success_count BIGINT NOT NULL,
    fail_count BIGINT NOT NULL,
    total_duration BIGINT NOT NULL,
    max_duration BIGINT NOT NULL,
    crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_api_daily_scope UNIQUE (stat_date, tenant_id, user_id)
);
CREATE INDEX idx_api_daily_user ON base_stat_api_daily (tenant_id, user_id, stat_date);

-- 默认月归档安排在 00:15 昨日统计完成后，保留自定义调度。
UPDATE base_job SET cron = '0 0 1 1 * ?'
WHERE clazz_path = 'com.faber.api.base.admin.jobs.JobLogArchive' AND cron = '0 0 0 1 * ?';

UPDATE base_rbac_menu SET sort = id - 10030000 + 1
WHERE parent_id = 10030000 AND id BETWEEN 10030002 AND 10030005;

SET IDENTITY_INSERT base_rbac_menu ON;
INSERT INTO base_rbac_menu (
  id, parent_id, scope, name, sort, level, icon, status, link_type, link_url,
  crt_time, crt_user, crt_name, crt_host, deleted
)
SELECT 10030007, 10030000, 1, 'API 使用统计', 2, 1, 'mdi:chart-box-outline', 1, 1,
       '/admin/system/telemetry/apiActivity', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', 0
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM base_rbac_menu
  WHERE id = 10030007 OR link_url = '/admin/system/telemetry/apiActivity'
);
SET IDENTITY_INSERT base_rbac_menu OFF;

INSERT INTO base_rbac_role_menu
    (role_id, menu_id, half_checked, crt_time, crt_user, crt_name, crt_host, deleted)
SELECT 1, 10030007, 0, CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', 0
FROM DUAL
WHERE EXISTS (
    SELECT 1 FROM base_rbac_role_menu WHERE role_id = 1 AND deleted = 0
  )
  AND EXISTS (
    SELECT 1 FROM base_rbac_menu WHERE id = 10030007 AND link_url = '/admin/system/telemetry/apiActivity' AND deleted = 0
  )
  AND NOT EXISTS (
    SELECT 1 FROM base_rbac_role_menu
    WHERE role_id = 1 AND menu_id = 10030007 AND deleted = 0
  );

SET IDENTITY_INSERT base_rbac_menu ON;
INSERT INTO base_rbac_menu (
  id, parent_id, scope, name, sort, level, icon, status, link_type, link_url,
  crt_time, crt_user, crt_name, crt_host, deleted
)
SELECT 10030008, 10030007, 1, '重新统计', 1, 9, 'mdi:refresh', 1, 1,
       '/api/base/telemetry/apiActivity/rebuild#POST', CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', 0
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM base_rbac_menu
  WHERE id = 10030008 OR link_url = '/api/base/telemetry/apiActivity/rebuild#POST'
);
SET IDENTITY_INSERT base_rbac_menu OFF;

INSERT INTO base_rbac_role_menu
    (role_id, menu_id, half_checked, crt_time, crt_user, crt_name, crt_host, deleted)
SELECT 1, 10030008, 0, CURRENT_TIMESTAMP, '1', '超级管理员', '127.0.0.1', 0
FROM DUAL
WHERE EXISTS (
    SELECT 1 FROM base_rbac_role_menu WHERE role_id = 1 AND deleted = 0
  )
  AND EXISTS (
    SELECT 1 FROM base_rbac_menu WHERE id = 10030008 AND link_url = '/api/base/telemetry/apiActivity/rebuild#POST' AND deleted = 0
  )
  AND NOT EXISTS (
    SELECT 1 FROM base_rbac_role_menu
    WHERE role_id = 1 AND menu_id = 10030008 AND deleted = 0
  );
