# 电力通信网运维 · 前端（opsfrontend）

Vue 3 + Vite + vue-router + pinia 的纯手写前端，没有任何 UI 框架和图表库：视觉全部来自 `src/styles/tokens.css`（深色画布 + 白色光源 + 半透明玻璃卡），图表是手写 SVG。

## 启动

### 1. 后端（必须先起）

```powershell
cd D:\Paper\netops\backend\ops
java -jar target\ops-0.0.1-SNAPSHOT.jar --server.port=8080
```

依赖本机 MySQL（127.0.0.1:3306，库 netops）与 Redis（127.0.0.1:6379，验证码用）。健康检查：`GET http://127.0.0.1:8080/api/ping`。

### 2. 前端

```powershell
cd D:\Paper\netops\frontend\opsfrontend
npm install --cache D:\Paper\.npmcache --registry https://registry.npmmirror.com
npm run dev
```

打开 <http://localhost:5173>（`vite.config.js` 已把 `/api` 代理到 `http://127.0.0.1:8080`）。

> 本机默认 npm 缓存目录在沙箱外会 EPERM，装依赖时必须带 `--cache D:\Paper\.npmcache`。

### 环境变量

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `VITE_API_BASE` | 空 | 空表示同源、走 vite 代理 `/api`；设成 `http://host:port` 则前端直连该后端（需要后端允许跨域） |

### 构建与预览

```powershell
npm run build     # 产物在 dist/，实测 323ms，按页拆包
npm run preview   # 本地预览产物
```

构建时 `VITE_API_BASE` 为空即仍走同源 `/api`；部署到 nginx 时把 `/api` 反代到后端即可，无需改前端。

## 页面

| 路由 | 页面 | 文件 | 关键能力 | 需要权限 |
| --- | --- | --- | --- | --- |
| `/login` | 登录 | `views/LoginView.vue` | 演示岗位下拉选账号、图形验证码（点击换图）、值班员自助注册弹窗 | — |
| `/dashboard` | 工作台 | `views/DashboardView.vue` | 横向滚动 KPI、大号分类统计卡、6 个快捷入口、最近告警与待办工单 | 登录 |
| `/alarms` | 告警监控 | `views/AlarmsView.vue` + `views/alarms/RcaDrawer.vue` | 级别/状态/设备/编号筛选、行内建单、根因抽屉（根因建议 + 影响范围估计）、问 AI | `alarm:view` |
| `/monitor` | 监测中心 | `views/MonitorView.vue` | 6/24/72h KPI、指标时序 SVG 折线图（含告警/紧急阈值线）、阈值规则、设备最新指标、链路质量表、巡检摘要弹窗 | `alarm:view` |
| `/topology` | 网络拓扑 | `views/TopologyView.vue` | 按站点分列 SVG 拓扑、设备状态与未闭环告警角标、链路质量着色、设备详情与关联链路；业务通道台账增删改查（`device:edit`） | `device:view` |
| `/inspections` | 巡检计划 | `views/InspectionView.vue` | 计划列表、新增/编辑/删除、「执行」登记（执行人/正常或异常/摘要/异常描述）与执行记录表、最近巡检列、周期与逾期提示；窄屏表格横向滚动 | `alarm:view`（执行/写需 `alarm:confirm`） |
| `/knowledge` | 知识库 | `views/KnowledgeView.vue` | 语料文档列表与条款数、Markdown 编辑、新建模板、保存热重载、删除确认、未保存提醒 | `dict:manage` |
| `/tickets` | 工单管理 | `views/TicketsView.vue` | 状态/关键字筛选、详情抽屉、派单/提交/验收/驳回（按后端 `actions` 渲染） | `ticket:view` |
| `/assets` | 站点与设备 | `views/AssetsView.vue` | 站点 CRUD、设备 CRUD、xlsx 模板与批量导入 | `site:view` |
| `/reports` | 统计报表 | `views/ReportsView.vue` + `views/reports/TrendChart.vue` | 7/14/30 天趋势（手写 SVG）、故障原因占比、班组对比、导出 xlsx | `stat:view` |
| `/logs` | 操作日志 | `views/LogsView.vue` | 按模块筛选的审计流水 + 数据结构概览 | `user:manage` |
| `/system` | 系统管理 | `views/SystemView.vue` | 用户管理（增删改、重置密码、按岗位/班组/状态筛选与分页）、班组管理（班组长、成员数、删除校验）、字典管理（按类型维护、保存即清缓存） | `user:manage` |

## 演示账号

密码统一 `123456`，由后端 `netops/sql/schema.sql` 种入。登录页下拉选择岗位会填入对应演示账号和密码，仍须输入图形验证码；也可以直接输入自己的账号。自助注册账号固定为值班员。

