# 交接文档 · netops（电力通信运维平台）

> 写给下一位接手的人（Codex / Gemini / 任何人）。本文件只讲**怎么接手**，不讲功能细节；
> 功能与运行说明在 `README.md`、设计取舍在根 `README.md` 的「几个设计上的选择」。
> 初版生成于 2026-12-08，对应提交 `84074a5`（分支 `main`）；**2026-12-16 收尾更新**：原 §6 的 TODO 已全部处理；
> **2026-12-17 续作更新**：监测中心、网络拓扑、巡检计划与摘要、AI 安全层/置信度/人工审核、故障与问答评估已完成，详情见 §4.1。
> **2026-12-17 第二轮续作（当前最新）**：补齐业务通道台账、故障影响范围估计、巡检执行记录、知识库后台管理与接口性能基准，共 15 张表、登录 + 11 个业务页面，详情见 §4.1.1。历史内容保留在原处，过时处已就地标注或由新章节覆盖。

---

## 1. 一句话现状

三层服务（Vue3 前端 / Spring Boot 后端 / LangChain 智能服务）**全部打通并联调通过**，一键脚本能冷启动。
2026-12-16 收尾后：**系统管理（用户 / 班组 / 字典）已补齐、库里是逼真的模拟网管告警、联调探针账号已清空、换说法提问能召回规程**。
2026-12-17 续作后：**已补齐监测中心（指标时序/阈值预警/链路质量）、网络拓扑、巡检计划与巡检报告摘要、AI 安全层（脱敏/注入拦截/置信度/人工审核），并完成故障测试 9/9 与问答评估（RAG vs 无 RAG），项目已对照任务书补齐主要功能缺口**。同日第二轮续作再补：**业务通道台账与拓扑页维护、告警影响范围估计、巡检执行记录、知识库后台在线管理（热重载）、接口性能基准（核心接口均值 15~36ms）**。仍可选的增强：向量检索、板卡/端口/光缆 OTDR、Docker 部署、论文材料流程（见 §6.3）。

```
仓库根  D:\Paper\            ← git 仓库，remote: https://github.com/Lastwill-1972/netops
工程    D:\Paper\netops\
  frontend\opsfrontend\     Vue3 + Vite，5173（登录 + 11 个业务页面，SVG 图表，无 Element/ECharts）
  backend\ops\             Spring Boot 4，8080（产物 target\ops-0.0.1-SNAPSHOT.jar）
  opsllm\                  FastAPI + LangChain/LangGraph，8081（36 条语料 + 安全层 + 巡检摘要 + 知识库管理）
  scripts\                 simulate-alarms.ps1、simulate-metrics.ps1、run-fault-tests.ps1、evaluate-qa.py、bench-api.py 及结果
  sql\schema.sql           建表 + 种子数据（15 张表）
  start.ps1 / stop.ps1     一键启停
```

## 2. 接手第一件事（按顺序，别跳）

1. 读根 `README.md`（架构图、页面功能表、五个账号、设计取舍、已知限制）与 `docs1\05-开发进度与启动手册.md`（当前进度与验收）。
2. 读 `netops\README.md`（启动/停止、端口、脚本、常见故障）。
3. 跑 `.\netops\start.ps1`，等它把 MySQL → Redis → 后端 8080 → opsllm 8081 → 前端 5173 全部拉起来。
   健康检查：`GET /api/ping`、`GET :8081/health`（应含 `"llm":true`、`"chat":true`、`"cache":true`、`"docs":8`、`"clauses":36`、`"kb_manage":true`、`"safety":["mask","injection_guard"]`、`"confidence":true`）、打开 <http://localhost:5173>。
4. 用 `admin / 123456` 登录（验证码是图片，必须人工看或读 Redis，见 §5）。

## 3. 这台机器的坑（不知道会浪费半天）

