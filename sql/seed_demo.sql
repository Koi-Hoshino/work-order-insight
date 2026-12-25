-- 工单智诊演示数据补充脚本
-- 用法：先执行 sql/init.sql 建表与基础数据，再执行本脚本。
-- 本脚本只补充演示用的历史工单、案例与手册片段，可重复执行（INSERT IGNORE）。

USE `workorder_lite`;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 0. 补充派单员与企业管理者账号（客户、工程师账号在 init.sql 中）
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `sys_user` (`id`, `username`, `password`, `real_name`, `role`, `create_time`) VALUES
(5, 'dispatcher1', '123456', '陈调度（派单员）', 'DISPATCHER', NOW()),
(6, 'manager1', '123456', '周经理（企业管理者）', 'MANAGER', NOW()),
(7, 'kbadmin1', '123456', '吴老师（知识库管理员）', 'KB_ADMIN', NOW());

-- ---------------------------------------------------------------------------
-- 1. 补充手册片段（PX-600 / 封切压力 / 常见报警码）
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `kb_chunk` (`id`, `doc_title`, `device_model`, `page_no`, `content`, `create_time`) VALUES
(101, '《PX-450 枕式包装机操作手册》', 'PX-450', 36, '封切压力由压轮间隙决定，正常间隙为 0.5 至 0.8 毫米。封口不牢、易撕开时，先确认温度在 150 至 170 摄氏度，再停机断电检查压轮间隙与压合压力，调整后试封三包确认封口强度。', NOW()),
(102, '《PX-450 枕式包装机操作手册》', 'PX-450', 58, '每班结束后应清理封切刀表面的膜屑和碳化残留，检查色标传感器镜面是否被粉尘遮挡。长期不清洁会导致色标信号丢失和封切位置偏移。', NOW()),
(103, '《VL-320 立式包装机维护手册》', 'VL-320', 24, 'AL-03 表示封口加热异常。排查顺序：一、检查封切刀加热管是否断路；二、检查温控表输出与热电偶读数是否一致；三、检查封口电磁阀与压力是否正常。涉及电控柜检查时必须停机断电并由具备资质的电工操作。', NOW()),
(104, '《VL-320 立式包装机维护手册》', 'VL-320', 27, '封口不牢且温度显示正常时，多由封切压力不足或压轮间隙过大引起。停机断电后检查压轮间隙，调整压合压力并试封确认。', NOW()),
(105, '《PX-600 高速枕式包装机操作手册》', 'PX-600', 41, 'E305 表示切刀卡料或切刀未回到位。先停机断电，清理切刀导向块和刀座内的积料，检查复位弹簧与切刀复位传感器是否正常，确认无卡滞后点动测试。', NOW()),
(106, '《PX-600 高速枕式包装机操作手册》', 'PX-600', 44, 'E108 表示输送带跑偏。多由从动辊张紧不均或托辊积料引起，调整时松开从动辊两侧调节螺栓，沿跑偏反方向微量调整，每次不超过四分之一圈，运行观察后再继续。', NOW()),
(107, '《PX-600 高速枕式包装机操作手册》', 'PX-600', 47, 'E401 表示膜卷余量检测异常。检查膜卷检测传感器表面是否被粉尘遮挡、安装位置是否偏移，清洁后复位并重新上卷。', NOW()),
(108, '《PX-600 高速枕式包装机操作手册》', 'PX-600', 52, 'E210 表示封切温度异常。先确认温控表设定值与热电偶实测值是否一致；偏差超过 5 摄氏度时检查热电偶探头是否松动、积垢或接线松动，必要时更换探头并重新标定。', NOW()),
(109, '《包装机械安全操作规范》', '通用', 6, '设备出现漏电、冒烟、焦糊味、防护门失效、高温部件裸露或人员受伤时，应立即停机断电、隔离危险区域并联系具备资质的维修人员。在工程师现场核实前，不得向客户提供带电拆检或绕过防护装置的操作步骤。', NOW()),
(110, '《包装机械安全操作规范》', '通用', 8, '处理切刀、压轮、输送带等旋转或挤压部件前必须执行停机断电挂牌上锁。重新启动前应确认防护门复位、工具已取出、人员已撤离危险区域。', NOW());

