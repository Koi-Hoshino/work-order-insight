-- 前端可视化升级所需的表结构变更（旧库只需执行一次）
-- 新库直接执行 init.sql + seed_demo.sql 即可，无需本脚本

USE workorder_lite;

CREATE TABLE IF NOT EXISTS `ticket_image` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ticket_id` bigint NOT NULL COMMENT '所属工单',
  `file_name` varchar(160) NOT NULL COMMENT '落盘文件名或内置演示图相对路径',
  `original_name` varchar(160) DEFAULT NULL COMMENT '上传时的原始文件名',
  `size_kb` int NOT NULL DEFAULT '0' COMMENT '文件大小 KB',
  `uploader_id` bigint DEFAULT NULL COMMENT '上传人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_image_ticket` (`ticket_id`),
  CONSTRAINT `fk_image_ticket` FOREIGN KEY (`ticket_id`) REFERENCES `ticket` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_image_user` FOREIGN KEY (`uploader_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工单现场照片';
