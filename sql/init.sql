/*
SQLyog Community v13.3.0 (64 bit)
MySQL - 8.0.42 : Database - workorder_lite
*********************************************************************
*/

/*!40101 SET NAMES utf8 */;

/*!40101 SET SQL_MODE=''*/;

/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
CREATE DATABASE /*!32312 IF NOT EXISTS*/`workorder_lite` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;

USE `workorder_lite`;

/*Table structure for table `ai_confirm` */

DROP TABLE IF EXISTS `ai_confirm`;

CREATE TABLE `ai_confirm` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ticket_id` bigint NOT NULL,
  `cause_text` varchar(300) NOT NULL COMMENT '被判定的候选原因',
  `verdict` varchar(20) NOT NULL COMMENT 'MATCH/MISMATCH/UNKNOWN',
  `engineer_id` bigint NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ticket` (`ticket_id`),
  CONSTRAINT `fk_confirm_ticket` FOREIGN KEY (`ticket_id`) REFERENCES `ticket` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='人工确认记录';

/*Data for the table `ai_confirm` */

insert  into `ai_confirm`(`id`,`ticket_id`,`cause_text`,`verdict`,`engineer_id`,`create_time`) values 
(5,4,'封切刀温度过高导致膜被烫穿或出现焦痕','MATCH',3,'2026-12-19 16:54:39'),
(6,4,'色标传感器镜面被膜屑、粉尘遮挡导致色标丢失报警','MATCH',3,'2026-12-19 16:54:41'),
(7,4,'薄膜张力设置不当导致膜路松弛或拉伸变形','MISMATCH',3,'2026-12-19 16:54:41'),
(8,5,'热电偶探头松动或积垢导致测温失真','MATCH',3,'2026-12-19 17:07:27'),
(10,5,'输送带跑偏导致封口不牢','MISMATCH',3,'2026-12-19 17:07:47');

/*Table structure for table `ai_log` */

DROP TABLE IF EXISTS `ai_log`;

