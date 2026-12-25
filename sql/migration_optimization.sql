-- 旧库升级脚本：AI 诊断结果持久化 + 案例审核操作日志
-- 仅用于已经执行过旧版 init.sql 的数据库；新环境直接执行 init.sql + seed_demo.sql 即可，不需要本脚本。
-- 执行一次即可，重复执行会因字段已存在而报错。

USE `workorder_lite`;
SET NAMES utf8mb4;

ALTER TABLE `ticket`
  ADD COLUMN `diagnosis_json` longtext COMMENT '最近一次 AI 辅助诊断结果 JSON（仅工程师可见）' AFTER `ai_summary`;

CREATE TABLE IF NOT EXISTS `kb_case_review_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `case_id` bigint NOT NULL COMMENT '案例 id',
  `action` varchar(20) NOT NULL COMMENT 'PUBLISH 通过/重新发布 / REJECT 驳回 / UNPUBLISH 下架',
  `from_status` varchar(20) DEFAULT NULL COMMENT '操作前状态',
  `to_status` varchar(20) NOT NULL COMMENT '操作后状态',
  `note` varchar(300) DEFAULT NULL COMMENT '审核备注或驳回/下架原因',
  `reviewer_id` bigint DEFAULT NULL COMMENT '审核人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_case_log_case` (`case_id`),
  KEY `idx_case_log_reviewer` (`reviewer_id`),
  CONSTRAINT `fk_case_log_case` FOREIGN KEY (`case_id`) REFERENCES `kb_case` (`id`),
  CONSTRAINT `fk_case_log_reviewer` FOREIGN KEY (`reviewer_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案例审核操作日志';
