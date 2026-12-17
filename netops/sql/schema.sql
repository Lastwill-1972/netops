-- netops 数据库结构 v1
-- 8 张业务表 + 1 张工单状态迁移表；逻辑删除统一用 deleted=0/1
SET NAMES utf8mb4;

-- 1. 班组
CREATE TABLE IF NOT EXISTS sys_team (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  team_code VARCHAR(32) NOT NULL COMMENT '班组编码',
  team_name VARCHAR(64) NOT NULL COMMENT '班组名称',
  leader_user_id BIGINT NULL COMMENT '班组长用户ID',
  phone VARCHAR(32) NULL,
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_team_code (team_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='班组';

-- 2. 用户（五个岗位走 role_code）
CREATE TABLE IF NOT EXISTS sys_user (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(50) NOT NULL COMMENT '登录名',
  password VARCHAR(100) NOT NULL COMMENT 'BCrypt 密文',
  real_name VARCHAR(50) NOT NULL,
  phone VARCHAR(32) NULL,
  team_id BIGINT NULL COMMENT '所属班组',
  role_code VARCHAR(32) NOT NULL COMMENT 'DUTY/LEADER/ENGINEER/ADMIN/MANAGER',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_username (username),
  KEY idx_role (role_code),
  KEY idx_team (team_id),
  CONSTRAINT fk_user_team FOREIGN KEY (team_id) REFERENCES sys_team (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- 3. 字典（设备类型、告警类型、告警级别、站点类型、故障原因都放这里）
CREATE TABLE IF NOT EXISTS sys_dict (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  dict_type VARCHAR(32) NOT NULL,
  dict_code VARCHAR(32) NOT NULL,
  dict_name VARCHAR(64) NOT NULL,
  sort_no INT NOT NULL DEFAULT 0,
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_dict (dict_type, dict_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字典';

-- 4. 站点
CREATE TABLE IF NOT EXISTS cm_site (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  site_code VARCHAR(32) NOT NULL,
  site_name VARCHAR(64) NOT NULL,
  site_type VARCHAR(32) NOT NULL COMMENT '字典 site_type',
  address VARCHAR(255) NULL,
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_site_code (site_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站点';

-- 5. 设备（粒度到设备，不拆板卡端口）
CREATE TABLE IF NOT EXISTS cm_device (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  device_code VARCHAR(64) NOT NULL,
  device_name VARCHAR(64) NOT NULL,
  site_id BIGINT NOT NULL,
  device_type VARCHAR(32) NOT NULL COMMENT '字典 device_type',
  vendor VARCHAR(64) NULL,
  model VARCHAR(64) NULL,
  ip VARCHAR(64) NULL,
  run_state VARCHAR(16) NOT NULL DEFAULT 'IN_USE' COMMENT 'IN_USE在运 MAINTENANCE检修 DISABLED停用',
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_device_code (device_code),
  KEY idx_site (site_id),
  CONSTRAINT fk_device_site FOREIGN KEY (site_id) REFERENCES cm_site (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备';

-- 6. 连接关系（a→z 有方向，用来判故障往哪边传）
CREATE TABLE IF NOT EXISTS cm_link (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  link_code VARCHAR(64) NOT NULL,
  a_device_id BIGINT NOT NULL COMMENT 'A 端设备',
  z_device_id BIGINT NOT NULL COMMENT 'Z 端设备',
  media_type VARCHAR(32) NULL COMMENT '光缆/微波/…',
  bandwidth VARCHAR(32) NULL,
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_link_code (link_code),
  KEY idx_a (a_device_id),
  KEY idx_z (z_device_id),
  CONSTRAINT fk_link_a FOREIGN KEY (a_device_id) REFERENCES cm_device (id),
  CONSTRAINT fk_link_z FOREIGN KEY (z_device_id) REFERENCES cm_device (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备连接关系';

-- 7. 告警
CREATE TABLE IF NOT EXISTS al_alarm (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  alarm_no VARCHAR(64) NOT NULL COMMENT '源系统告警编号',
  device_id BIGINT NOT NULL,
  alarm_type VARCHAR(32) NOT NULL COMMENT '字典 alarm_type',
  alarm_level VARCHAR(16) NOT NULL COMMENT '字典 alarm_level',
  content VARCHAR(500) NULL,
  occur_time DATETIME NOT NULL COMMENT '告警发生时间',
  clear_time DATETIME NULL COMMENT '源系统消除时间',
  source VARCHAR(32) NULL COMMENT '来源系统',
  dedupe_key VARCHAR(128) NULL COMMENT '去重键 device_id+type+分钟',
  status VARCHAR(16) NOT NULL DEFAULT 'NEW' COMMENT 'NEW新建 TICKETED已建单 RECOVERED已恢复 IGNORED已忽略',
  ticket_id BIGINT NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_alarm_no (alarm_no),
  KEY idx_device_time (device_id, occur_time),
  KEY idx_dedupe (dedupe_key),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='告警';

-- 8. 工单（四态：待派单/处理中/待验收/已关闭）
CREATE TABLE IF NOT EXISTS wo_ticket (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  ticket_no VARCHAR(32) NOT NULL,
  title VARCHAR(200) NOT NULL,
  alarm_id BIGINT NULL,
  level VARCHAR(16) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING_DISPATCH' COMMENT 'PENDING_DISPATCH/PROCESSING/PENDING_ACCEPT/CLOSED',
  team_id BIGINT NULL,
  assignee_id BIGINT NULL,
  creator_id BIGINT NULL,
  deadline_time DATETIME NULL COMMENT '按优先级算的时限',
  dispatch_time DATETIME NULL,
  submit_time DATETIME NULL,
  close_time DATETIME NULL,
  fault_cause VARCHAR(64) NULL COMMENT '关闭必填，字典 fault_cause',
  handle_desc VARCHAR(1000) NULL COMMENT '关闭必填',
  recover_flag TINYINT NOT NULL DEFAULT 0 COMMENT '1 告警疑似已恢复',
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_ticket_no (ticket_no),
  KEY idx_status (status),
  KEY idx_assignee (assignee_id),
  KEY idx_alarm (alarm_id),
  CONSTRAINT fk_ticket_team FOREIGN KEY (team_id) REFERENCES sys_team (id),
  CONSTRAINT fk_ticket_assignee FOREIGN KEY (assignee_id) REFERENCES sys_user (id),
  CONSTRAINT fk_ticket_creator FOREIGN KEY (creator_id) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单';

-- 9. 工单状态迁移表：代码只查这张表决定能不能流转，不写死 if-else
CREATE TABLE IF NOT EXISTS wo_ticket_transition (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  from_status VARCHAR(24) NOT NULL,
  to_status VARCHAR(24) NOT NULL,
  action_code VARCHAR(32) NOT NULL COMMENT 'dispatch/submit/accept/reject',
  action_name VARCHAR(32) NOT NULL,
  role_codes VARCHAR(200) NOT NULL COMMENT '允许执行的角色，逗号分隔',
  enabled TINYINT NOT NULL DEFAULT 1,
  sort_no INT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_transition (from_status, to_status),
  KEY idx_action (action_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单状态迁移';

-- 字典种子
INSERT IGNORE INTO sys_dict (dict_type, dict_code, dict_name, sort_no) VALUES
('site_type','STATION','变电站',1),
('site_type','ROOM','通信机房',2),
('device_type','SDH','传输设备',1),
('device_type','SWITCH','交换设备',2),
('device_type','ROUTER','路由设备',3),
('device_type','POWER','电源设备',4),
('device_type','OLT','光线路终端',5),
('alarm_type','LINK_DOWN','链路中断',1),
('alarm_type','DEVICE_OFFLINE','设备离线',2),
('alarm_type','POWER_FAULT','电源故障',3),
('alarm_type','LOS','光信号丢失',4),
('alarm_type','HIGH_TEMP','温度过高',5),
('alarm_type','LOOP','环路',6),
('alarm_level','CRITICAL','紧急',1),
('alarm_level','MAJOR','重要',2),
('alarm_level','MINOR','次要',3),
('alarm_level','WARNING','提示',4),
('fault_cause','FIBER_BREAK','光缆中断',1),
('fault_cause','DEVICE_FAULT','设备故障',2),
('fault_cause','POWER_OUTAGE','停电',3),
('fault_cause','CONFIG_ERROR','配置错误',4),
('fault_cause','HUMAN_ERROR','人为操作',5),
('fault_cause','UNKNOWN','原因不明',6),
('role','DUTY','值班员',1),
('role','LEADER','班组长',2),
('role','ENGINEER','检修工',3),
('role','ADMIN','系统管理员',4),
('role','MANAGER','部门负责人',5);

-- 四态迁移种子
INSERT IGNORE INTO wo_ticket_transition (from_status, to_status, action_code, action_name, role_codes, sort_no) VALUES
('PENDING_DISPATCH','PROCESSING','dispatch','派单到人','LEADER,ADMIN',1),
('PROCESSING','PENDING_ACCEPT','submit','提交处理','ENGINEER,ADMIN',2),
('PENDING_ACCEPT','CLOSED','accept','验收关闭','LEADER,MANAGER,ADMIN',3),
('PENDING_ACCEPT','PROCESSING','reject','退回处理','LEADER,MANAGER,ADMIN',4);
-- 演示账号（密码统一 123456，BCrypt 密文由 BCryptPasswordEncoder 生成；投产前必须改）
INSERT IGNORE INTO sys_team (team_code, team_name) VALUES
('TRANS','传输班'),
('POWER','电源班');

INSERT IGNORE INTO sys_user (username, password, real_name, team_id, role_code)
SELECT 'duty', '$2a$10$1xsyzCA1nKEPiqVCgIhbt.r6MKjAOGiNzB.04U/gY5dbKFWvrfCoa', '王值班', id, 'DUTY' FROM sys_team WHERE team_code = 'TRANS';
INSERT IGNORE INTO sys_user (username, password, real_name, team_id, role_code)
SELECT 'leader', '$2a$10$uleoHBWwqjC4Wzd3TqpSouwkqf5MDNxz8qGpSKuDpUse.aEqodsBa', '李班组', id, 'LEADER' FROM sys_team WHERE team_code = 'TRANS';
INSERT IGNORE INTO sys_user (username, password, real_name, team_id, role_code)
SELECT 'engineer', '$2a$10$ErxyQNfS/0lLlrmUo2sGX.TjN8QpThFDRJI3xyZdpvMEHkqA7zaxO', '张检修', id, 'ENGINEER' FROM sys_team WHERE team_code = 'TRANS';
INSERT IGNORE INTO sys_user (username, password, real_name, role_code) VALUES
('admin', '$2a$10$rEUJSoNy0y9eqWLJl1NO0ulQwgP7u9T3DG4EyHCiM2T5lHMeUaH32', '系统管理员', 'ADMIN'),
('manager', '$2a$10$bGQnz1wiy1AtjGX/2aRqHes4BYICT0ZF1V7lgitv5hIgj.28rTO7.', '赵部门', 'MANAGER');

-- 班组的班组长指向 leader 这个账号
UPDATE sys_team t JOIN sys_user u ON u.username = 'leader'
SET t.leader_user_id = u.id WHERE t.team_code = 'TRANS';
-- 10. 操作日志：谁在什么时候改了什么。故意不建外键——用户删了日志也得留着对账
CREATE TABLE IF NOT EXISTS sys_op_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NULL,
  username VARCHAR(50) NULL,
  real_name VARCHAR(50) NULL,
  module VARCHAR(32) NOT NULL COMMENT 'site/device/import/auth',
  action VARCHAR(32) NOT NULL COMMENT 'create/update/delete/import',
  target_id VARCHAR(64) NULL COMMENT '改的是哪条：站点ID或设备ID',
  detail VARCHAR(500) NULL COMMENT '改了什么，人话',
  ip VARCHAR(64) NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_module_time (module, create_time),
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志';

-- 演示台账：3 个站点、6 台设备、3 条连接，够前端列表先把页面撑起来
INSERT IGNORE INTO cm_site (site_code, site_name, site_type, address) VALUES
('SD-001','龙泉变电站','STATION','成都市龙泉驿区'),
('SD-002','双流变电站','STATION','成都市双流区'),
('RM-001','中心通信机房','ROOM','成都市高新区');

INSERT IGNORE INTO cm_device (device_code, device_name, site_id, device_type, vendor, model, ip)
SELECT 'SDH-001','龙泉传输设备',id,'SDH','华为','OSN3500','10.1.1.11' FROM cm_site WHERE site_code='SD-001';
INSERT IGNORE INTO cm_device (device_code, device_name, site_id, device_type, vendor, model, ip)
SELECT 'SW-001','龙泉交换机',id,'SWITCH','华为','S5700','10.1.1.12' FROM cm_site WHERE site_code='SD-001';
INSERT IGNORE INTO cm_device (device_code, device_name, site_id, device_type, vendor, model, ip)
SELECT 'SDH-002','双流传输设备',id,'SDH','中兴','ZXMP S330','10.2.1.11' FROM cm_site WHERE site_code='SD-002';
INSERT IGNORE INTO cm_device (device_code, device_name, site_id, device_type, vendor, model, ip)
SELECT 'RT-001','双流路由器',id,'ROUTER','华为','NE40E','10.2.1.12' FROM cm_site WHERE site_code='SD-002';
INSERT IGNORE INTO cm_device (device_code, device_name, site_id, device_type, vendor, model, ip)
SELECT 'PWR-001','机房通信电源',id,'POWER','中兴','ZXDU68','10.3.1.13' FROM cm_site WHERE site_code='RM-001';
INSERT IGNORE INTO cm_device (device_code, device_name, site_id, device_type, vendor, model, ip)
SELECT 'OLT-001','机房光线路终端',id,'OLT','华为','MA5800','10.3.1.14' FROM cm_site WHERE site_code='RM-001';

INSERT IGNORE INTO cm_link (link_code, a_device_id, z_device_id, media_type, bandwidth)
SELECT 'L-001',a.id,z.id,'光缆','10G' FROM cm_device a, cm_device z WHERE a.device_code='SDH-001' AND z.device_code='SDH-002';
INSERT IGNORE INTO cm_link (link_code, a_device_id, z_device_id, media_type, bandwidth)
SELECT 'L-002',a.id,z.id,'光缆','10G' FROM cm_device a, cm_device z WHERE a.device_code='SDH-002' AND z.device_code='RT-001';
INSERT IGNORE INTO cm_link (link_code, a_device_id, z_device_id, media_type, bandwidth)
SELECT 'L-003',a.id,z.id,'网线','1G' FROM cm_device a, cm_device z WHERE a.device_code='SW-001' AND z.device_code='OLT-001';



-- ============ 监测指标与时序存储（2026-12-17 新增） ============
-- 设备指标采样：一行一个指标点，按时序查询/聚合；采集来源为北向接口或 scripts/simulate-metrics.ps1
CREATE TABLE IF NOT EXISTS mon_metric (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  device_id BIGINT NOT NULL,
  metric_code VARCHAR(32) NOT NULL COMMENT '指标编码：cpu_usage/mem_usage/temp/rx_power/port_util/packet_loss/latency',
  metric_value DECIMAL(12,3) NOT NULL,
  unit VARCHAR(16) NULL,
  collect_time DATETIME NOT NULL COMMENT '采样时间',
  source VARCHAR(32) NULL COMMENT '来源：指标监测/模拟器等',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_metric_device_code_time (device_id, metric_code, collect_time),
  KEY idx_metric_time (collect_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备指标时序采样';

-- 指标阈值规则：低于 crit_min / 高于 crit_max 为紧急，低于 warn_min / 高于 warn_max 为次要，越限触发告警
CREATE TABLE IF NOT EXISTS mon_metric_rule (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  metric_code VARCHAR(32) NOT NULL,
  metric_name VARCHAR(64) NOT NULL,
  unit VARCHAR(16) NULL,
  warn_min DECIMAL(12,3) NULL,
  warn_max DECIMAL(12,3) NULL,
  crit_min DECIMAL(12,3) NULL,
  crit_max DECIMAL(12,3) NULL,
  warn_level VARCHAR(16) NOT NULL DEFAULT 'MINOR',
  crit_level VARCHAR(16) NOT NULL DEFAULT 'CRITICAL',
  alarm_type VARCHAR(32) NOT NULL DEFAULT 'PERF_THRESHOLD',
  enabled TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(255) NULL,
  UNIQUE KEY uk_metric_rule_code (metric_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='指标阈值与预警规则';

INSERT INTO sys_dict (dict_type, dict_code, dict_name, sort_no) VALUES ('alarm_type','PERF_THRESHOLD','性能越限',7)
ON DUPLICATE KEY UPDATE dict_name = VALUES(dict_name);

INSERT IGNORE INTO mon_metric_rule
(metric_code, metric_name, unit, warn_min, warn_max, crit_min, crit_max, warn_level, crit_level, alarm_type, enabled, remark) VALUES
('cpu_usage','CPU 使用率','%',NULL,80,NULL,92,'MINOR','MAJOR','PERF_THRESHOLD',1,'持续高负载可能影响单板转发'),
('mem_usage','内存使用率','%',NULL,85,NULL,95,'MINOR','MAJOR','PERF_THRESHOLD',1,'内存泄漏时持续上升'),
('temp','设备温度','℃',NULL,55,NULL,65,'MINOR','CRITICAL','HIGH_TEMP',1,'主控板/电源过温会触发自动建单'),
('rx_power','收光功率','dBm',-28,NULL,-32,NULL,'MINOR','MAJOR','LOS',1,'低于灵敏度门限需清洁光纤或更换光模块'),
('port_util','端口利用率','%',NULL,80,NULL,92,'MINOR','MAJOR','PERF_THRESHOLD',1,'利用率过高时关注是否有突发流量'),
('packet_loss','丢包率','%',NULL,1,NULL,5,'MINOR','MAJOR','PERF_THRESHOLD',1,'丢包升高影响链路质量评分'),
('latency','链路时延','ms',NULL,30,NULL,100,'MINOR','MAJOR','PERF_THRESHOLD',1,'时延突增时排查传输链路');
-- ============ 巡检计划（2026-12-17 新增） ============
CREATE TABLE IF NOT EXISTS inspection_plan (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  plan_no VARCHAR(32) NOT NULL,
  plan_name VARCHAR(100) NOT NULL,
  site_id BIGINT NULL,
  cycle_type VARCHAR(16) NOT NULL DEFAULT 'WEEKLY' COMMENT 'DAILY/WEEKLY/MONTHLY',
  next_run_date DATE NULL,
  owner_name VARCHAR(32) NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/PAUSED',
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_inspection_plan_no (plan_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='巡检计划';

INSERT IGNORE INTO inspection_plan (plan_no, plan_name, site_id, cycle_type, next_run_date, owner_name, status, remark)
SELECT 'IP-001','龙泉变电站通信设备周巡检', id, 'WEEKLY', DATE_ADD(CURDATE(), INTERVAL 2 DAY), '检修一班', 'ENABLED', '检查 SDH/交换机运行状态、收光功率与机柜温度'
FROM cm_site WHERE site_code = 'SD-001' AND deleted = 0 LIMIT 1;
INSERT IGNORE INTO inspection_plan (plan_no, plan_name, site_id, cycle_type, next_run_date, owner_name, status, remark)
SELECT 'IP-002','双流变电站通信设备周巡检', id, 'WEEKLY', DATE_ADD(CURDATE(), INTERVAL 4 DAY), '检修二班', 'ENABLED', '检查传输设备、路由器端口与链路质量'
FROM cm_site WHERE site_code = 'SD-002' AND deleted = 0 LIMIT 1;
INSERT IGNORE INTO inspection_plan (plan_no, plan_name, site_id, cycle_type, next_run_date, owner_name, status, remark)
SELECT 'IP-003','中心通信机房月度巡检', id, 'MONTHLY', DATE_ADD(CURDATE(), INTERVAL 12 DAY), '电源班', 'ENABLED', '检查通信电源、蓄电池组与环境温湿度'
FROM cm_site WHERE site_code = 'RM-001' AND deleted = 0 LIMIT 1;

-- ============ 业务通道台账与巡检执行记录（2026-12-17 续作新增） ============
CREATE TABLE IF NOT EXISTS biz_channel (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  channel_no VARCHAR(32) NOT NULL COMMENT '通道编号',
  channel_name VARCHAR(100) NOT NULL,
  channel_type VARCHAR(32) NOT NULL COMMENT '业务类型：PROTECTION/DISPATCH/SCADA/VIDEO/VOICE 等',
  a_device_id BIGINT NOT NULL COMMENT 'A 端设备',
  z_device_id BIGINT NOT NULL COMMENT 'Z 端设备',
  bandwidth VARCHAR(32) NULL,
  importance VARCHAR(16) NOT NULL DEFAULT 'MAJOR' COMMENT 'CRITICAL/MAJOR/MINOR',
  status VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/DEGRADED/INTERRUPTED',
  owner_dept VARCHAR(64) NULL,
  remark VARCHAR(255) NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_channel_no (channel_no),
  KEY idx_channel_a_device (a_device_id),
  KEY idx_channel_z_device (z_device_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='业务通道台账';

INSERT IGNORE INTO biz_channel (channel_no, channel_name, channel_type, a_device_id, z_device_id, bandwidth, importance, status, owner_dept, remark)
SELECT 'CH-001','龙泉—双流主用继电保护通道','PROTECTION', a.id, z.id, '2.5G', 'CRITICAL', 'NORMAL', '检修一班', '承载线路纵联差动保护业务，中断影响主保护'
FROM cm_device a JOIN cm_device z ON a.device_code='SDH-001' AND z.device_code='SDH-002' WHERE a.deleted=0 AND z.deleted=0 LIMIT 1;
INSERT IGNORE INTO biz_channel (channel_no, channel_name, channel_type, a_device_id, z_device_id, bandwidth, importance, status, owner_dept, remark)
SELECT 'CH-002','双流站调度数据网通道','DISPATCH', a.id, z.id, '1G', 'CRITICAL', 'DEGRADED', '自动化班', '调度实时业务，链路质量差时需优先处置'
FROM cm_device a JOIN cm_device z ON a.device_code='SDH-002' AND z.device_code='RT-001' WHERE a.deleted=0 AND z.deleted=0 LIMIT 1;
INSERT IGNORE INTO biz_channel (channel_no, channel_name, channel_type, a_device_id, z_device_id, bandwidth, importance, status, owner_dept, remark)
SELECT 'CH-003','龙泉站视频监控汇聚通道','VIDEO', a.id, z.id, '1G', 'MINOR', 'NORMAL', '通信班', '站内视频监控汇聚上送'
FROM cm_device a JOIN cm_device z ON a.device_code='SW-001' AND z.device_code='OLT-001' WHERE a.deleted=0 AND z.deleted=0 LIMIT 1;
INSERT IGNORE INTO biz_channel (channel_no, channel_name, channel_type, a_device_id, z_device_id, bandwidth, importance, status, owner_dept, remark)
SELECT 'CH-004','双流站配网自动化通道','SCADA', a.id, z.id, '155M', 'MAJOR', 'NORMAL', '配网班', '配网自动化终端数据回传'
FROM cm_device a JOIN cm_device z ON a.device_code='RT-001' AND z.device_code='SDH-002' WHERE a.deleted=0 AND z.deleted=0 LIMIT 1;
INSERT IGNORE INTO biz_channel (channel_no, channel_name, channel_type, a_device_id, z_device_id, bandwidth, importance, status, owner_dept, remark)
SELECT 'CH-005','中心机房语音软交换通道','VOICE', a.id, z.id, '100M', 'MINOR', 'NORMAL', '通信班', '调度电话与行政语音接入'
FROM cm_device a JOIN cm_device z ON a.device_code='SW-001' AND z.device_code='OLT-001' WHERE a.deleted=0 AND z.deleted=0 LIMIT 1;

CREATE TABLE IF NOT EXISTS inspection_record (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  plan_id BIGINT NOT NULL,
  plan_no VARCHAR(32) NULL,
  plan_name VARCHAR(100) NULL,
  executor_name VARCHAR(32) NOT NULL,
  result VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/ABNORMAL',
  summary VARCHAR(500) NOT NULL,
  issue_desc VARCHAR(500) NULL,
  execute_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_inspection_record_plan (plan_id, execute_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='巡检执行记录';