CREATE TABLE `ai_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ticket_id` bigint DEFAULT NULL COMMENT '关联工单',
  `ai_type` varchar(20) NOT NULL COMMENT 'PARSE 结构化 / DIAGNOSE 诊断',
  `model_name` varchar(50) DEFAULT NULL COMMENT '调用的模型标识',
  `request_text` text COMMENT '请求内容（可脱敏）',
  `response_text` text COMMENT '模型原始返回',
  `cost_ms` int DEFAULT NULL COMMENT '耗时毫秒',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ticket` (`ticket_id`)
) ENGINE=InnoDB AUTO_INCREMENT=90 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 调用日志';

/*Data for the table `ai_log` */

insert  into `ai_log`(`id`,`ticket_id`,`ai_type`,`model_name`,`request_text`,`response_text`,`cost_ms`,`create_time`) values 
(1,3,'PARSE','glm-4-flash','机器不转了，一直在报警，也不知道什么原因，之前还好好的。','```json\n{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"\",\"trigger\":\"\",\"frequency\":\"\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\",\"symptom\",\"trigger\",\"frequency\"],\"questions\":[\"请提供设备型号吗？\",\"报警码是多少？\",\"能描述一下故障症状吗？\",\"是什么触发了报警？\",\"报警频率如何？\"]}\n```',3715,'2026-12-19 13:56:52'),
(2,3,'PARSE','glm-4-flash','机器不转了，一直在报警，也不知道什么原因，之前还好好的。','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"设备停止运转，持续报警\",\"trigger\":\"\",\"frequency\":\"持续报警\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是多少？\",\"控制屏显示什么报警码？\"]}',2808,'2026-12-19 13:59:10'),
(3,1,'PARSE','glm-4-flash','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}',4244,'2026-12-19 14:06:51'),
(4,3,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[5] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"色标传感器镜面被膜屑、粉尘遮挡\",\n      \"evidence\": [1, 2],\n      \"steps\": \"1. 检查色标传感器镜面是否有膜屑、粉尘遮挡；2. 使用无水乙醇和无尘布轻擦镜面；3. 重新穿膜并执行一次定位自检，观察报警是否消除。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"色标传感器灵敏度参数被误改\",\n      \"evidence\": [2],\n      \"steps\": \"1. 检查色标传感器的灵敏度参数设置是否正确；2. 如果发现异常，恢复出厂设置或根据操作手册重新设置。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"走膜路径导向辊位置偏移\",\n      \"evidence\": [2],\n      \"steps\": \"1. 检查走膜路径导向辊的位置是否正确；2. 如果发现偏移，调整导向辊至正确位置。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',9789,'2026-12-19 14:10:10'),
(5,1,'PARSE','glm-4-flash','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}',2923,'2026-12-19 14:16:08'),
(6,1,'PARSE','glm-4-flash','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}',3197,'2026-12-19 15:00:21'),
(7,5,'PARSE','glm-4-flash','立式机封口一直封不牢，用手一撕就开，温度表显示 168 度，换过新膜也一样。','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"封口不牢，封口强度不足，温度表显示 168 度\",\"trigger\":\"更换新膜之后\",\"frequency\":\"\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\",\"frequency\"],\"questions\":[\"设备型号是多少？\",\"控制屏显示什么报警码？\",\"报警是持续出现还是间歇出现？\"]}',3654,'2026-12-19 15:01:26'),
(8,5,'DIAGNOSE','glm-4-flash','[1] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n[2] 来源：《VL-320 立式包装机维护手册》 第22页\n输送带跑偏多由从动辊张紧不均或托辊积料引起。调整时松开从动辊两侧调节螺栓，沿跑偏反方向微量调整，每次调整不超过四分之一圈，运行观察后再继续。\n\n[3] 来源：《包装机械安全操作规范》 第5页\n涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"热电偶探头松动或积垢导致测温失真\",\n      \"evidence\": [1, 3],\n      \"steps\": \"1. 关闭设备电源，确保安全。2. 检查热电偶探头是否松动，如有松动，紧固探头。3. 清理探头上的积垢。4. 重新标定温控表，确保温度准确。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"输送带跑偏导致封口不牢\",\n      \"evidence\": [2],\n      \"steps\": \"1. 关闭设备电源，确保安全。2. 检查输送带是否跑偏。3. 如果跑偏，松开从动辊两侧的调节螺栓。4. 沿跑偏反方向微量调整，每次调整不超过四分之一圈。5. 重新启动设备，观察输送带运行情况。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',9739,'2026-12-19 15:01:35'),
(9,4,'PARSE','glm-4-flash','封切那里开始冒烟了，还有一股焦糊味，工人都不敢靠近，机器还在通电。','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"封切部位冒烟并伴随焦糊味\",\"trigger\":\"机器通电时\",\"frequency\":\"\",\"riskLevel\":\"HIGH\",\"riskReason\":\"原文出现「冒烟」「焦糊味」\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是多少？\",\"现场是否已经断电停机？\"]}',3492,'2026-12-19 15:01:53'),
(10,1,'PARSE','glm-4-flash','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}',2708,'2026-12-19 15:02:15'),
(11,1,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[5] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"色标传感器镜面被膜屑、粉尘遮挡\",\n      \"evidence\": [1, 3],\n      \"steps\": \"1. 停机断电，检查色标传感器镜面是否有膜屑、粉尘遮挡；2. 使用无水乙醇和无尘布轻擦镜面；3. 重新穿膜并执行一次定位自检。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"传感器灵敏度参数被误改\",\n      \"evidence\": [3],\n      \"steps\": \"1. 检查操作记录，确认是否有修改传感器灵敏度参数的操作；2. 如果有，尝试恢复到默认设置；3. 重新穿膜并执行一次定位自检。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"走膜路径导向辊位置偏移\",\n      \"evidence\": [3],\n      \"steps\": \"1. 检查走膜路径导向辊的位置是否正确；2. 如果导向辊位置偏移，尝试调整至正确位置；3. 重新穿膜并执行一次定位自检。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',14112,'2026-12-19 15:02:40'),
(12,5,'PARSE','glm-4-flash','立式机封口一直封不牢，用手一撕就开，温度表显示 168 度，换过新膜也一样。','{\"deviceModel\":\"VL-320\",\"alarmCode\":\"AL-03\",\"symptom\":\"封口不牢，封口强度不足，温度偏高\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[],\"questions\":[]}',9819,'2026-12-19 15:12:29'),
(13,4,'PARSE','glm-4-flash','封切那里开始冒烟了，还有一股焦糊味，工人都不敢靠近，机器还在通电。','{\"deviceModel\":\"PX-450\",\"alarmCode\":\"\",\"symptom\":\"封切部位冒烟并伴随焦糊味\",\"trigger\":\"机器通电时\",\"frequency\":\"\",\"riskLevel\":\"HIGH\",\"riskReason\":\"原文出现「冒烟」「焦糊味」\"}',3074,'2026-12-19 15:13:19'),
(14,3,'PARSE','glm-4-flash','机器不转了，一直在报警，也不知道什么原因，之前还好好的。','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"设备停止运转，持续报警\",\"trigger\":\"\",\"frequency\":\"持续报警\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是多少？\",\"控制屏显示什么报警码？\"]}',2608,'2026-12-19 15:13:48'),
(15,4,'PARSE','glm-4-flash','封切那里开始冒烟了，还有一股焦糊味，工人都不敢靠近，机器还在通电。','{\"deviceModel\":\"PX-450\",\"alarmCode\":\"\",\"symptom\":\"封切部位冒烟并伴随焦糊味\",\"trigger\":\"机器通电时\",\"frequency\":\"\",\"riskLevel\":\"HIGH\",\"riskReason\":\"原文出现「冒烟」「焦糊味」\"}',3199,'2026-12-19 15:14:21'),
(16,1,'PARSE','glm-4-flash','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}',2832,'2026-12-19 15:14:32'),
(17,5,'PARSE','glm-4-flash','立式机封口一直封不牢，用手一撕就开，温度表显示 168 度，换过新膜也一样。','{\"deviceModel\":\"VL-320\",\"alarmCode\":\"AL-03\",\"symptom\":\"封口不牢，封口强度不足，温度偏高\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[],\"questions\":[]}',15281,'2026-12-19 16:01:40'),
(18,4,'PARSE','glm-4-flash','封切那里开始冒烟了，还有一股焦糊味，工人都不敢靠近，机器还在通电。','{\"deviceModel\":\"PX-450\",\"alarmCode\":\"\",\"symptom\":\"封切部位冒烟并伴随焦糊味\",\"trigger\":\"机器通电时\",\"frequency\":\"\",\"riskLevel\":\"HIGH\",\"riskReason\":\"原文出现「冒烟」「焦糊味」\",\"missing\":\"\",\"questions\":\"\"}',2535,'2026-12-19 16:02:05'),
(19,4,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[5] 来源：《包装机械安全操作规范》 第5页\n涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"封切刀温度过高导致膜被烫穿或出现焦痕\",\n      \"evidence\": [1],\n      \"steps\": \"1. 检查封切刀温度是否在正常范围内（150至170摄氏度）。\\n2. 如果温度过高，尝试降低温度设置。\\n3. 观察是否还有冒烟和焦糊味，如果问题解决，则可能是温度过高导致的。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"色标传感器镜面被膜屑、粉尘遮挡导致色标丢失报警\",\n      \"evidence\": [2, 4],\n      \"steps\": \"1. 检查色标传感器镜面是否有膜屑、粉尘等遮挡物。\\n2. 使用无水乙醇和无尘布轻擦镜面。\\n3. 重新穿膜并执行一次定位自检，观察报警是否消除。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"薄膜张力设置不当导致膜路松弛或拉伸变形\",\n      \"evidence\": [3],\n      \"steps\": \"1. 检查薄膜张力是否在正常范围内（0.8至1.2牛）。\\n2. 如果张力过小或过大，尝试调整张力设置。\\n3. 观察封切位置和膜路是否恢复正常。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',14830,'2026-12-19 16:02:38'),
(20,4,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[5] 来源：《包装机械安全操作规范》 第5页\n涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"封切刀温度过高导致膜被烫穿或出现焦痕\",\n      \"evidence\": [1],\n      \"steps\": \"1. 检查封切刀温度是否在正常范围内（150至170摄氏度）。\\n2. 如果温度过高，尝试降低温度设置。\\n3. 观察是否还有冒烟和焦糊味。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"色标传感器镜面被膜屑、粉尘遮挡导致色标丢失报警\",\n      \"evidence\": [2, 4],\n      \"steps\": \"1. 检查色标传感器镜面是否有膜屑、粉尘遮挡。\\n2. 如果有遮挡，使用无水乙醇和无尘布清洁镜面。\\n3. 重新穿膜并执行一次定位自检，观察报警是否消除。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"薄膜张力设置不当导致膜路松弛或拉伸变形\",\n      \"evidence\": [3],\n      \"steps\": \"1. 检查薄膜张力是否在正常范围内（0.8至1.2牛）。\\n2. 如果张力过小或过大，调整张力设置。\\n3. 观察封切位置和膜路是否恢复正常。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',13032,'2026-12-19 16:05:37'),
(21,1,'PARSE','glm-4-flash','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}',2898,'2026-12-19 16:18:39'),
(42,4,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[5] 来源：《包装机械安全操作规范》 第5页\n涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"封切刀温度过高导致膜被烫穿或出现焦痕\",\n      \"evidence\": [1],\n      \"steps\": \"1. 检查封切刀温度是否在正常范围内（150至170摄氏度）。\\n2. 如果温度过高，尝试降低温度设置。\\n3. 观察是否还有冒烟和焦糊味。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"色标传感器镜面被膜屑、粉尘遮挡导致色标丢失报警\",\n      \"evidence\": [2, 4],\n      \"steps\": \"1. 检查色标传感器镜面是否有膜屑、粉尘遮挡。\\n2. 使用无水乙醇和无尘布轻擦镜面。\\n3. 重新穿膜并执行一次定位自检。\\n4. 观察封切位置是否恢复正常。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"薄膜张力设置不当导致膜路松弛或拉伸变形\",\n      \"evidence\": [3],\n      \"steps\": \"1. 检查薄膜张力是否在正常范围内（0.8至1.2牛）。\\n2. 如果张力过小或过大，尝试调整张力设置。\\n3. 观察封切位置和膜路是否恢复正常。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',13404,'2026-12-19 16:52:20'),
(43,5,'DIAGNOSE','glm-4-flash','[1] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n[2] 来源：《VL-320 立式包装机维护手册》 第22页\n输送带跑偏多由从动辊张紧不均或托辊积料引起。调整时松开从动辊两侧调节螺栓，沿跑偏反方向微量调整，每次调整不超过四分之一圈，运行观察后再继续。\n\n[3] 来源：《包装机械安全操作规范》 第5页\n涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"热电偶探头松动或积垢导致测温失真\",\n      \"evidence\": [1, 3],\n      \"steps\": \"1. 关闭设备电源，确保安全。2. 检查热电偶探头是否松动，如有松动，紧固探头。3. 清理探头上的积垢。4. 重新标定温控表，确保温度准确。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"输送带跑偏导致封口不牢\",\n      \"evidence\": [2],\n      \"steps\": \"1. 关闭设备电源，确保安全。2. 检查输送带是否跑偏。3. 如果跑偏，松开从动辊两侧的调节螺栓。4. 沿跑偏反方向微量调整，每次调整不超过四分之一圈。5. 重新启动设备，观察输送带运行情况。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',9906,'2026-12-19 17:04:21'),
(44,5,'DIAGNOSE','glm-4-flash','[1] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n[2] 来源：《VL-320 立式包装机维护手册》 第22页\n输送带跑偏多由从动辊张紧不均或托辊积料引起。调整时松开从动辊两侧调节螺栓，沿跑偏反方向微量调整，每次调整不超过四分之一圈，运行观察后再继续。\n\n[3] 来源：《包装机械安全操作规范》 第5页\n涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"热电偶探头松动或积垢导致测温失真\",\n      \"evidence\": [1, 3],\n      \"steps\": \"1. 关闭设备电源，确保安全。2. 检查热电偶探头是否松动，如有松动，紧固探头。3. 清理探头上的积垢。4. 重新标定温控表，确保温度准确。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"输送带跑偏导致封口不牢\",\n      \"evidence\": [2],\n      \"steps\": \"1. 关闭设备电源，确保安全。2. 检查输送带是否跑偏。3. 如果跑偏，松开从动辊两侧调节螺栓。4. 沿跑偏反方向微量调整，每次调整不超过四分之一圈。5. 重新启动设备，观察输送带运行情况。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',11415,'2026-12-19 17:07:41'),
(45,8,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[5] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"封切刀温度设置不当\",\n      \"evidence\": [1, 5],\n      \"steps\": \"1. 检查封切刀温度是否在150至170摄氏度之间；2. 如果温度超出范围，调整至标准区间；3. 重新启动设备，观察封切效果。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"色标传感器镜面被遮挡\",\n      \"evidence\": [2, 3],\n      \"steps\": \"1. 检查色标传感器镜面是否有膜屑、粉尘遮挡；2. 如果有遮挡，用无水乙醇和无尘布轻擦镜面；3. 重新穿膜并执行一次定位自检。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"薄膜张力设置不当\",\n      \"evidence\": [4],\n      \"steps\": \"1. 检查薄膜张力是否在0.8至1.2牛的范围内；2. 如果张力超出范围，调整张力值；3. 重新启动设备，观察膜路是否松弛或导向辊是否跳动。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',8700,'2026-12-19 18:19:21'),
(46,8,'PARSE','glm-4-flash','上次维修时出现过冒烟，本次调试运行稳定，无异常气味','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"上次维修后出现冒烟，本次运行稳定无异常气味\",\"trigger\":\"上次维修后\",\"frequency\":\"稳定运行\",\"riskLevel\":\"HIGH\",\"riskReason\":\"原文出现「冒烟」\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是多少？\",\"控制屏显示什么报警码？\"]}',2603,'2026-12-19 18:19:25'),
(47,8,'PARSE','glm-4-flash','上次维修时出现过冒烟，本次调试运行稳定，无异常气味','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"无异常气味，无冒烟现象\",\"trigger\":\"上次维修后\",\"frequency\":\"稳定运行\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是多少？\",\"控制屏显示什么报警码？\"]}',2595,'2026-12-19 22:16:16'),
(48,8,'DIAGNOSE','glm-4-flash','[1] 来源：《PX-450 枕式包装机操作手册》 第51页\n封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。\n\n[2] 来源：《PX-450 枕式包装机操作手册》 第32页\n色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。\n\n[3] 来源：《PX-450 枕式包装机操作手册》 第33页\nE204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。\n\n[4] 来源：《PX-450 枕式包装机操作手册》 第45页\n薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。\n\n[5] 来源：《VL-320 立式包装机维护手册》 第18页\n温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。\n\n','```json\n{\n  \"causes\": [\n    {\n      \"cause\": \"封切刀温度设置不当\",\n      \"evidence\": [1, 5],\n      \"steps\": \"1. 检查封切刀温度是否在150至170摄氏度之间；2. 如果温度超出范围，调整至标准区间；3. 重新启动设备，观察封切效果。\",\n      \"confidence\": \"高\"\n    },\n    {\n      \"cause\": \"色标传感器镜面被遮挡\",\n      \"evidence\": [2, 3],\n      \"steps\": \"1. 检查色标传感器镜面是否有膜屑、粉尘遮挡；2. 如果有遮挡，用无水乙醇和无尘布轻擦镜面；3. 重新穿膜并执行一次定位自检。\",\n      \"confidence\": \"中\"\n    },\n    {\n      \"cause\": \"薄膜张力设置不当\",\n      \"evidence\": [4],\n      \"steps\": \"1. 检查薄膜张力是否在0.8至1.2牛的范围内；2. 如果张力超出范围，调整至标准值；3. 观察膜路是否松弛或导向辊是否跳动。\",\n      \"confidence\": \"中\"\n    }\n  ],\n  \"note\": \"\"\n}\n```',7657,'2026-12-19 22:16:38'),
(69,8,'PARSE','glm-4-flash','上次维修时出现过冒烟，本次调试运行稳定，无异常气味','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"无异常气味，无冒烟现象\",\"trigger\":\"上次维修后\",\"frequency\":\"稳定运行\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是什么？\",\"控制屏显示什么报警码？\"]}',3636,'2026-12-20 12:52:58');

/*Table structure for table `kb_case` */

DROP TABLE IF EXISTS `kb_case_review_log`;

DROP TABLE IF EXISTS `kb_case`;

CREATE TABLE `kb_case` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `device_model` varchar(50) NOT NULL,
  `symptom` varchar(300) NOT NULL COMMENT '典型症状',
  `cause` varchar(300) NOT NULL COMMENT '已确认根因',
  `solution` varchar(500) NOT NULL COMMENT '处理措施',
  `source_ticket_id` bigint DEFAULT NULL COMMENT '来源工单，保证可追溯',
  `status` varchar(20) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PENDING 待审核 / PUBLISHED 已发布 / REJECTED 已驳回 / ARCHIVED 已下架',
  `reviewed_by` bigint DEFAULT NULL COMMENT '审核人',
  `reviewed_at` datetime DEFAULT NULL COMMENT '审核时间',
  `review_note` varchar(300) DEFAULT NULL COMMENT '审核备注或驳回/下架原因',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_model` (`device_model`),
  KEY `idx_case_status` (`status`),
  KEY `fk_case_ticket` (`source_ticket_id`),
  CONSTRAINT `fk_case_ticket` FOREIGN KEY (`source_ticket_id`) REFERENCES `ticket` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案例卡表';

/*Data for the table `kb_case` */

/*Table structure for table `kb_case_review_log` */

DROP TABLE IF EXISTS `kb_case_review_log`;

CREATE TABLE `kb_case_review_log` (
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

insert  into `kb_case`(`id`,`device_model`,`symptom`,`cause`,`solution`,`source_ticket_id`,`create_time`) values 
(1,'PX-450','换膜后持续报警 E204，封切位置前移','色标传感器镜面被膜屑遮挡，色标信号丢失','停机断电清洁传感器镜面，重新穿膜并执行定位自检',1,'2026-12-19 12:43:00'),
(2,'VL-320','封口不牢易撕开，温控表显示值高于实际温度','热电偶探头松动，测温失真导致实际温度不足','紧固探头、清理积垢后重新标定温控表',2,'2026-12-19 12:43:00'),
(3,'通用','机器不转了，一直在报警，也不知道什么原因，之前还好好的。','设备触发停机保护，暂未获取报警码与机型，无法定位具体故障点','先向客户确认设备型号以及屏幕报警码；获取信息后按手册排查，在未明确故障前不强行启动设备。',3,'2026-12-19 16:09:09'),
(4,'PX-450','PX-450 封切那里开始冒烟了，还有一股焦糊味，工人都不敢靠近，机器还在通电。','封切刀温度设置过高，加热异常，造成包装膜过热碳化，出现冒烟、焦糊现象。','立即断电，确认无起火风险；调整封切刀温度至标准区间 150–170℃，清理碳化残渣，通电试机，观察是否还有冒烟焦糊情况。',4,'2026-12-19 16:55:55'),
(5,'VL-320','VL-320 报警 AL-03 立式机封口一直封不牢，用手一撕就开，温度表显示 168 度，换过新膜也一样。','封切压力不足，虽然温度显示正常，但压合不到位，导致封口粘合强度不够，封口易撕开。','停机断电，检查封切压轮间隙，调整压合压力，试封测试封口牢固度，确认故障消除。',5,'2026-12-19 17:07:50');

/*Table structure for table `kb_chunk` */

DROP TABLE IF EXISTS `kb_chunk`;

CREATE TABLE `kb_chunk` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `doc_title` varchar(100) NOT NULL COMMENT '来源文档名，如《PX-450 枕式包装机操作手册》',
  `device_model` varchar(50) NOT NULL COMMENT '适用设备型号',
  `page_no` int DEFAULT NULL COMMENT '页码，用于引用定位',
  `content` text NOT NULL COMMENT '片段正文',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_model` (`device_model`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库片段表';

/*Data for the table `kb_chunk` */

insert  into `kb_chunk`(`id`,`doc_title`,`device_model`,`page_no`,`content`,`create_time`) values 
(1,'《PX-450 枕式包装机操作手册》','PX-450',32,'色标传感器安装在走膜路径上方，用于检测包装膜上的定位色标。传感器镜面被膜屑、粉尘遮挡时会出现色标丢失报警，表现为封切位置持续偏移。停机断电后，用无水乙醇和无尘布轻擦镜面，再重新穿膜并执行一次定位自检。','2026-12-19 12:43:00'),
(2,'《PX-450 枕式包装机操作手册》','PX-450',33,'E204 报警含义为色标信号丢失。排查顺序：一、确认膜卷是否更换、色标方向是否正确；二、检查色标传感器镜面是否被遮挡；三、检查传感器灵敏度参数是否被误改；四、检查走膜路径导向辊位置是否偏移。','2026-12-19 12:43:00'),
(3,'《PX-450 枕式包装机操作手册》','PX-450',45,'薄膜张力由放膜轴磁粉离合器控制，张力过小会导致膜路松弛、封切位置后移；张力过大则引起膜拉伸变形和导向辊跳动。更换不同厚度膜卷后必须重新设定张力值，参考范围为 0.8 至 1.2 牛。','2026-12-19 12:43:00'),
(4,'《PX-450 枕式包装机操作手册》','PX-450',51,'封切刀温度由温控表控制，正常封切温度为 150 至 170 摄氏度。温度偏低时封口不牢、易撕开；温度偏高时膜被烫穿或出现焦痕。调整温度前应确认热电偶接线牢固，避免测温值失真导致误调。','2026-12-19 12:43:00'),
(5,'《VL-320 立式包装机维护手册》','VL-320',18,'温控表显示值与实际温度偏差超过 5 摄氏度时，先检查热电偶探头是否松动或积垢。探头未插入到位会导致测温偏低，系统持续加热，存在超温风险。紧固探头并清理积垢后重新标定。','2026-12-19 12:43:00'),
(6,'《VL-320 立式包装机维护手册》','VL-320',22,'输送带跑偏多由从动辊张紧不均或托辊积料引起。调整时松开从动辊两侧调节螺栓，沿跑偏反方向微量调整，每次调整不超过四分之一圈，运行观察后再继续。','2026-12-19 12:43:00'),
(7,'《包装机械安全操作规范》','通用',5,'涉及漏电、冒烟、焦糊味、防护门失效、高温部件裸露、旋转部件防护缺失等情形，一律判定为高风险。禁止继续带电拆检或绕过安全防护装置运行，应立即停机、隔离危险区域并联系具备资质的维修人员处置。','2026-12-19 12:43:00');

/*Table structure for table `sys_user` */

DROP TABLE IF EXISTS `sys_user`;

CREATE TABLE `sys_user` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(50) NOT NULL COMMENT '登录账号',
  `password` varchar(100) NOT NULL COMMENT '密码（教学版明文，生产应加密）',
  `real_name` varchar(50) NOT NULL COMMENT '真实姓名',
  `role` varchar(20) NOT NULL COMMENT 'CUSTOMER 报修客户 / ENGINEER 售后工程师 / DISPATCHER 派单员 / KB_ADMIN 知识库管理员 / MANAGER 企业管理者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `username` (`username`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

/*Data for the table `sys_user` */

insert  into `sys_user`(`id`,`username`,`password`,`real_name`,`role`,`create_time`) values 
(1,'customer1','123456','王强（客户）','CUSTOMER','2026-12-19 12:43:00'),
(2,'customer2','123456','李敏（客户）','CUSTOMER','2026-12-19 12:43:00'),
(3,'engineer1','123456','张工（工程师）','ENGINEER','2026-12-19 12:43:00'),
(4,'engineer2','123456','刘工（工程师）','ENGINEER','2026-12-19 12:43:00');

/*Table structure for table `ticket` */

DROP TABLE IF EXISTS `ticket`;

CREATE TABLE `ticket` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ticket_no` varchar(30) NOT NULL COMMENT '工单号，如 WO20261219001',
  `customer_id` bigint NOT NULL COMMENT '报修客户 id',
  `engineer_id` bigint DEFAULT NULL COMMENT '受理工程师 id，未接单为空',
  `device_model` varchar(50) DEFAULT NULL COMMENT '设备型号，AI 抽取得到',
  `alarm_code` varchar(30) DEFAULT NULL COMMENT '报警码，如 E204',
  `raw_desc` text NOT NULL COMMENT '客户原始描述，不做任何改写',
  `ai_summary` text COMMENT 'AI 结构化摘要 JSON',
  `diagnosis_json` longtext COMMENT '最近一次 AI 辅助诊断结果 JSON（仅工程师可见）',
  `risk_level` varchar(10) NOT NULL DEFAULT 'LOW' COMMENT 'LOW / HIGH',
  `risk_reason` varchar(200) DEFAULT NULL COMMENT '风险判定依据',
  `status` varchar(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PROCESSING/CLOSED',
  `root_cause` varchar(500) DEFAULT NULL COMMENT '工程师确认的根因',
  `solution` varchar(500) DEFAULT NULL COMMENT '工程师填写的处理措施',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `claim_time` datetime DEFAULT NULL COMMENT '接单时间',
  `close_time` datetime DEFAULT NULL COMMENT '关单时间',
  `risk_verified` tinyint NOT NULL DEFAULT '0',
  `risk_verify_note` varchar(200) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `ticket_no` (`ticket_no`),
  KEY `idx_status` (`status`),
  KEY `idx_engineer` (`engineer_id`),
  KEY `fk_ticket_customer` (`customer_id`),
  CONSTRAINT `fk_ticket_customer` FOREIGN KEY (`customer_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=69 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='故障工单表';

/*Data for the table `ticket` */

insert  into `ticket`(`id`,`ticket_no`,`customer_id`,`engineer_id`,`device_model`,`alarm_code`,`raw_desc`,`ai_summary`,`risk_level`,`risk_reason`,`status`,`root_cause`,`solution`,`create_time`,`claim_time`,`close_time`,`risk_verified`,`risk_verify_note`) values 
(1,'WO20261210001',1,3,NULL,'E204','包装机换完膜以后一直报警，封切位置往前跑，控制屏显示 E204，机器已经停了，没有闻到焦糊味。','{\"deviceModel\":\"\",\"alarmCode\":\"E204\",\"symptom\":\"封切位置跑偏，持续报警\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\"],\"questions\":[\"设备型号是多少？\"]}','LOW','','CLOSED','色标传感器镜面被膜屑遮挡，导致色标信号丢失','停机断电后清洁传感器镜面，重新穿膜并执行定位自检，试机封切位置恢复正常','2026-12-10 09:12:00','2026-12-10 09:40:00','2026-12-10 14:20:00',0,NULL),
(2,'WO20261212002',2,4,'VL-320',NULL,'立式机封口一直封不牢，用手一撕就开，温度表显示 168 度，感觉实际没那么热。',NULL,'LOW',NULL,'CLOSED','热电偶探头松动导致测温值偏高，实际封切温度不足','紧固热电偶探头并清理积垢，重新标定温控表，封口强度恢复正常','2026-12-12 10:05:00','2026-12-12 10:30:00','2026-12-12 16:00:00',0,NULL),
(3,'WO20261219003',2,3,NULL,NULL,'机器不转了，一直在报警，也不知道什么原因，之前还好好的。','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"设备停止运转，持续报警\",\"trigger\":\"\",\"frequency\":\"持续报警\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是多少？\",\"控制屏显示什么报警码？\"]}','LOW','','CLOSED','设备触发停机保护，暂未获取报警码与机型，无法定位具体故障点','先向客户确认设备型号以及屏幕报警码；获取信息后按手册排查，在未明确故障前不强行启动设备。','2026-12-19 12:43:00','2026-12-19 14:09:56','2026-12-19 16:09:09',0,NULL),
(4,'WO202612190004',1,3,'PX-450',NULL,'封切那里开始冒烟了，还有一股焦糊味，工人都不敢靠近，机器还在通电。','{\"deviceModel\":\"PX-450\",\"alarmCode\":\"\",\"symptom\":\"封切部位冒烟并伴随焦糊味\",\"trigger\":\"机器通电时\",\"frequency\":\"\",\"riskLevel\":\"HIGH\",\"riskReason\":\"原文出现「冒烟」「焦糊味」\",\"missing\":\"\",\"questions\":\"\"}','HIGH','规则命中高风险关键词：冒烟','CLOSED','封切刀温度设置过高，加热异常，造成包装膜过热碳化，出现冒烟、焦糊现象。','立即断电，确认无起火风险；调整封切刀温度至标准区间 150–170℃，清理碳化残渣，通电试机，观察是否还有冒烟焦糊情况。','2026-12-19 14:45:36','2026-12-19 16:52:04','2026-12-19 16:55:55',0,NULL),
(5,'WO202612190005',2,3,'VL-320','AL-03','立式机封口一直封不牢，用手一撕就开，温度表显示 168 度，换过新膜也一样。','{\"deviceModel\":\"VL-320\",\"alarmCode\":\"AL-03\",\"symptom\":\"封口不牢，封口强度不足，温度偏高\",\"trigger\":\"更换包装膜之后\",\"frequency\":\"持续\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[],\"questions\":[]}','LOW','','CLOSED','封切压力不足，虽然温度显示正常，但压合不到位，导致封口粘合强度不够，封口易撕开。','停机断电，检查封切压轮间隙，调整压合压力，试封测试封口牢固度，确认故障消除。','2026-12-19 14:45:36','2026-12-19 15:01:39','2026-12-19 17:07:50',0,NULL),
(8,'WO20261219160041',1,NULL,NULL,NULL,'上次维修时出现过冒烟，本次调试运行稳定，无异常气味','{\"deviceModel\":\"\",\"alarmCode\":\"\",\"symptom\":\"无异常气味，无冒烟现象\",\"trigger\":\"上次维修后\",\"frequency\":\"稳定运行\",\"riskLevel\":\"LOW\",\"riskReason\":\"\",\"missing\":[\"deviceModel\",\"alarmCode\"],\"questions\":[\"设备型号是什么？\",\"控制屏显示什么报警码？\"]}','HIGH','规则命中高风险关键词：冒烟','PENDING',NULL,NULL,'2026-12-19 16:00:41',NULL,NULL,0,NULL);

/*Table structure for table `ticket_image` */

DROP TABLE IF EXISTS `ticket_image`;

CREATE TABLE `ticket_image` (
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

/*Table structure for table `ticket_reminder` */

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工单催办提醒';

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;