| 账号 | 角色 | 姓名 | 能看到的菜单 |
| --- | --- | --- | --- |
| `admin` | 系统管理员 | 系统管理员 | 全部 11 项（含监测中心、网络拓扑、巡检计划、知识库、操作日志、系统管理） |
| `duty` | 值班员 | 王值班 | 工作台 / 告警监控 / 工单管理 / 站点与设备 |
| `leader` | 班组长 | 李班组 | 工作台 / 告警监控 / 工单管理 / 站点与设备 / 统计报表 |
| `engineer` | 检修员 | 张检修 | 工作台 / 告警监控 / 工单管理 / 站点与设备 |
| `manager` | 部门管理 | 赵部门 | 工作台 / 告警监控 / 工单管理 / 站点与设备 / 统计报表 |

菜单是**按后端返回的 perms 过滤**的（`src/layouts/AppShell.vue` 的 NAV + `meta.perm`），不是前端写死的角色表。缺权限直接访问路由会被守卫弹回工作台。

登录必须走后端图形验证码：验证码答案存在 Redis `netops:captcha:<key>`，有效期 120 秒。自动化测试时可读 Redis 拿答案。

## 目录结构

```
src/
  api/http.js         fetch 封装：注入 Bearer、拆 Result{code,msg,data}、401 统一登出
  api/endpoints.js    按后端控制器分组：authApi/alarmApi/ticketApi/siteApi/deviceApi/statsApi/metaApi/logApi/aiApi/metricApi/inspectionApi/channelApi/kbApi/userApi/teamApi/dictApi
  stores/auth.js      token、用户、perms、hasPerm
  router/index.js     路由 + 守卫（requiresAuth / meta.perm）
  layouts/AppShell.vue  玻璃侧栏 + 顶栏 + 内容区 + AI 抽屉
  components/         AppIcon / KpiCard / ExpandableStatsChart / LevelTag / StatusTag / PagerBar / BaseModal / BaseDrawer / PageHead / EmptyState / ToastHost / AiDrawer
  composables/        usePager / useDict / useToast / useDirectory / useAiDrawer
  views/              LoginView / DashboardView / AlarmsView / MonitorView / TopologyView / InspectionView / KnowledgeView / TicketsView / AssetsView / ReportsView / LogsView / SystemView
  styles/             tokens.css（设计令牌 + 玻璃组件类）、app.css（弹层/抽屉/表单等应用级样式）
```

## 与后端的约定

- 所有接口返回 `{ code, msg, data }`，`code === 0` 为成功；分页返回 `{ total, page, size, list }`。
- 鉴权头 `Authorization: Bearer <JWT>`，有效期 8 小时；401 时前端清 token 并回 `/login`（提示「登录已过期」）。
- 时间统一 `yyyy-MM-dd HH:mm:ss`（Asia/Shanghai），前端 `src/utils/format.js` 里的 `fmtTime` 做了兼容（后端正则序列化会带 `T`）。
- 状态是后端枚举而不是字典：工单 `PENDING_DISPATCH / PROCESSING / PENDING_ACCEPT / CLOSED`，告警 `NEW / TICKETED / IGNORED`。
- 工单可执行动作以 `GET /api/tickets/{id}` 返回的 `actions[]` 为准，前端只渲染后端给的动作，不自己判断角色。

## 已知后端缺口（前端已按降级处理）

