-- ------------------------- info -------------------------
-- @@ver: 1_000_056
-- @@info: 定时任务分类
-- ------------------------- info -------------------------

ALTER TABLE `base_job` ADD COLUMN `category_id` int NULL COMMENT '定时任务分类ID';
CREATE INDEX `idx_base_job_category` ON `base_job` (`category_id`);
