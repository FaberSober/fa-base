-- ------------------------- info -------------------------
-- @@ver: 1_000_034
-- @@info: 增加统一工作日与交易日历基础表
-- ------------------------- info -------------------------

CREATE TABLE base_calendar (
  id NUMBER(19) NOT NULL,
  calendar_code VARCHAR2(32) NOT NULL,
  name VARCHAR2(64) NOT NULL,
  calendar_type VARCHAR2(16) NOT NULL,
  market VARCHAR2(16),
  timezone VARCHAR2(64) NOT NULL,
  enabled NUMBER(1) DEFAULT 1 NOT NULL,
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  deleted NUMBER(1) DEFAULT 0 NOT NULL,
  CONSTRAINT pk_base_calendar PRIMARY KEY (id)
);

CREATE SEQUENCE base_calendar_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_base_calendar_bi BEFORE INSERT ON base_calendar FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_calendar_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE UNIQUE INDEX uk_base_calendar_code ON base_calendar (calendar_code);

COMMENT ON TABLE base_calendar IS '统一工作日与交易日历定义';

COMMENT ON COLUMN base_calendar.id IS 'ID';

COMMENT ON COLUMN base_calendar.calendar_code IS '日历编码';

COMMENT ON COLUMN base_calendar.name IS '日历名称';

COMMENT ON COLUMN base_calendar.calendar_type IS '日历类型：OA/交易';

COMMENT ON COLUMN base_calendar.market IS '对应市场';

COMMENT ON COLUMN base_calendar.timezone IS '日期解释时区';

COMMENT ON COLUMN base_calendar.enabled IS '是否启用';

COMMENT ON COLUMN base_calendar.crt_time IS '创建时间';

COMMENT ON COLUMN base_calendar.crt_user IS '创建用户ID';

COMMENT ON COLUMN base_calendar.crt_name IS '创建用户';

COMMENT ON COLUMN base_calendar.crt_host IS '创建IP';

COMMENT ON COLUMN base_calendar.upd_time IS '更新时间';

COMMENT ON COLUMN base_calendar.upd_user IS '更新用户ID';

COMMENT ON COLUMN base_calendar.upd_name IS '更新用户';

COMMENT ON COLUMN base_calendar.upd_host IS '更新IP';

COMMENT ON COLUMN base_calendar.deleted IS '逻辑删除';

CREATE OR REPLACE TRIGGER trg_base_calendar_upd BEFORE UPDATE ON base_calendar FOR EACH ROW BEGIN :NEW.upd_time := CURRENT_TIMESTAMP; END;

CREATE TABLE base_calendar_day (
  id NUMBER(19) NOT NULL,
  calendar_code VARCHAR2(32) NOT NULL,
  calendar_date DATE NOT NULL,
  day_type VARCHAR2(24) NOT NULL,
  is_open NUMBER(1) NOT NULL,
  holiday_name VARCHAR2(128),
  source VARCHAR2(64),
  source_version VARCHAR2(64),
  remark VARCHAR2(512),
  crt_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
  crt_user VARCHAR2(32) NOT NULL,
  crt_name VARCHAR2(255) NOT NULL,
  crt_host VARCHAR2(255),
  upd_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  upd_user VARCHAR2(32),
  upd_name VARCHAR2(255),
  upd_host VARCHAR2(255),
  deleted NUMBER(1) DEFAULT 0 NOT NULL,
  CONSTRAINT pk_base_calendar_day PRIMARY KEY (id)
);

CREATE SEQUENCE base_calendar_day_seq START WITH 1 INCREMENT BY 1 NOCACHE;

CREATE OR REPLACE TRIGGER trg_base_calendar_day_bi BEFORE INSERT ON base_calendar_day FOR EACH ROW WHEN (NEW.id IS NULL) BEGIN SELECT base_calendar_day_seq.NEXTVAL INTO :NEW.id FROM DUAL; END;

