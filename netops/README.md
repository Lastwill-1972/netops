# netops 本地运行手册

四个部件：MySQL(3306) / Redis(6379) / 后端 ops(8080) / opsllm(8081) / 前端(5173)。

## 一键启动

```powershell
# 双击也可以：start.cmd
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\start.ps1

.\start.ps1 -Restart      # 先把 5173/8081/8080 上的旧进程停掉再起
.\start.ps1 -NoBrowser    # 不自动开浏览器
.\stop.ps1               # 停三个应用，MySQL/Redis 不动（双击 stop.cmd 也行）
.\stop.ps1 -IncludeInfra # 连 MySQL 服务和 Redis 一起停
```

脚本会做这些事：确认 MySQL 服务（MySQL*）在跑、必要时启动 Redis、按需启动 jar / uvicorn / vite，
各自等健康检查通过（/api/ping、/health、首页 200）再往下走；已在监听的端口直接沿用，不会重复起。
PID 写进 `.run\*.pid`，日志写进 `.run\logs\`。

## 单独起（不用脚本）

```powershell
cd D:\Paper\netops\backend\ops;  & 'D:\TemurinJDK\bin\java.exe' -jar target\ops-0.0.1-SNAPSHOT.jar --server.port=8080
cd D:\Paper\netops\opsllm;       .\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8081
cd D:\Paper\netops\frontend\opsfrontend;  npm run dev
```

## 演示账号（密码都是 123456）

| 账号 | 姓名 | 能看到的菜单 |
|---|---|---|
| admin | 系统管理员 | 全部 11 个业务菜单（含监测中心、网络拓扑、巡检计划、知识库、系统管理、统计报表、操作日志） |
| duty | 王值班 | 工作台 / 告警监控 / 工单管理 / 站点与设备 |
| leader | 李班组 | 同上 + 可派单 |
| engineer | 张检修 | 同上 + 可提交处理结果 |
| manager | 赵部门 | 统计报表 + 验收 |

## 模拟网管告警

平台没有「手工补录告警」的界面，告警都走北向接入口 `POST /api/alarms/ingest`。`scripts\simulate-alarms.ps1` 模拟网管按真实设备往这个接口推送告警，设备清单在同目录 `devices.json`（设备编码、管理 IP、可发生的告警类型与级别），换设备时改这份文件即可。

```powershell
# 推送一批（默认 14 条，优先让「设备 + 告警类型」不重复；约三成是紧急告警，会自动建单）
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\scripts\simulate-alarms.ps1

.\scripts\simulate-alarms.ps1 -Count 25 -IntervalMs 200   # 指定条数与间隔（毫秒）
.\scripts\simulate-alarms.ps1 -DryRun                    # 只打印报文不发请求
.\scripts\simulate-alarms.ps1 -Loop -IntervalMs 15000    # 常驻演示：每 15 秒推一条，Ctrl+C 停止
```

- 口令默认用开发值 `netops-alarm-ingest-token-2026`，也可用 `-AlarmToken` 或环境变量 `NETOPS_ALARM_TOKEN` 覆盖；
- 告警级别只认 `CRITICAL / MAJOR / MINOR / WARNING`，类型只认 `LINK_DOWN / DEVICE_OFFLINE / POWER_FAULT / LOS / HIGH_TEMP / LOOP`；
- 同一设备同一类型 5 分钟内只收第一条（去重窗口，去重键按分钟分桶），重复的会在输出里标成「去重」；`CRITICAL` 会自动建一张待派单工单，其余级别进入「待处理」等值班员点「建单」；
- 单次推送结束后会打印「新接入 / 其中自动建单 / 去重 / 失败」汇总。

## 指标仿真、故障测试与问答评估

```powershell
# 指标时序仿真（默认 24 小时、30 分钟粒度，约 1700+ 采样点；经 /api/metrics/ingest 写入并触发阈值告警）
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\scripts\simulate-metrics.ps1

# 故障场景测试：9 个场景（自动建单/待确认/去重/环路/离线/电源/3 类非法输入），结果写 fault-test-result.json
powershell -ExecutionPolicy Bypass -File D:\Paper\netops\scripts\run-fault-tests.ps1

# 问答评估：14 题（RAG 10、chat 2、guard 1、privacy 1）+ 无 RAG 基线，结果写 eval-result.json
cd D:\Paper\netops\opsllm
.\.venv\Scripts\python.exe ..\scripts\evaluate-qa.py --out ..\scripts\eval-result.json

# 接口性能基准：自动登录 admin，采样核心接口，结果写 bench-result.json
.\.venv\Scripts\python.exe ..\scripts\bench-api.py --out ..\scripts\bench-result.json
```

- 指标仿真后可在前端「监测中心」「网络拓扑」查看 KPI、时序图、阈值规则、设备最新指标与链路质量；阈值越限复用告警 5 分钟去重与紧急自动建单。
- 重跑故障测试前清理 Redis `netops:alarm:dedupe:*` 或等 5 分钟窗口过期；问答评估脚本会自动清 `netops:llm:*` 缓存。
- 当前实测基线：故障测试 9/9 通过；RAG 来源命中 10/10、引用合法 10/10、关键词覆盖 0.9667 vs 无 RAG 0.3834、RAG 平均时延 1059.2ms；核心查询接口均值约 15~36ms（P95 < 51ms），巡检摘要（大模型）约 1.5s；详见 `docs1\06-故障测试与模型评估报告.md` 与 `scripts\bench-result.json`。
- 业务通道台账在「网络拓扑」页下方维护（`/api/channels`）；巡检执行记录在「巡检计划」页（`POST /api/inspections/{id}/execute`、`GET /api/inspections/records`）；知识库在线维护在「知识库」页（`/knowledge`，管理员）或 `/api/kb/documents`，保存/删除自动热重载并清缓存。

## 排错

- **端口被占**：`start.ps1 -Restart`，或 `netstat -ano | findstr :5173` 找到 PID 后 `taskkill /PID <pid> /F`。
- **后端 90 秒没起来**：看 `.run\logs\backend.err.log`；最常见是 3306 没起，或者 jar 被换成没打补丁的版本。
- **前端起来了但接口 403**：后端 CORS 只放行 `localhost:5173` 与 `127.0.0.1:5173`，别用别的端口直连 8080；vite 的代理已经去掉 Origin 头。
- **页面能开但没数据**：确认 8081 的 `/health` 里 `llm`、`chat`、`cache` 字段（`clauses` 应为 36、`docs` 应为 8、`kb_manage` 为 true、`safety` 含 `mask`/`injection_guard`）；`llm=false` 是没读到 `.env` 里的 key，服务本身是好的。
- **知识库保存 400 / 删除后文件仍在**：文件名需符合白名单且正文含至少一条「第X条」；删除为移入 `opsllm\data\_trash` 的软备份行为，属正常。
- **监测中心没有曲线**：运行 `scripts\simulate-metrics.ps1`，并确认采样时间落在页面所选 6/24/72 小时窗口内。
- **巡检摘要降级 / 问答被拦截**：模型超时或不可用时摘要返回数据摘录（`degraded=true`）；输入含“忽略指令/索要系统提示词”等注入语句会被 `mode=guard` 拒绝并显示“安全拦截”。
- 本机 `Get-NetTCPConnection` 在受限终端里会「拒绝访问」，脚本用 `netstat -ano` 代替；vite 只监听 `::1`，所以端口探测同时试 `127.0.0.1` 和 `::1`。