-- ---------------------------------------------------------------------------
-- 2. 历史工单（近 12 天，覆盖三种型号、多个报警码与三种状态）
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `ticket`
(`id`, `ticket_no`, `customer_id`, `engineer_id`, `device_model`, `alarm_code`, `raw_desc`, `ai_summary`, `risk_level`, `risk_reason`, `status`, `root_cause`, `solution`, `create_time`, `claim_time`, `close_time`, `risk_verified`, `risk_verify_note`) VALUES
(101, 'WO20261215001', 1, 3, 'PX-450', 'E204', 'PX-450 换完膜以后一直报警 E204，封切位置往前跑，封口也不牢。', NULL, 'LOW', '', 'CLOSED', '色标传感器镜面被膜屑遮挡，色标信号丢失', '停机断电清洁传感器镜面，重新穿膜并执行定位自检', DATE_SUB(NOW(), INTERVAL 12 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 12 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 12 DAY), INTERVAL 5 HOUR), 0, NULL),
(102, 'WO20261215002', 2, 4, 'VL-320', 'AL-03', 'VL-320 开机报警 AL-03，封口不加热，温度表显示 168 度。', NULL, 'LOW', '', 'CLOSED', '热电偶探头松动导致测温失真，加热控制异常', '紧固热电偶探头并清理积垢，重新标定温控表', DATE_SUB(NOW(), INTERVAL 11 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 11 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 11 DAY), INTERVAL 7 HOUR), 0, NULL),
(103, 'WO20261215003', 1, 3, 'PX-450', 'E204', '膜跑偏报警 E204，换了新膜还是一样，传感器镜片有点脏。', NULL, 'LOW', '', 'CLOSED', '色标传感器镜面污染，色标信号丢失', '用无水乙醇和无尘布清洁镜面，重新穿膜并定位自检', DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 10 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 10 DAY), INTERVAL 4 HOUR), 0, NULL),
(104, 'WO20261215004', 2, 4, 'PX-600', 'E305', 'PX-600 切刀卡住，报警 E305，有异响，不敢继续用。', NULL, 'LOW', '', 'CLOSED', '切刀导向块积料卡滞，切刀未回到位', '停机断电清理切刀导向块积料，检查复位弹簧并点动测试', DATE_SUB(NOW(), INTERVAL 9 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 9 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 9 DAY), INTERVAL 9 HOUR), 0, NULL),
(105, 'WO20261215005', 1, 3, 'VL-320', 'AL-03', '立式机封口不牢，一撕就开，温度调到 160 也没用。', NULL, 'LOW', '', 'CLOSED', '封切压力不足，压轮间隙偏大', '停机断电调整封切压轮间隙与压合压力，试封确认', DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 8 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 8 DAY), INTERVAL 5 HOUR), 0, NULL),
(106, 'WO20261215006', 2, 4, 'PX-450', 'E204', 'PX-450 报警 E204，封切位置偏移，伴随轻微异响。', NULL, 'LOW', '', 'CLOSED', '走膜导向辊位置偏移，膜路不稳', '校正走膜导向辊位置并重新穿膜', DATE_SUB(NOW(), INTERVAL 7 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 7 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 7 DAY), INTERVAL 6 HOUR), 0, NULL),
(107, 'WO20261215007', 1, 3, 'PX-600', 'E108', 'PX-600 输送带跑偏，膜总是往左边挤。', NULL, 'LOW', '', 'CLOSED', '从动辊张紧不均导致输送带跑偏', '按跑偏反方向微量调整从动辊调节螺栓', DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 4 HOUR), 0, NULL),
(108, 'WO20261215008', 2, 4, 'VL-320', 'AL-12', 'VL-320 温度上不去，显示 150 但实际不热。', NULL, 'LOW', '', 'CLOSED', '热电偶探头未插入到位，测温偏低', '重新插入并紧固热电偶，清理积垢后重新标定温控表', DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 5 HOUR), 0, NULL),
(109, 'WO20261215009', 1, 3, 'PX-450', 'E204', '换膜后封切位置前移，报警 E204，已停机。', NULL, 'LOW', '', 'CLOSED', '更换不同厚度膜卷后薄膜张力设置不当', '按膜厚重新设定张力值 0.8 至 1.2 牛，重新穿膜', DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 3 HOUR), 0, NULL),
(110, 'WO20261215010', 2, 4, 'PX-600', 'E305', '切刀卡住，屏幕显示 E305，清理后仍报警。', NULL, 'LOW', '', 'CLOSED', '切刀复位传感器位置偏移，未检测到切刀回位', '调整切刀复位传感器位置并点动测试', DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 7 HOUR), 0, NULL),
(111, 'WO20261215011', 1, 3, 'VL-320', 'AL-03', '封口不牢，一撕就开，客户已经投诉了三批货。', NULL, 'LOW', '', 'CLOSED', '封切压力不足，压合不到位', '调整压轮间隙并重新设定压合压力，试封三包确认', DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 6 HOUR), 0, NULL),
(112, 'WO20261215012', 2, 3, 'PX-450', NULL, '封切那里冒烟了，还有一股焦糊味，机器还在通电。', NULL, 'HIGH', '规则命中高风险关键词：冒烟', 'CLOSED', '封切刀温度设置过高，包装膜过热碳化', '立即断电，调整封切温度至 150 至 170 摄氏度，清理碳化残渣后试机', DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 20 MINUTE), DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 2 HOUR), 1, '工程师现场确认已断电，无明火，按安全规程处置'),
(113, 'WO20261215013', 1, 4, 'PX-600', 'E401', 'PX-600 报警 E401，提示膜卷用完但实际还有膜。', NULL, 'LOW', '', 'CLOSED', '膜卷余量检测传感器表面被粉尘遮挡', '清洁膜卷检测传感器并复位，重新上卷测试', DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 3 DAY), INTERVAL 1 HOUR), DATE_ADD(DATE_SUB(NOW(), INTERVAL 3 DAY), INTERVAL 4 HOUR), 0, NULL),
(114, 'WO20261215014', 2, 4, 'VL-320', 'AL-12', '温度波动大，封口有时不牢，温度表偶尔跳动。', NULL, 'LOW', '', 'PROCESSING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 1 HOUR), NULL, 0, NULL),
(115, 'WO20261215015', 1, 3, 'PX-450', 'E204', '报警 E204，封切位置偶尔偏移，换膜后更明显。', NULL, 'LOW', '', 'PROCESSING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 2 HOUR), NULL, 0, NULL),
(116, 'WO20261215016', 2, NULL, 'PX-600', 'E305', '切刀卡住，有异响，不敢继续用，没有冒烟。', NULL, 'LOW', '', 'PENDING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, NULL, 0, NULL),
(117, 'WO20261215017', 1, NULL, 'VL-320', 'AL-03', '开机报警 AL-03，封口不加热。', NULL, 'LOW', '', 'PENDING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, NULL, 0, NULL),
(118, 'WO20261215018', 2, NULL, 'PX-450', 'E204', 'PX-450 换膜后报警 E204，封切位置偏移。', NULL, 'LOW', '', 'PENDING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, NULL, 0, NULL),
(119, 'WO20261215019', 1, NULL, 'PX-450', NULL, '机壳漏电，手碰到有麻感，已经断电。', NULL, 'HIGH', '规则命中高风险关键词：漏电', 'PENDING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 3 HOUR), NULL, NULL, 0, NULL),
(120, 'WO20261215020', 2, NULL, 'PX-600', 'E210', 'PX-600 报警 E210，封切温度异常，屏幕显示 210 度。', NULL, 'LOW', '', 'PENDING', NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 HOUR), NULL, NULL, 0, NULL);

-- ---------------------------------------------------------------------------
-- 3. 由已关闭工单沉淀的案例（与 101-113 对应）
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `kb_case` (`id`, `device_model`, `symptom`, `cause`, `solution`, `source_ticket_id`, `create_time`) VALUES
(101, 'PX-450', '换膜后持续报警 E204，封切位置前移，封口不牢', '色标传感器镜面被膜屑遮挡，色标信号丢失', '停机断电清洁传感器镜面，重新穿膜并执行定位自检', 101, DATE_ADD(DATE_SUB(NOW(), INTERVAL 12 DAY), INTERVAL 5 HOUR)),
(102, 'VL-320', '开机报警 AL-03，封口不加热，温度显示异常', '热电偶探头松动导致测温失真', '紧固热电偶探头并清理积垢，重新标定温控表', 102, DATE_ADD(DATE_SUB(NOW(), INTERVAL 11 DAY), INTERVAL 7 HOUR)),
(103, 'PX-450', '膜跑偏报警 E204，传感器镜片脏污', '色标传感器镜面污染', '无水乙醇清洁镜面，重新穿膜并定位自检', 103, DATE_ADD(DATE_SUB(NOW(), INTERVAL 10 DAY), INTERVAL 4 HOUR)),
(104, 'PX-600', '切刀卡住报警 E305，伴随异响', '切刀导向块积料卡滞，切刀未回到位', '停机断电清理导向块积料，检查复位弹簧并点动测试', 104, DATE_ADD(DATE_SUB(NOW(), INTERVAL 9 DAY), INTERVAL 9 HOUR)),
(105, 'VL-320', '封口不牢易撕开，温度调整无效', '封切压力不足，压轮间隙偏大', '调整封切压轮间隙与压合压力，试封确认', 105, DATE_ADD(DATE_SUB(NOW(), INTERVAL 8 DAY), INTERVAL 5 HOUR)),
(106, 'PX-450', '报警 E204，封切位置偏移并伴随轻微异响', '走膜导向辊位置偏移，膜路不稳', '校正走膜导向辊位置并重新穿膜', 106, DATE_ADD(DATE_SUB(NOW(), INTERVAL 7 DAY), INTERVAL 6 HOUR)),
(107, 'PX-600', '输送带跑偏，膜向左侧挤压', '从动辊张紧不均', '沿跑偏反方向微量调整从动辊调节螺栓', 107, DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 4 HOUR)),
(108, 'VL-320', '温度显示 150 但实际不热，封口不牢', '热电偶探头未插入到位，测温偏低', '重新插入并紧固热电偶，清理积垢后重新标定', 108, DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 5 HOUR)),
(109, 'PX-450', '换膜后封切位置前移，持续报警 E204', '更换不同厚度膜卷后张力设置不当', '按膜厚重新设定张力值 0.8 至 1.2 牛', 109, DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 3 HOUR)),
(110, 'PX-600', '切刀卡住报警 E305，清理后仍报警', '切刀复位传感器位置偏移', '调整切刀复位传感器位置并点动测试', 110, DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 7 HOUR)),
(111, 'VL-320', '封口不牢，批量客户投诉', '封切压力不足，压合不到位', '调整压轮间隙与压合压力，试封三包确认', 111, DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 6 HOUR)),
(112, 'PX-450', '封切部位冒烟并有焦糊味，机器仍在通电', '封切刀温度设置过高，包装膜过热碳化', '立即断电，调整封切温度至 150 至 170 摄氏度，清理碳化残渣', 112, DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 2 HOUR)),
(113, 'PX-600', '报警 E401，膜卷检测误报', '膜卷余量检测传感器表面被粉尘遮挡', '清洁膜卷检测传感器并复位，重新上卷测试', 113, DATE_ADD(DATE_SUB(NOW(), INTERVAL 3 DAY), INTERVAL 4 HOUR));