| 坑 | 表现 | 怎么办 |
|---|---|---|
| **Maven 不在 PATH**（2026-12-16 更新：本机其实装了 Maven，可离线打包） | 直接敲 `mvn` 不存在；`.\mvnw.cmd` 下载发行版被网络挡死 | 用 `D:\Maven\apache-maven-3.8.4\bin\mvn.cmd` 加 `-o -llr` 和项目内 `.m2repo` 离线打包，完整命令见 `netops\backend\ops\README-redis.md`「构建说明」；javac 打补丁仍作为兜底方案保留 |
| npm 缓存目录在沙箱外 | `npm install` / `npm run build` 直接 EPERM | 先设 `$env:npm_config_cache='D:\Paper\.npmcache'`（或 `--cache D:\Paper\.npmcache --registry https://registry.npmmirror.com`） |
| PowerShell 脚本编码 | 中文变乱码 + 一串 ParserError | `.ps1` 必须存成 **UTF-8 带 BOM**（`scripts\simulate-alarms.ps1` 已是 BOM） |
| 端口查询 | `Get-NetTCPConnection` 报「拒绝访问」 | 用 `netstat -ano` 解析 LISTENING 行取第 5 列 PID |
| vite 只监听 ::1 | 只测 `127.0.0.1` 会误判「没起来」并起第二个 dev server | 探活要同时试 `127.0.0.1` 和 `::1` |
| 进程树被杀 | 沙箱里跑脚本，命令返回时子进程一起消失 | 是工具沙箱行为；用户自己的控制台不会这样 |
| 后端 CORS | 换端口后浏览器 403 `Invalid CORS request` | 后端 `WebConfig.java` 只放行 `localhost:5173` / `127.0.0.1:5173`；`vite.config.js` 已 `strictPort:true` 并剔除 Origin 头，别改端口 |
| 打包时 jar 被占用 | `mvn package` 覆盖 `target\ops-0.0.1-SNAPSHOT.jar` 失败 | 先停掉 8080 上的旧进程再 package，然后重启；`start.ps1` 发现端口已在监听会直接沿用旧进程，不会帮你换新 jar |

## 4. 已经做完的（不用重做）

### 4.1.1 2026-12-17 第二轮续作补齐（当前最新）

- **业务通道台账**：`biz_channel` 表 + 5 条种子（CH-001..CH-005）；后端 `BizChannel`/`ChannelService`/`ChannelController` 提供 `GET/POST/PUT/DELETE /api/channels`（读 `device:view`，写 `device:edit`，审计模块 `channel`）；校验 A/Z 设备存在且不同、重要级别 `CRITICAL/MAJOR/MINOR`、状态 `NORMAL/DEGRADED/INTERRUPTED`、编号唯一。前端 `TopologyView.vue` 下方新增业务通道台账表格与新增/编辑/删除弹窗，KPI 增“5 条业务通道（中断 x 条）”。
- **告警影响范围估计**：`ImpactService` + `GET /api/alarms/{id}/impact`（`alarm:view`），以告警设备为源点按一跳拓扑返回受影响设备、直连/波及链路（带链路质量）、受影响业务通道；实测 SDH-001 告警影响 2 台设备/2 条链路/3 条通道，PWR-001 为 1/0/0。前端 `RcaDrawer.vue` 与根因并行请求（`Promise.allSettled`，影响范围失败不阻塞根因），并修复 BaseDrawer 内根因定位块被 flex 压缩的问题（`.block/.evi` 加 `flex:0 0 auto`）。
- **巡检执行记录**：新增 `inspection_record` 表；`GET /api/inspections/records?planId=`（`alarm:view`）与 `POST /api/inspections/{id}/execute`（`alarm:confirm`）登记执行人/结果 `NORMAL|ABNORMAL`/摘要/异常描述（异常时必填）并按 `DAILY/WEEKLY/MONTHLY` 顺延 `nextRunDate`，计划 DTO 增加 `lastExecuteTime/lastResult`。前端 `InspectionView.vue` 增加“最近巡检”列、执行弹窗与下方执行记录表；实测 IP-001 执行后 `nextRunDate` 变为 2026-12-24、记录 1 条。
- **知识库后台管理**：opsllm 新增 `app/kb.py` 与 `GET/PUT/DELETE /kb/documents*`（文件名白名单、至少一条“第X条”条款、保存后 `qa_service.reload()` 热重载并清 `netops:llm:*` 缓存、删除移入 `data/_trash/<时间戳>-<name>`），`/health` 增 `docs`/`kb_manage` 并升至 2.1.0；后端 `KbClient`/`KbService`/`KbController` 代理 `/api/kb/documents*`（需 `dict:manage`，审计模块 `kb`）；前端新增 `KnowledgeView.vue`（`/knowledge`，管理员菜单），支持编辑、新建、保存热重载、删除二次确认、未保存提醒。注意：Windows 下 `data/regulations` 目录 ACL 可能使 Python `unlink` 静默失败，故删除采用移入 `_trash` 备份；`data/_trash` 为运行期目录不提交。
- **接口性能基准**：新增 `scripts/bench-api.py`（自动验证码登录 admin，采样核心接口）并产出 `scripts/bench-result.json`：告警分页 avg 28.3/P95 35.8ms，监测概览 35.5/50.6ms，拓扑 27.9/35.1ms，业务通道 15.6/28.5ms，巡检计划 15.2/30.8ms，影响范围 29.0/39.6ms，知识库列表 23.1/32.1ms，巡检摘要 avg 1497.1ms。
- **文档同步**：`docs1/01~08`、根 `README.md`、`netops/README.md`、`opsllm/README.md`、`frontend/opsfrontend/README.md` 均已更新到“15 表 + 登录/11 业务页 + 上述新能力”的状态。
- **遗留清理**：测试产生的回收文件 `opsllm/data/_trash/*` 不纳入提交；本轮改动提交到 `main` 并推送 GitHub。

