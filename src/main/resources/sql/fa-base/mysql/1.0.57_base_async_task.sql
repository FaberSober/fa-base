-- ------------------------- info -------------------------
-- @@ver: 1_000_057
-- @@info: 通用异步任务表
-- ------------------------- info -------------------------

CREATE TABLE IF NOT EXISTS `base_async_task` (
  `id` varchar(32) NOT NULL COMMENT '任务ID',
  `biz_type` varchar(64) NOT NULL COMMENT '业务类型',
  `biz_id` varchar(64) DEFAULT NULL COMMENT '关联业务ID',
  `task_name` varchar(255) NOT NULL COMMENT '任务名称',
  `file_id` varchar(32) DEFAULT NULL COMMENT '关联文件ID',
  `status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '任务状态:PENDING/RUNNING/SUCCESS/FAILED/CANCELLED',
  `total` int NOT NULL DEFAULT 0 COMMENT '总数量',
  `processed` int NOT NULL DEFAULT 0 COMMENT '已处理数量',
  `success_count` int NOT NULL DEFAULT 0 COMMENT '成功数量',
  `fail_count` int NOT NULL DEFAULT 0 COMMENT '失败数量',
  `params_json` text DEFAULT NULL COMMENT '任务入参JSON',
  `result_json` text DEFAULT NULL COMMENT '结果摘要JSON',
  `error_msg` varchar(1000) DEFAULT NULL COMMENT '失败原因',
  `begin_time` timestamp NULL DEFAULT NULL COMMENT '开始时间',
  `end_time` timestamp NULL DEFAULT NULL COMMENT '结束时间',
  `crt_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `crt_user` varchar(32) NOT NULL COMMENT '创建用户ID',
  `crt_name` varchar(255) NOT NULL COMMENT '创建用户',
  `crt_host` varchar(255) DEFAULT NULL COMMENT '创建IP',
  `upd_time` timestamp NULL DEFAULT NULL COMMENT '更新时间',
  `upd_user` varchar(32) DEFAULT NULL COMMENT '更新用户ID',
  `upd_name` varchar(255) DEFAULT NULL COMMENT '更新用户',
  `upd_host` varchar(255) DEFAULT NULL COMMENT '更新IP',
  PRIMARY KEY (`id`),
  KEY `idx_base_async_task_biz` (`biz_type`, `crt_time`),
  KEY `idx_base_async_task_biz_id` (`biz_type`, `biz_id`),
  KEY `idx_base_async_task_user` (`crt_user`, `crt_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BASE-通用异步任务';