CREATE UNIQUE INDEX uk_base_calendar_day_code_date
  ON base_calendar_day (calendar_code, calendar_date);

CREATE INDEX idx_base_calendar_day_lookup
  ON base_calendar_day (calendar_code, calendar_date, is_open);

COMMENT ON TABLE base_calendar_day IS '统一日历单日事实';

COMMENT ON COLUMN base_calendar_day.id IS 'ID';

COMMENT ON COLUMN base_calendar_day.calendar_code IS '日历编码';

COMMENT ON COLUMN base_calendar_day.calendar_date IS '日历日期';

COMMENT ON COLUMN base_calendar_day.day_type IS '日期类型';

COMMENT ON COLUMN base_calendar_day.is_open IS '对所属日历是否开放';

COMMENT ON COLUMN base_calendar_day.holiday_name IS '节假日或特殊日期名称';

COMMENT ON COLUMN base_calendar_day.source IS '数据来源';

COMMENT ON COLUMN base_calendar_day.source_version IS '来源版本或导入批次';

COMMENT ON COLUMN base_calendar_day.remark IS '备注';

COMMENT ON COLUMN base_calendar_day.crt_time IS '创建时间';

COMMENT ON COLUMN base_calendar_day.crt_user IS '创建用户ID';

COMMENT ON COLUMN base_calendar_day.crt_name IS '创建用户';

COMMENT ON COLUMN base_calendar_day.crt_host IS '创建IP';

COMMENT ON COLUMN base_calendar_day.upd_time IS '更新时间';

COMMENT ON COLUMN base_calendar_day.upd_user IS '更新用户ID';

COMMENT ON COLUMN base_calendar_day.upd_name IS '更新用户';

COMMENT ON COLUMN base_calendar_day.upd_host IS '更新IP';

COMMENT ON COLUMN base_calendar_day.deleted IS '逻辑删除';

CREATE OR REPLACE TRIGGER trg_base_calendar_day_upd BEFORE UPDATE ON base_calendar_day FOR EACH ROW BEGIN :NEW.upd_time := CURRENT_TIMESTAMP; END;

INSERT INTO base_calendar
    (calendar_code, name, calendar_type, market, timezone, enabled,
     crt_time, crt_user, crt_name, crt_host, deleted)
SELECT 'CN_OA', '中国 OA 工作日历', 'OA', NULL, 'Asia/Shanghai', 1,
       CURRENT_TIMESTAMP, '1', '系统初始化', '127.0.0.1', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_calendar WHERE calendar_code = 'CN_OA');

INSERT INTO base_calendar
    (calendar_code, name, calendar_type, market, timezone, enabled,
     crt_time, crt_user, crt_name, crt_host, deleted)
SELECT 'CN_A_SHARE', '沪深 A 股交易日历', 'TRADING', 'SHSZ', 'Asia/Shanghai', 1,
       CURRENT_TIMESTAMP, '1', '系统初始化', '127.0.0.1', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_calendar WHERE calendar_code = 'CN_A_SHARE');

INSERT INTO base_calendar
    (calendar_code, name, calendar_type, market, timezone, enabled,
     crt_time, crt_user, crt_name, crt_host, deleted)
SELECT 'HK_STOCK', '港股交易日历', 'TRADING', 'HK', 'Asia/Hong_Kong', 1,
       CURRENT_TIMESTAMP, '1', '系统初始化', '127.0.0.1', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_calendar WHERE calendar_code = 'HK_STOCK');

INSERT INTO base_calendar
    (calendar_code, name, calendar_type, market, timezone, enabled,
     crt_time, crt_user, crt_name, crt_host, deleted)
SELECT 'US_STOCK', '美股交易日历（预留）', 'TRADING', 'US', 'America/New_York', 0,
       CURRENT_TIMESTAMP, '1', '系统初始化', '127.0.0.1', 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM base_calendar WHERE calendar_code = 'US_STOCK');