### 4.1 2026-12-17 续作补齐（上一轮，仍有效）

- **监测中心（`/monitor`，`alarm:view`）**：新增 `mon_metric` 时序表（实测 3234 条 24h 采样、6 设备均有指标）与 `mon_metric_rule` 7 条阈值规则；后端 `MetricController`（`/api/metrics/ingest|overview|latest|series|rules|link-quality`）与 `TopologyController`（`/api/topology`）；`simulate-metrics.ps1` 生成 24h 仿真数据并触发性能越限告警（PWR-001/OLT-001/SDH-001/SW-001/RT-001，复用 5 分钟去重与紧急自动建单）；链路质量 L-001=94 优、L-002=16 差、L-003=63 中；前端 `MonitorView.vue` 含 KPI、SVG 指标时序与阈值线、阈值规则表、设备最新指标卡、链路质量表及「巡检摘要」弹窗。
- **网络拓扑（`/topology`，`device:view`）**：`TopologyView.vue` 按站点分列展示设备节点、运行状态、未闭环告警角标、链路质量着色与标签、设备详情与最新指标/关联链路。
- **巡检计划（`/inspections`，读 `alarm:view`/写 `alarm:confirm`）**：`inspection_plan` 表 + 3 条种子；后端 `InspectionService`/`InspectionController` 提供列表/新增/修改/删除并写审计日志；前端 `InspectionView.vue` 支持周期、下次巡检日期、负责人、状态与逾期提示，表格窄屏横向滚动。
- **巡检报告摘要**：opsllm 新增 `/inspection-summary`（`app/summary.py`），后端 `POST /api/ai/inspection-summary?hours=` 汇总设备指标、链路质量与告警事实交模型生成三段式摘要；模型不可用时降级为数据摘录；前端监测中心可打开摘要弹窗，标注“模型输出仅作辅助决策”。
- **AI 安全与可信（`opsllm/app/safety.py` 等）**：
  - 提示词注入检测：命中返回 `mode=guard`、`confidence=0`、不调用模型（页面显示单个「安全拦截」标签）；各系统提示词声明输入不可信。
  - 敏感信息脱敏：手机号 `138****5678`、18 位身份证保留前 4 后 4、邮箱首字符打码；`history` 同样脱敏，脱敏后文本才进入检索、缓存与提示词。
  - 置信度：`/api/ai/ask` 返回 `confidence`（RAG 0.55+分/60 上限 0.95；chat 0.5；rule 0.2；mock 0.1~0.3；guard 0），前端抽屉展示高/中/低标签与百分比。
  - 人工审核：回答下「采纳/存疑」调用 `POST /api/ai/feedback`，写入 `sys_op_log`（模块 `ai`，动作 `review`）。
  - 语料从 19 条扩至 36 条（8 份文件：新增 SDH 设备手册 4 条、交换机路由器手册 4 条、3 个历史案例各 3 条）。