1. **成员 / 班组目录已补齐**：`GET /api/users/options`、`GET /api/teams/options`（凡有 `ticket:view` 的账号可取），派单弹窗的「处理人」改为按所选班组过滤出的启用成员下拉；`useDirectory` 不再有种子回落。
2. **`/api/users`、`/api/teams`、`/api/dicts` 已补齐**：增删改查与重置密码由「系统管理」页调用（需 `user:manage` / `dict:manage`）。字典写操作后后端会清 Redis 缓存，前端也会清 `useDict` 内存缓存；`dicts/ALARM_STATUS`、`dicts/TICKET_STATUS`、`dicts/TEAM` 现在由 `/api/meta/dicts/{type}` 按同一结构虚拟返回（枚举 / 班组表），不再是空数组。
3. `alarm_level` 只有 `CRITICAL / MAJOR / MINOR / WARNING`，没有 `INFO`；`alarm_type` 只接受字典里的 7 个码（含 `PERF_THRESHOLD` 性能越限），否则后端 400。
4. 统计类接口（`/api/stats/*`、`/api/meta/stats`、`/api/op-logs`）需要 `stat:view` 或 `user:manage`，`duty/engineer` 访问会 403；工作台与报表对这些角色改用真实分页 total 或显示「无该指标」，不伪造数字。
5. `/api/stats/overview` 已按 `days` 过滤（`days=1/7/30` 分别统计近 1/7/30 天，含今天），报表 KPI 标注为「近 N 天口径」，工作台固定取近 30 天；故障原因、班组对比、趋势、导出与概览同一口径。
6. **`/api/stats/trend` 统计的是工单**（每日新建/闭环），不是告警数；报表卡名因此写「近 N 日趋势」而不是「告警趋势」。
7. `TicketDetail.actions` 的字段是 `{ code, name }`（不是文档里的 `actionCode/actionName`），前端两种都兼容。
8. AI 相关接口（`/api/ai/ask`、`/api/ai/feedback`、`/api/ai/inspection-summary`、`/api/alarms/{id}/rca`）在 AI 服务（8081）未启动时返回 `mode: "offline"`、`degraded: true`（问答/根因 `confidence: null`，摘要为数据摘录），前端按降级态展示（顶部「离线降级」/「降级：数据摘录」标签），不把降级包装成结论。问答返回新增 `confidence`；`mode=guard` 时抽屉展示「安全拦截 + 置信 低 · 0%」且不调用模型；每条回答可「采纳/存疑」调用审核反馈；监测中心「巡检摘要」按钮打开摘要弹窗。
9. 导出接口同时给 `filename="ascii"` 与 `filename*=UTF-8''中文名`，浏览器选后者；前端 `src/api/http.js` 优先解析 `filename*`，否则中文文件名会退化成 `_____20261207.xlsx`。
10. 告警没有后台补录界面，统一走北向接入口 `POST /api/alarms/ingest`（`X-Alarm-Token`）；批量演示数据用 `netops/scripts/simulate-alarms.ps1`。指标采集走 `POST /api/metrics/ingest`，演示数据用 `netops/scripts/simulate-metrics.ps1`；监测/拓扑/巡检页面读取 `metricApi`、`inspectionApi`。
11. 业务通道接口 `/api/channels`（读 `device:view`、写 `device:edit`）由拓扑页维护；告警影响范围 `GET /api/alarms/{id}/impact` 在 RCA 抽屉内与根因并行请求（失败不阻塞根因展示）；巡检执行 `POST /api/inspections/{id}/execute` 与执行记录 `GET /api/inspections/records`（需 `alarm:confirm` / `alarm:view`）；知识库管理接口 `/api/kb/documents*` 需 `dict:manage`（仅管理员），非管理员不显示「知识库」菜单。

## 系统管理页（`/system`）

- **用户管理**：关键字 / 岗位 / 班组 / 状态筛选 + 分页；新增（登录名 + 初始密码，BCrypt 入库）、编辑（登录名不可改）、重置密码、删除。不能停用/删除当前登录账号，系统至少保留一名启用管理员。
- **班组管理**：班组编码/名称/班组长/电话/备注；班组长下拉只列启用状态的「班组长」岗位账号；有成员或有关联工单的班组不能删除。
- **字典管理**：左侧按字典类型过滤计数，右侧维护字典项；类型与编码创建后不可改，保存/删除后后端清 Redis 缓存、前端清 `useDict` 缓存，各业务页立即生效。
- 所有写操作记入操作日志（模块 `user` / `team` / `dict`，动作含 `reset`）。`/api/users/options`、`/api/teams/options` 对能看工单的账号开放，供派单弹窗选处理人。

## 智能问答抽屉（AiDrawer）

- 顶栏「智能问答」与告警页行内「分析」都会打开 `components/AiDrawer.vue`；抽屉会把当前会话最近 8 条消息整理成 `history` 一并 POST `/api/ai/ask`，支持多轮追问。
- 后端/opsllm 自动分流：规程检索命中 → `mode=llm`、`hit=true`，展示「命中知识库 / 规程问答」标签与 `sources` 条款原文；检索未命中 → `mode=chat`，展示「通用对话」标签，自然聊天（不带出处）。
- 异常与降级照旧如实标注：`mode=mock` 显示「原文摘录」或「降级回答」，请求失败或智能服务离线显示「降级回答 / 离线」；抽屉顶部有「清空对话」可重置会话。
- 建议问题同时覆盖两类：3 条规程问题 + 1 条通用问题（「用大白话解释一下什么是 SDH」）。

## 常用验证

```powershell
# 取一个 token（Redis 里拿验证码答案）
$c=(Invoke-RestMethod http://127.0.0.1:8080/api/captcha).data
$code=((& 'D:\redis\redis-cli.exe' GET ("netops:captcha:"+$c.captchaKey)) -join '').Trim()
$b=@{username='admin';password='123456';captchaKey=$c.captchaKey;captchaCode=$code}|ConvertTo-Json -Compress
(Invoke-RestMethod http://127.0.0.1:8080/api/auth/login -Method Post -ContentType 'application/json' -Body $b).data
```

前端把 token 放在 `localStorage['ops.token']`，用户信息放 `localStorage['ops.user']`，手工塞值就能跳过登录页调试。
