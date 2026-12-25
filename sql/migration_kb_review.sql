-- 旧库升级脚本：给 kb_case 增加审核字段并补充知识库管理员账号
-- 仅用于已经执行过旧版 init.sql 的数据库；新环境直接执行 init.sql + seed_demo.sql 即可，不需要本脚本。
-- 执行一次即可，重复执行会因字段已存在而报错。

USE `workorder_lite`;
SET NAMES utf8mb4;

ALTER TABLE `kb_case`
  ADD COLUMN `status` varchar(20) NOT NULL DEFAULT 'PUBLISHED'
    COMMENT 'PENDING 待审核 / PUBLISHED 已发布 / REJECTED 已驳回 / ARCHIVED 已下架' AFTER `source_ticket_id`,
  ADD COLUMN `reviewed_by` bigint DEFAULT NULL COMMENT '审核人' AFTER `status`,
  ADD COLUMN `reviewed_at` datetime DEFAULT NULL COMMENT '审核时间' AFTER `reviewed_by`,
  ADD COLUMN `review_note` varchar(300) DEFAULT NULL COMMENT '审核备注或驳回/下架原因' AFTER `reviewed_at`,
  ADD KEY `idx_case_status` (`status`);

INSERT IGNORE INTO `sys_user` (`id`, `username`, `password`, `real_name`, `role`, `create_time`) VALUES
(7, 'kbadmin1', '123456', '吴老师（知识库管理员）', 'KB_ADMIN', NOW());

-- 历史案例默认视为已发布，并记录审核人
UPDATE `kb_case` SET `status` = 'PUBLISHED' WHERE `status` IS NULL OR `status` = '';
UPDATE `kb_case` SET `reviewed_by` = 7, `reviewed_at` = NOW() WHERE `status` = 'PUBLISHED' AND `reviewed_at` IS NULL;