- **故障测试与问答评估**：`scripts/fault-scenarios.json` + `run-fault-tests.ps1` 9/9 通过（`fault-test-result.json`）；`scripts/eval-dataset.json` + `evaluate-qa.py` 14 题评估（`eval-result.json`）：RAG 来源命中 10/10、引用合法 10/10、关键词覆盖 0.9667 vs 无 RAG 0.3834、RAG 平均时延 1059.2ms vs 无 RAG 1448.9ms；chat 2/2、guard 1/1、privacy 1/1。报告见 `docs1\06-故障测试与模型评估报告.md`、`docs1\07-知识库构建说明.md`、`docs1\08-部署手册.md`。
- **文档同步**：`docs1\01~05`、`docs1\06~08` 已更新到 2026-12-17 状态；`README.md`、`netops\README.md`、`opsllm\README.md`、`frontend\opsfrontend\README.md` 已补充新页面/接口/脚本说明。

### 4.2 2026-12-16 及之前（历史记录，仍有效）

- **前端页面**（2026-12-16 时为八页）：登录 / 工作台 / 告警 / 工单 / 站点设备 / 统计报表 / 操作日志 / 系统管理（`/system`，仅 `user:manage` 可见）+ AI 抽屉与根因抽屉；2026-12-17 新增监测中心、网络拓扑、巡检计划后共登录 + 10 个业务页面；第二轮续作新增知识库页（`/knowledge`，仅 `dict:manage`），共登录 + 11 个业务页面。
  菜单按后端 `perms` 过滤，路由守卫先拦，`npm run build` 通过并按页拆包。
- **后端 Redis**：验证码、告警去重、字典/站点/概览缓存（版本号失效）、登录失败限流（5 次锁 15 分钟，返回 429）。
- **opsllm**：LangChain 原生结构 + LangGraph 三节点根因图 + Redis 结果缓存（只缓存 `mode=llm`）。
  三条降级路径（无 key / 模型超时 / 检索不中）都实测过，**不会 500**，前端会显示 `degraded` 标签。
