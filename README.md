# 电力通信运维平台 · netops

一个可运行的电力通信网运维系统：值班员接入告警 → 建单 → 派单 → 处理 → 验收闭环，并提供**监测中心（指标时序/阈值预警/链路质量）**、**网络拓扑与业务通道台账**、**故障影响范围估计**、**巡检计划/执行记录与巡检报告摘要**、**知识库后台管理**，以及基于大模型的**知识库问答（带出处、置信度与人工审核）**、**通用助手对话**、**提示词注入防护/敏感信息脱敏**与**告警根因分析**。前端、后端、智能服务三层都在本仓库，本机一条命令拉起全部服务。

```
┌──────────────────────────┐     /api (vite proxy)      ┌────────────────────────────┐
│  前端 Vue 3 + Vite :5173  │ ─────────────────────────► │  后端 Spring Boot :8080     │
│  暗色玻璃设计系统           │ ◄───────────────────────── │  JWT + Spring Data JPA      │
└──────────────────────────┘        Result<T> JSON      └─────────┬──────────────────┘
                                                                  │ MySQL 3306 / Redis 6379
                                           /qa /rca /inspection-summary
                                                                  ▼
                                                       ┌────────────────────────────┐
                                                       │  opsllm :8081               │
                                                       │  LangChain 检索 + LangGraph  │
                                                       │  脱敏/注入拦截/置信度/摘要     │
                                                       └────────────────────────────┘
```

## 功能

| 页面 | 路由 | 能力 |
|---|---|---|
| 值班员登录 | `/login` | 账号密码 + 图形验证码（Redis 存储，120 秒），失败 5 次锁 15 分钟 |
| 工作台 | `/dashboard` | 指标卡、快捷入口、最近告警、待派单工单；无统计权限时自动降级为真实计数 |
| 告警监控 | `/alarms` | 级别/状态/设备/编号筛选，行内建单，根因抽屉（根因建议 + 影响范围估计），问 AI |
| 监测中心 | `/monitor` | 6/24/72 小时 KPI、指标时序 SVG 折线图与阈值线、阈值规则、设备最新指标、链路质量表、巡检报告摘要 |
| 网络拓扑 | `/topology` | 按站点分列的设备拓扑、未闭环告警角标、链路质量着色、设备详情与最新指标；业务通道台账增删改查 |
| 巡检计划 | `/inspections` | 巡检计划列表、新增/编辑/删除、执行巡检登记结果与执行记录、周期/负责人/逾期提示 |
| 知识库 | `/knowledge` | 管理员在线查看/新建/编辑/删除 Markdown 语料，保存即热重载并清问答缓存（`dict:manage`） |
| 工单管理 | `/tickets` | 状态流转抽屉：派单 / 提交 / 验收 / 退回，按后端 `actions` 决定能点哪些 |
| 站点与设备 | `/assets` | 双 tab 台账 CRUD、设备筛选、xlsx 模板下载与批量导入 |
| 统计报表 | `/reports` | 纯 SVG 趋势图、故障原因占比、班组对比、导出 xlsx |
| 操作日志 | `/logs` | 全站审计流水（模块/动作/操作人/IP，含 AI 人工审核意见） |
| 系统管理 | `/system` | 用户 / 班组 / 字典维护（仅管理员，`user:manage` / `dict:manage`） |

右上角「智能问答」抽屉支持知识库问答（规程/设备手册/历史案例共 36 条，带出处与置信度）、通用助手对话、敏感信息脱敏、"采纳/存疑"人工审核，以及对提示词注入的"安全拦截"。

权限不是前端写死的菜单，而是后端 `/api/auth/me` 返回的 `perms` 列表：路由守卫先拦，
页面里再按 `hasPerm` 决定按钮渲染，所以直接敲 URL 会落到 `?denied=` 提示。

## 技术栈

