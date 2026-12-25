-- 工单提醒：管理者在“工单监督”里催办，工程师在顶部铃铛里收到提醒
-- 已经执行过 init.sql 的库只需执行本文件；新库请把它追加到 init.sql 之后执行

DROP TABLE IF EXISTS `ticket_reminder`;

CREATE TABLE `ticket_reminder` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ticket_id` bigint NOT NULL COMMENT '被提醒的工单',
  `from_user_id` bigint NOT NULL COMMENT '发起提醒的人（企业管理者）',
  `to_role` varchar(20) NOT NULL DEFAULT 'ENGINEER' COMMENT '接收角色',
  `to_user_id` bigint DEFAULT NULL COMMENT '指定接收人；为空表示该角色下所有人（待接单工单）',
  `content` varchar(200) NOT NULL COMMENT '提醒内容',
  `status` varchar(20) NOT NULL DEFAULT 'UNREAD' COMMENT 'UNREAD / READ',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `read_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_ticket` (`ticket_id`),
  KEY `idx_receiver` (`to_user_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单催办提醒';