- **一键启停**：`start.ps1` / `stop.ps1` / `start.cmd` / `stop.cmd`，带逐段健康检查。
- **代码已推 GitHub**：`main` 分支（2026-12-16 收尾后的改动见 `git log`）。
- **2026-12-16 补齐（原 §6 TODO）**：
  - **系统管理**：后端 `UserController(/api/users)`、`TeamController(/api/teams)`、`DictController(/api/dicts)`、重写 `DictService`、新增 `UserService` / `TeamService` 及 DTO；前端 `SystemView.vue`（用户 / 班组 / 字典三个 tab）、`/api/users/options` + `/api/teams/options` 开放给有 `ticket:view` 的账号，派单弹窗改用真实班组与人员下拉。写操作都记操作日志（模块 user / team / dict）。
  - **虚拟字典**：`GET /api/meta/dicts/{ALARM_STATUS|TICKET_STATUS|TEAM|...}` 对这三类不再返回空数组——前两类按状态枚举、`TEAM` 按 `sys_team` 当前行生成（`MetaController`）。
  - **统计口径**：`/api/stats/overview` 已按 `days` 过滤；工作台统一看近 30 天（文案已同步），报表页可切 7 / 14 / 30 天并标注「近 N 天口径 · 告警 X 条」。
  - **告警模拟器**：`netops\scripts\simulate-alarms.ps1`（`-Count` / `-IntervalMs` / `-DryRun` / `-Loop` / `-AlarmToken` / `-BaseUrl`）+ `devices.json`（6 台在运设备 + 各自可发生的告警类型与级别），按设备类型生成合理告警文案；已用它推送 14 条（6 条 CRITICAL 自动建单、0 失败、0 去重），并额外用一条验证了 5 分钟去重窗口会按重复拦下。
  - **探针账号清理**：联调遗留的 12 个 DUTY 探针账号（`probe3317`、`probe883`、`cs641`、`vx43956`、`fx16715`、`lastwill01` 等）已逻辑删除；库里只剩 5 个演示账号（admin / duty / leader / engineer / manager）。当前数据量：告警 27、工单 14（待派单 12 / 处理中 1 / 已关闭 1）、站点 5、设备 7、班组 2 启用、字典 30、用户 5。
  - **检索增强**：`opsllm/app/retriever.py` 增加查询侧同义词扩展 `SYNONYMS`（掉线/断线/失联/退服→离线、断电/停电/市电→失电/交流输入、环回/自环→环路、光衰→光功率、坏了/损坏→故障、多久→时限 等，只扩查询不动索引）；《光传输设备故障处理规程》补了「第七条 环路风暴处置」（条款 18→19）。实测 `/qa`「端口环回导致广播风暴怎么处理」→ 命中第七条，`mode=llm`；「设备掉线了怎么办」→ 命中第四条 设备离线处置；「今天天气怎么样」→ `rule` / `hit=false`。
  - **前端卡片布局修复**：KPI 摘要改响应式网格（去掉横向滚动条）、统计卡横向轨道移出 `overflow:hidden` 裁切容器并留出阴影空间、取消密集卡片的悬浮位移大阴影、窄屏表格改为卡片内横向滚动（390px 无整页横向溢出）。
  - **智能问答双模式（2026-12-16 晚补充）**：`opsllm/app/qa.py` 把问答拆成两条路径——检索命中走原规程 RAG（`mode=llm`，带条款出处和引用校验）；未命中时不再直接回「资料里没有相关规定」，只要配置了模型 key 就走通用助手对话链（`mode=chat`，`prompts.CHAT_PROMPT`，可带最近几轮 `history`），无 key 时才回退 `rule`。请求 `QaRequest` 新增可选 `history: [{role, content}]`；后端 `AiAskReq` 同步加 `history`（`AiService.sanitizeHistory` 截最近 12 条、单条 1000 字、角色只认 user/assistant），`/api/ai/ask` 兼容不传 history 的旧请求；`/health` 新增 `"chat": true`。前端 `AiDrawer.vue` 自动带最近 8 条历史、区分展示「命中知识库 / 规程问答」与「通用对话」标签、加「清空对话」与通用示例问题。实测：`你好，你是谁？` → chat；`我今天心情有点差，陪我聊两句` → chat；带上下文追问「我刚才说我叫什么？在哪个城市？」→ 答出小陈/成都；`光模块收光功率过低怎么处理`、`端口环回导致广播风暴怎么处理` → 仍 llm + 出处；无 key 单测未命中 → rule。
  - **文档**：根 `README.md`、`netops/README.md`（新增「模拟网管告警」）、`backend/ops/README-redis.md`（离线 Maven 构建说明）、`opsllm/README.md`、`frontend/opsfrontend/README.md` 均已同步。

## 5. 常用操作

```powershell
# 取 token（自动化调试用；验证码答案存在 Redis）
$c=(Invoke-RestMethod http://127.0.0.1:8080/api/captcha).data
$code=((& 'D:\redis\redis-cli.exe' GET ("netops:captcha:"+$c.captchaKey)) -join '').Trim()
$b=@{username='admin';password='123456';captchaKey=$c.captchaKey;captchaCode=$code}|ConvertTo-Json -Compress
$d=(Invoke-RestMethod http://127.0.0.1:8080/api/auth/login -Method Post -ContentType 'application/json' -Body $b).data
$d.token

# 前端调试绕过登录：浏览器里种 localStorage
# localStorage['ops.token'] = <token>  ；localStorage['ops.user'] = /api/auth/me 的 data JSON（必须带 perms，否则菜单与接口按无权限处理）

# 离线重新打包后端（在 D:\Paper\netops\backend\ops 下，先停 8080 旧进程）
$env:JAVA_HOME='D:\TemurinJDK'
& 'D:\Maven\apache-maven-3.8.4\bin\mvn.cmd' '-DskipTests' '-Dmaven.repo.local=D:\Paper\netops\backend\ops\.m2repo' '-o' '-llr' package

# 构建前端
Set-Location D:\Paper\netops\frontend\opsfrontend; $env:npm_config_cache='D:\Paper\.npmcache'; npm run build

# 模拟网管推告警（更多参数见 netops\README.md）
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\scripts\simulate-alarms.ps1

# 指标时序仿真（24h、30 分钟粒度，经 /api/metrics/ingest 写入并触发阈值告警）
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\scripts\simulate-metrics.ps1

# 故障场景测试（重跑前清 netops:alarm:dedupe:* 或等 5 分钟）
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\scripts\run-fault-tests.ps1

# 问答评估（在 opsllm 目录下；脚本自动清 netops:llm:* 缓存）
Set-Location D:\Paper\netops\opsllm
.\.venv\Scripts\python.exe ..\scripts\evaluate-qa.py --out ..\scripts\eval-result.json

# 接口性能基准（自动验证码登录 admin）
.\.venv\Scripts\python.exe ..\scripts\bench-api.py --out ..\scripts\bench-result.json
```