-- ---------------------------------------------------------------------------
-- 4. 案例审核状态演示：默认 PUBLISHED，保留待审核、已驳回、已下架各若干条
--    init.sql 已为 kb_case 定义 status / reviewed_by / reviewed_at / review_note 字段
-- ---------------------------------------------------------------------------
UPDATE `kb_case` SET `reviewed_by` = 7, `reviewed_at` = NOW() WHERE `status` = 'PUBLISHED' AND `reviewed_at` IS NULL;

UPDATE `kb_case` SET `status` = 'PENDING', `reviewed_by` = NULL, `reviewed_at` = NULL, `review_note` = NULL
WHERE `id` IN (110, 112);

UPDATE `kb_case` SET `status` = 'REJECTED', `reviewed_by` = 7, `reviewed_at` = NOW(),
`review_note` = '案例描述与根因对应关系不清，请补充验证过程后重新提交'
WHERE `id` = 109;

UPDATE `kb_case` SET `status` = 'ARCHIVED', `reviewed_by` = 7, `reviewed_at` = NOW(),
`review_note` = '已被新版手册流程替代，暂时下架'
WHERE `id` = 108;

-- ---------------------------------------------------------------------------
-- 5. 案例审核历史演示：已发布案例保留一条通过记录，已驳回/已下架案例保留完整流转记录
--    这是审核操作日志的演示数据，使用固定 id 保证可重复执行
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `kb_case_review_log`
(`id`, `case_id`, `action`, `from_status`, `to_status`, `note`, `reviewer_id`, `create_time`) VALUES
(1, 1, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 12 DAY)),
(2, 2, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 11 DAY)),
(3, 3, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 10 DAY)),
(4, 4, 'PUBLISH', 'PENDING', 'PUBLISHED', '高风险工单案例，按安全规范审核通过', 7, DATE_SUB(NOW(), INTERVAL 9 DAY)),
(5, 5, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 8 DAY)),
(6, 101, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 11 DAY)),
(7, 102, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 10 DAY)),
(8, 103, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 9 DAY)),
(9, 104, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 8 DAY)),
(10, 105, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 7 DAY)),
(11, 106, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 6 DAY)),
(12, 107, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 5 DAY)),
(13, 111, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 4 DAY)),
(14, 113, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 3 DAY)),
(15, 108, 'PUBLISH', 'PENDING', 'PUBLISHED', NULL, 7, DATE_SUB(NOW(), INTERVAL 6 DAY)),
(16, 108, 'UNPUBLISH', 'PUBLISHED', 'ARCHIVED', '已被新版手册流程替代，暂时下架', 7, NOW()),
(17, 109, 'REJECT', 'PENDING', 'REJECTED', '案例描述与根因对应关系不清，请补充验证过程后重新提交', 7, NOW());

-- 演示用现场照片：内置演示图随 jar 分发（/uploads/demo/**），真实使用时由工程师或客户上传落盘
INSERT IGNORE INTO ticket_image(id, ticket_id, file_name, original_name, size_kb, uploader_id)
SELECT 1, id, 'demo/e204-alarm.jpg', 'E204报警界面.jpg', 47, 3 FROM ticket WHERE ticket_no = 'WO20261215015';
INSERT IGNORE INTO ticket_image(id, ticket_id, file_name, original_name, size_kb, uploader_id)
SELECT 2, id, 'demo/machine-plate.jpg', '设备铭牌.jpg', 43, 3 FROM ticket WHERE ticket_no = 'WO20261215015';
