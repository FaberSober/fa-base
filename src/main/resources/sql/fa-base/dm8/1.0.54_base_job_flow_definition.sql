-- ------------------------- info -------------------------
-- @@ver: 1_000_054
-- @@info: 轻量DAG任务流编排完整数据结构
-- ------------------------- info -------------------------

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(COLUMN_NAME) = 'job_type';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job ADD job_type int DEFAULT 0 NOT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job.job_type IS '任务类型:0普通/1流程';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(COLUMN_NAME) = 'flow_definition';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job ADD flow_definition CLOB DEFAULT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job.flow_definition IS '流程定义JSON';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(COLUMN_NAME) = 'current_definition_version_id';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job ADD current_definition_version_id int DEFAULT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job.current_definition_version_id IS '当前流程定义版本ID，普通任务及旧配置可空';

-- 流程节点直接引用注册类，无独立任务配置时 job_id 允许为空。
DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'job_id' AND NULLABLE = 'N';
    IF n > 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log MODIFY job_id int NULL';
    END IF;
END;

COMMENT ON COLUMN base_job_log.job_id IS '独立任务或流程配置ID，类路径节点可为空';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'job_type';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD job_type int DEFAULT 0 NOT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job_log.job_type IS '本轮任务类型:0普通/1流程';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'trigger_source';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD trigger_source int DEFAULT 0 NOT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job_log.trigger_source IS '触发来源:0历史/1手动/2Cron/3流程节点';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'clazz_path';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD clazz_path varchar(255) DEFAULT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job_log.clazz_path IS '执行类路径快照，历史记录可空';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'job_name';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD job_name varchar(255) DEFAULT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job_log.job_name IS '任务名称快照，历史记录可空';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TAB_COLUMNS
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(COLUMN_NAME) = 'definition_version_id';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE base_job_log ADD definition_version_id int DEFAULT NULL';
    END IF;
END;

COMMENT ON COLUMN base_job_log.definition_version_id IS '本轮不可变流程定义版本ID，普通任务为空';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TABLES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_flow_node_run';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE TABLE base_job_flow_node_run (
            id int IDENTITY(1,1) NOT NULL,
            flow_log_id int NOT NULL,
            node_id varchar(100) NOT NULL,
            clazz_path varchar(255) NOT NULL,
            node_name varchar(255) NOT NULL,
            attempt int DEFAULT 1 NOT NULL,
            job_log_id int DEFAULT NULL,
            status int DEFAULT 0 NOT NULL,
            begin_time timestamp(3) DEFAULT NULL,
            end_time timestamp(3) DEFAULT NULL,
            reason CLOB,
            crt_time timestamp(3) DEFAULT CURRENT_TIMESTAMP NOT NULL,
            upd_time timestamp(3) DEFAULT CURRENT_TIMESTAMP NOT NULL,
            PRIMARY KEY (id),
            CONSTRAINT uk_flow_node_attempt UNIQUE (flow_log_id, node_id, attempt),
            CONSTRAINT uk_flow_node_job_log UNIQUE (job_log_id)
        )';
    END IF;
END;