密码统一 `123456`：`admin` / `duty` / `leader` / `engineer` / `manager`（角色与可见菜单见根 README）。

## 6. 原 TODO 的收尾状态（2026-12-16）

### 6.1 高优先级 —— 已完成
- ~~**接入真实告警数据**~~：已用 `netops\scripts\simulate-alarms.ps1` 按 6 台在运设备的真实台账推送 14 条贴近真实设备的告警（并验证去重窗口、自动建单、待处理确认），告警页/工作台/报表均显示正常。
  接入口不变：`POST /api/alarms/ingest`，头 `X-Alarm-Token: netops-alarm-ingest-token-2026`，`alarm_level` 只认 `CRITICAL/MAJOR/MINOR/WARNING`，`alarm_type` 只认字典 6 个码，同设备同类型 5 分钟去重窗口（去重键按分钟分桶，Redis `setIfAbsent`）。
- ~~**班组成员目录接口**~~：已补 `GET /api/users/options?teamId=`、`GET /api/teams/options`（后端 `UserController` / `TeamController`，`ticket:view` 或 `user:manage` 可取），派单弹窗为「班组下拉 + 处理人下拉（按班组过滤启用账号）」。

### 6.2 已知但没修的 —— 现状
| 项 | 现状（2026-12-16） | 位置 |
|---|---|---|
| `/api/stats/overview` 忽略 `days` | **已修**：按 `days` 过滤，`days=1/7/30` 分别统计；工作台固定 30 天，报表页可切并标「近 N 天口径」 | 后端 `StatsService` |
| `/api/stats/trend` 统计工单 | 保持设计：统计的是工单新建/闭环，前端卡名写「近 N 日趋势」 | 前端 `ReportsView.vue` |
| `TicketDetail.actions` 字段是 `{code,name}` | 未改字段，与文档的 `actionCode/actionName` 不一致，前端已兼容两种 | 后端 `TicketDetail` |
| 导出双文件名 | 未改，同时给 `filename` 和 `filename*`，前端优先解析 `filename*` | `src/api/http.js` |
| `dicts/ALARM_STATUS`、`TICKET_STATUS`、`TEAM` 空数组 | **已修**：`MetaController` 按枚举 / 班组表虚拟返回同结构字典，不再是空数组 | 后端 `MetaController` |

完整 10 条说明在 `netops\frontend\opsfrontend\README.md`「已知后端缺口」。

### 6.3 低优先级
- ~~BM25 换说法召不回~~：**已改善**——`opsllm/app/retriever.py` 加了查询侧同义词扩展 `SYNONYMS`，并补齐《光传输设备故障处理规程》第七条 环路风暴处置；实测「设备掉线了怎么办」「端口环回导致广播风暴怎么处理」都能命中正确条款。仍是关键词召回（中文 bigram），未引入向量嵌入；如果再遇到召不回的说法，往 `SYNONYMS` 加一条口语→书面词映射即可，想质变再换嵌入检索。
- 论文材料目录 `论文需要的文件/` 只是随仓库提交，与运行无关，**仍未接入任何流程**（如需可另做一个资料索引/检索，不属于平台运行链路）。
- ~~数据库里联调遗留的探针账号~~：**已清**（12 个，逻辑删除），现只剩 5 个演示账号。

## 7. 不要做的事