- **前端**：Vue 3.5 + Vite 8 + vue-router + Pinia，全部手写 CSS 与 SVG 图表（`src/styles/tokens.css` 是唯一材质层），无 UI 组件库
- **后端**：Spring Boot 4 + Spring Data JPA + Spring Security/JWT + Redis，122 个 Java 源文件
- **智能服务**：FastAPI + LangChain（BM25 条款召回 + 查询侧同义词扩展，命中带出处/置信度；未命中转通用助手对话）+ 输入安全层（脱敏/注入拦截）+ LangGraph（根因三段图）+ 巡检摘要，模型走 DeepSeek
- **存储**：MySQL 8（`netops/sql/schema.sql`，15 张表 + 种子/仿真规则/巡检计划/业务通道）、Redis 7

## 快速开始

前置：JDK 17+、Node 22+、Python 3.11+、MySQL 8、Redis 7 已装好。

```powershell
# 一键启动（MySQL/Redis/后端/智能服务/前端 全部拉起，带健康检查）
.\netops\start.ps1
# 或双击 netops\start.cmd

.\netops\stop.ps1        # 停三个应用，MySQL/Redis 不动
```

起来后打开 <http://localhost:5173>。五个演示账号密码都是 `123456`：

| 账号 | 姓名 | 能看到什么 |
|---|---|---|
| `admin` | 系统管理员 | 全部 11 个业务菜单（含监测中心、网络拓扑、巡检计划、知识库、统计报表、操作日志、系统管理） |
| `duty` | 王值班 | 工作台 / 告警 / 工单 / 站点，可建单 |
| `leader` | 李班组 | 加派单 |
| `engineer` | 张检修 | 加提交处理结果 |
| `manager` | 赵部门 | 统计报表 + 验收 |

手工分别启动、端口与排错见 **[netops/README.md](netops/README.md)**。

## 目录

```
netops/
├── frontend/
│   ├── opsfrontend/        Vue 3 应用（src/views 登录 + 11 个业务页面、src/components 公共组件）
│   └── design/             设计样张：legacy/ 各风格探索、newage/ 暗色玻璃原型
├── backend/ops/            Spring Boot 服务（README-redis.md 讲 Redis 与构建方式）
├── opsllm/                 LangChain/LangGraph 智能服务（README.md 有安全层、降级矩阵）
├── scripts/                仿真与验证：simulate-alarms.ps1、simulate-metrics.ps1、run-fault-tests.ps1、evaluate-qa.py、bench-api.py 及结果 JSON
├── sql/schema.sql          建表 + 演示数据
├── start.ps1 / stop.ps1    一键启停（附 .cmd 双击入口）
└── README.md               运行手册：端口、账号、排错
```

`论文需要的文件/` 是与本工程配套的参考资料（同课题硕博论文与规范文档），一并留在这里便于对照，
与代码运行无关。

## 几个设计上的选择

- **告警去重**：同一设备同一类型 5 分钟内只落一条库（去重键按分钟分桶），Redis `setIfAbsent` 抢窗口，抢不到就丢弃；
  紧急告警自动建单，值班员只处理异常。
- **工单状态机**：`PENDING_DISPATCH → PROCESSING → PENDING_ACCEPT → CLOSED`，
  能做什么动作由后端 `/api/meta/ticket-transitions/{fromStatus}` 按角色给出，前端只负责渲染，
  所以换角色不用改前端。
- **Redis 的用法**：验证码、告警/指标去重、字典/站点/概览缓存（版本号失效，写入即 bump）、登录失败限流、opsllm 问答/根因结果缓存；
  全部 try/catch 包着，Redis 挂掉只降级不影响接口。