COMMENT ON TABLE base_job_flow_node_run IS 'BASE-流程节点运行记录';
COMMENT ON COLUMN base_job_flow_node_run.id IS '节点运行ID';
COMMENT ON COLUMN base_job_flow_node_run.flow_log_id IS '所属流程执行记录ID';
COMMENT ON COLUMN base_job_flow_node_run.node_id IS '本轮流程内独立节点ID';
COMMENT ON COLUMN base_job_flow_node_run.clazz_path IS '引用的注册任务类路径快照';
COMMENT ON COLUMN base_job_flow_node_run.node_name IS '节点名称快照';
COMMENT ON COLUMN base_job_flow_node_run.attempt IS '尝试序号，首版固定1';
COMMENT ON COLUMN base_job_flow_node_run.job_log_id IS '实际业务执行日志ID，未启动为空';
COMMENT ON COLUMN base_job_flow_node_run.status IS '0等待依赖/10待调度/20启动中/30执行中/40成功/50失败/60阻断/70停止/80未确认';
COMMENT ON COLUMN base_job_flow_node_run.begin_time IS '实际开始时间';
COMMENT ON COLUMN base_job_flow_node_run.end_time IS '真实结束时间，未确认不伪造';
COMMENT ON COLUMN base_job_flow_node_run.reason IS '失败、阻断、停止或未确认原因';
COMMENT ON COLUMN base_job_flow_node_run.crt_time IS '创建时间';
COMMENT ON COLUMN base_job_flow_node_run.upd_time IS '更新时间，由应用维护';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_INDEXES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_flow_node_run' AND LOWER(INDEX_NAME) = 'idx_flow_node_status';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE INDEX idx_flow_node_status ON base_job_flow_node_run (flow_log_id, status)';
    END IF;
END;

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_INDEXES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_flow_node_run' AND LOWER(INDEX_NAME) = 'idx_flow_node_recovery';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE INDEX idx_flow_node_recovery ON base_job_flow_node_run (status, upd_time)';
    END IF;
END;

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_TABLES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_definition_version';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE TABLE base_job_definition_version (
            id int IDENTITY(1,1) NOT NULL,
            job_id int NOT NULL,
            version_no int NOT NULL,
            job_name varchar(255) NOT NULL,
            detail_log_enabled tinyint DEFAULT 0 NOT NULL,
            flow_definition CLOB NOT NULL,
            content_hash char(64) NOT NULL,
            crt_time timestamp(3) DEFAULT CURRENT_TIMESTAMP NOT NULL,
            crt_user varchar(32) DEFAULT NULL,
            crt_name varchar(255) DEFAULT NULL,
            crt_host varchar(255) DEFAULT NULL,
            PRIMARY KEY (id),
            CONSTRAINT uk_job_definition_version UNIQUE (job_id, version_no)
        )';
    END IF;
END;

COMMENT ON TABLE base_job_definition_version IS 'BASE-不可变流程定义历史版本';
COMMENT ON COLUMN base_job_definition_version.id IS '流程定义版本ID';
COMMENT ON COLUMN base_job_definition_version.job_id IS '所属流程任务配置ID';
COMMENT ON COLUMN base_job_definition_version.version_no IS '任务内递增版本号，从1开始';
COMMENT ON COLUMN base_job_definition_version.job_name IS '任务名称快照';
COMMENT ON COLUMN base_job_definition_version.detail_log_enabled IS '详细日志开关快照:0关闭/1开启';
COMMENT ON COLUMN base_job_definition_version.flow_definition IS '不可变流程定义JSON，包含节点位置';
COMMENT ON COLUMN base_job_definition_version.content_hash IS '名称、日志开关及规范化定义的SHA-256，应用计算';
COMMENT ON COLUMN base_job_definition_version.crt_time IS '版本创建时间';
COMMENT ON COLUMN base_job_definition_version.crt_user IS '版本创建用户ID';
COMMENT ON COLUMN base_job_definition_version.crt_name IS '版本创建用户名';
COMMENT ON COLUMN base_job_definition_version.crt_host IS '版本创建来源IP';

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_INDEXES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job' AND LOWER(INDEX_NAME) = 'idx_job_current_definition_version';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE INDEX idx_job_current_definition_version ON base_job (current_definition_version_id)';
    END IF;
END;

DECLARE n INT;
BEGIN
    SELECT COUNT(*) INTO n FROM ALL_INDEXES
    WHERE OWNER = SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA')
      AND LOWER(TABLE_NAME) = 'base_job_log' AND LOWER(INDEX_NAME) = 'idx_job_log_definition_version';
    IF n = 0 THEN
        EXECUTE IMMEDIATE 'CREATE INDEX idx_job_log_definition_version ON base_job_log (definition_version_id)';
    END IF;
END;
