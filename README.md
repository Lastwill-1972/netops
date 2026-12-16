# 电力通信运维平台 · netops

一个可运行的电力通信网运维系统：值班员接入告警 → 建单 → 派单 → 处理 → 验收闭环，
并带一个基于大模型的**规程问答（命中条款会标出处）**、**通用助手对话**与**告警根因分析**。前端、后端、智能服务三层都在本仓库，
本机一条命令拉起全部服务。

```
┌──────────────────────────┐     /api (vite proxy)      ┌───────────────────────────┐
│  前端 Vue 3 + Vite :5173  │ ─────────────────────────► │  后端 Spring Boot :8080    │
│  暗色玻璃设计系统           │ ◄───────────────────────── │  JWT + MyBatis-Plus        │
└──────────────────────────┘        Result<T> JSON      └─────────┬─────────────────┘
                                                                  │ MySQL 3306 / Redis 6379
                                                     REST /qa /rca│
                                                                  ▼
                                                       ┌───────────────────────────┐
                                                       │  opsllm :8081              │
                                                       │  LangChain 检索 + LangGraph │
                                                       │  根因（模型不可用即降级）     │
                                                       └───────────────────────────┘
```

## 功能

| 页面 | 路由 | 能力 |
|---|---|---|
| 值班员登录 | `/login` | 账号密码 + 图形验证码（Redis 存储，120 秒），失败 5 次锁 15 分钟 |
| 工作台 | `/dashboard` | 指标卡、快捷入口、最近告警、待派单工单；无统计权限时自动降级为真实计数 |
| 告警监控 | `/alarms` | 级别/状态/设备/编号筛选，行内建单，根因抽屉，问 AI |
| 工单管理 | `/tickets` | 状态流转抽屉：派单 / 提交 / 验收 / 退回，按后端 `actions` 决定能点哪些 |
| 站点与设备 | `/assets` | 双 tab 台账 CRUD、设备筛选、xlsx 模板下载与批量导入 |
| 统计报表 | `/reports` | 纯 SVG 趋势图、故障原因占比、班组对比、导出 xlsx |
| 操作日志 | `/logs` | 全站审计流水（模块/动作/操作人/IP） |

权限不是前端写死的菜单，而是后端 `/api/auth/me` 返回的 `perms` 列表：路由守卫先拦，
页面里再按 `hasPerm` 决定按钮渲染，所以直接敲 URL 会落到 `?denied=` 提示。

## 技术栈

- **前端**：Vue 3.5 + Vite 8 + vue-router + Pinia，全部手写 CSS（`src/styles/tokens.css` 是唯一材质层），无 UI 组件库
- **后端**：Spring Boot 4 + MyBatis-Plus + JWT + Spring Data Redis，83 个 Java 源文件
- **智能服务**：FastAPI + LangChain（BM25 条款召回 + 查询侧同义词扩展，检索不到时转通用助手对话）+ LangGraph（根因三段图），模型走 DeepSeek
- **存储**：MySQL 8（`netops/sql/schema.sql` 建表 + 种子数据）、Redis 7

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
| `admin` | 系统管理员 | 全部菜单（含统计报表、操作日志、系统管理） |
| `duty` | 王值班 | 工作台 / 告警 / 工单 / 站点，可建单 |
| `leader` | 李班组 | 加派单 |
| `engineer` | 张检修 | 加提交处理结果 |
| `manager` | 赵部门 | 统计报表 + 验收 |

手工分别启动、端口与排错见 **[netops/README.md](netops/README.md)**。

## 目录

```
netops/
├── frontend/
│   ├── opsfrontend/        Vue 3 应用（src/views 八个页面、src/components 公共组件）
│   └── design/             设计样张：legacy/ 各风格探索、newage/ 暗色玻璃原型
├── backend/ops/            Spring Boot 服务（README-redis.md 讲 Redis 与构建方式）
├── opsllm/                 LangChain/LangGraph 智能服务（README.md 有降级矩阵）
├── scripts/                工具脚本：simulate-alarms.ps1 网管告警模拟器 + devices.json 设备清单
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
- **Redis 的四种用法**：验证码、告警去重、字典/站点/概览缓存（版本号失效，写入即 bump）、登录失败限流；
  全部 try/catch 包着，Redis 挂掉只降级不影响接口。
- **AI 一定不 500**：模型超时、无 key、检索不中，都不会报错——规程检索命中走 RAG（`mode=llm`，带条款出处）；检索不到时转通用助手对话（`mode=chat`，可结合最近几轮上下文，不带出处）；无 key 或模型失败分别降级成 `mode=rule` / `mode=mock` 并如实标注，
  前端把 `degraded` 标签显示出来，而不是假装给出了结论。

## 已知限制

- 账号 / 班组 / 字典维护集中在「系统管理」页（`/system`，需 `user:manage` / `dict:manage`，仅系统管理员有）；改角色或班组后需重新登录才生效（JWT 里带 role、teamId）；
- `/api/stats/*` 统一按 `days`（近 N 天、含今天）过滤：概览、故障原因、班组对比、趋势与导出口径一致；工作台固定看近 30 天，报表页可切 7/14/30 天；
- 告警只能用北向接入口 `POST /api/alarms/ingest` 写入（`X-Alarm-Token` 口令），没有后台补录界面；`netops/scripts/simulate-alarms.ps1` 是配套的网管告警模拟器，可按需灌入一批贴近真实设备的告警（用法见 [netops/README.md](netops/README.md)「模拟网管告警」）；
- 检索是 BM25（中文 bigram，加查询侧口语→书面词同义词扩展），不是向量检索；规程里没写的主题会返回「资料里没有相关规定」；
- 智能服务需要 `opsllm/.env` 里的 `AI_API_KEY`：有 key 时规程问答、通用对话、根因分析都走模型；没有 key 时问答退化为原文摘录 / 「资料里没有相关规定」，根因退化为规则打分。

## 文档

| 文档 | 内容 |
|---|---|
| [netops/README.md](netops/README.md) | 启动/停止、端口、账号、常见故障 |
| [netops/backend/ops/README-redis.md](netops/backend/ops/README-redis.md) | 键空间、限流规则、缓存失效、离线 Maven 构建与补丁流程 |
| [netops/opsllm/README.md](netops/opsllm/README.md) | 检索与根因的实现、配置项、降级矩阵、缓存 |
| [netops/frontend/opsfrontend/README.md](netops/frontend/opsfrontend/README.md) | 前端结构、路由与权限约定、构建 |