1. **不要裸跑 `mvn` / `.\mvnw.cmd`**（不在 PATH、wrapper 联网会被挡）；要打包后端用 §5 的离线 Maven 命令（`-Dmaven.repo.local=...` 必须整段加引号，`-o -llr` 不能省），并先停掉 8080 的旧进程。改完记得重启并验 `/api/ping`。
2. **不要把 `.env` 提交**（`netops\opsllm\.env` 里有 DeepSeek key，已在 .gitignore 里）。
3. **不要把 AI 的降级结果包装成结论**。降级时必须显示 `mode`/`degraded`，这是这个项目明确的取舍。
4. **不要给指标编数字**。无权限或接口缺字段时，现在显示「—」或「无该指标」，保持这个做法。
5. **不要改 vite 端口**（后端 CORS 白名单写死 5173），要改端口得同时改后端 `WebConfig.java` 并重新打包。
6. **不要随手删 `sys_dict` / `sys_team` 的现有数据**：字典是业务页的中文标签来源，班组被工单引用后不可删。

## 8. 文档地图

| 文档 | 什么时候看 |
|---|---|
| `README.md`（仓库根） | 第一次接手：架构、功能、账号、设计取舍、已知限制 |
| `netops\README.md` | 启动/停止、端口、演示账号、模拟网管告警、排错 |
| `netops\backend\ops\README-redis.md` | 改后端 / 动 Redis / 离线 Maven 构建与补丁流程 |
| `netops\opsllm\README.md` | 动检索、同义词表、根因图、降级逻辑 |
| `netops\frontend\opsfrontend\README.md` | 动前端：路由表、权限矩阵、系统管理页、已知后端缺口 |
| `netops\scripts\` | 仿真、故障测试、问答评估与接口基准脚本及结果 JSON（`devices.json`、`fault-scenarios.json`、`eval-dataset.json`、`bench-result.json`） |
| `docs1\01~08` | 需求分析、数据库、接口、架构、开发进度与验收、故障/评估与性能报告、知识库构建说明、部署手册（均已按 2026-12-17 两轮续作更新） |
| `docs1\06-故障测试与模型评估报告.md` | 9 个故障场景结果、14 题问答评估汇总、RAG/无 RAG 对照、核心接口性能基准 |
| `docs1\07-知识库构建说明.md` | 语料清单、文档规范、检索/安全流程、知识库后台在线维护与扩展 |
| `docs1\08-部署手册.md` | Windows 本机部署、配置、构建、启停、升级、排错与生产化注意事项 |
| `netops\frontend\design\` | 设计样张（legacy 探索稿 + newage 暗色玻璃原型），**不进主链路** |

---

交接一句话：**服务能跑、核心业务闭环与监测/拓扑/巡检/AI 安全功能齐备、故障测试 9/9 与问答评估已产出、打包/构建/脚本命令都在 §5；先读根 README 与 docs1\05 再 `start.ps1`。**
## 交接补充（2026-12-16）：前端卡片布局冲突

> 状态：**已处理**。KPI 改响应式网格、统计卡横向轨道移出裁切容器并留出阴影空间、取消密集卡片悬浮位移与大阴影、主内容区单一纵向滚动、窄屏表格卡片内横向滚动；1440×900 与 390×844 视口实测无整页横向溢出。

### 用户当时的反馈

- 前端卡片之间仍然发生挤压、遮挡或视觉冲突，要求检查设计不足并提出解决方案。
- 视觉约束：保留黑色背景、反光玻璃质感；此前要求统计图采用近 30 日趋势图风格，统计卡片放大并可滚动。
- 用户此前还要求运维页面布局清晰、按钮排布合理、不同模块的卡片和图表风格统一。

### 上轮代码审查得到的风险点（历史记录）

- `.kpi-strip` 固定卡片宽度、横向溢出和滚动吸附，摘要指标会被隐藏。
- `ExpandableStatsChart.vue` 统计卡片轨道嵌在 `.lg` 玻璃容器内且自身横向滚动。
- `.lg` 使用 `overflow: hidden` 裁切内部内容，`.lg--float:hover` 抬升并加较大阴影，与内层滚动轨道叠加会裁掉阴影或视觉相撞。
- 仪表盘与报表页同时堆叠 KPI、趋势图和数据面板，固定高度与多层滚动加重拥挤感。

（以上问题已在 2026-12-16 的布局修复中处理，`ExpandableLineChart.vue` 已删除，由 `ExpandableStatsChart.vue` 承担统计卡轨道。）