- **监测与链路质量**：`POST /api/metrics/ingest`（`X-Alarm-Token`）写入 `mon_metric`，按 `mon_metric_rule` 7 条规则判定预警/越限并复用告警接入（5 分钟去重、紧急自动建单）；链路质量 = 100 − 丢包/时延/端口利用率扣分，取两端设备最近 24h 最新指标；`simulate-metrics.ps1` 生成 24h 仿真时序。
- **业务通道与影响范围**：`biz_channel` 保存业务类型、A/Z 两端设备、带宽、重要级别与运行状态，拓扑页可增删改查；告警根因抽屉按一跳拓扑估算受影响设备、链路与业务通道（规则计算，仅作定位线索）。
- **巡检执行与知识库后台**：巡检计划可登记执行人/结果/摘要，记录写入 `inspection_record` 并按周期顺延下次巡检日期；管理员可在 `/knowledge` 或通过 `/api/kb/documents` 在线维护语料，保存/删除后自动热重载检索器并清 `netops:llm:*` 缓存，删除文件移入 `opsllm/data/_trash` 备份。
- **AI 一定不 500，且有安全边界**：注入命中直接 `mode=guard`、置信 0、不调用模型；手机号/身份证/邮箱先脱敏再检索/调模型；规程/手册/案例命中走 RAG（`mode=llm`，带出处与置信度）；未命中转通用助手对话（`mode=chat`，可带多轮上下文）；无 key 或模型失败降级为 `mode=rule` / `mode=mock` 并如实标注，前端显示 `degraded` 与置信标签；回答可「采纳/存疑」写审计日志，模型输出仅作辅助决策。

## 已知限制

- 账号 / 班组 / 字典维护集中在「系统管理」页（`/system`，需 `user:manage` / `dict:manage`，仅系统管理员有）；改角色或班组后需重新登录才生效（JWT 里带 role、teamId）；
- `/api/stats/*` 统一按 `days`（近 N 天、含今天）过滤：概览、故障原因、班组对比、趋势与导出口径一致；工作台固定看近 30 天，报表页可切 7/14/30 天；
- 告警/指标由北向接入口写入（`X-Alarm-Token`），无后台补录界面；`scripts/simulate-alarms.ps1` 与 `scripts/simulate-metrics.ps1` 为仿真推送脚本，不是常驻 SNMP 采集器；演示数据为仿真/种子数据；
- 资源粒度到站点/设备/连接/业务通道（通道为 A/Z 两端设备级台账），尚未拆分板卡、端口、光缆纤芯；OTDR、两票三制、巡检缺陷工单联动、SSE 流式会话、Docker 部署未实现；
- 检索是 BM25（中文 bigram + 查询侧同义词扩展），不是向量检索；知识库为 8 份 Markdown 共 36 条，可在 `/knowledge` 后台在线增删改（热重载清缓存），直接改磁盘文件后需重启 opsllm 并清 `netops:llm:*` 缓存；
- 智能服务需要 `opsllm/.env` 里的 `AI_API_KEY`：有 key 时问答、根因与巡检摘要走模型；没有 key 时按降级模式返回摘录/规则结果。

## 文档

| 文档 | 内容 |
|---|---|
| [docs1/05-开发进度与启动手册.md](docs1/05-开发进度与启动手册.md) | 当前进度、启动步骤、演示路径、验收记录 |
| [docs1/06-故障测试与模型评估报告.md](docs1/06-故障测试与模型评估报告.md) | 9 个故障场景结果、14 题问答评估与 RAG/无 RAG 对照、核心接口性能基准 |
| [docs1/07-知识库构建说明.md](docs1/07-知识库构建说明.md) | 语料清单、编写规范、检索/安全流程、在线后台维护与扩展 |
| [docs1/08-部署手册.md](docs1/08-部署手册.md) | Windows 本机部署、配置、构建、启停、升级与排错 |
| [netops/README.md](netops/README.md) | 启动/停止、端口、账号、仿真脚本、常见故障 |
| [netops/backend/ops/README-redis.md](netops/backend/ops/README-redis.md) | 键空间、限流规则、缓存失效、离线 Maven 构建与补丁流程 |
| [netops/opsllm/README.md](netops/opsllm/README.md) | 检索与根因的实现、配置项、降级矩阵、缓存 |
| [netops/frontend/opsfrontend/README.md](netops/frontend/opsfrontend/README.md) | 前端结构、路由与权限约定、构建 |
