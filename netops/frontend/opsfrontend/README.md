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
| `/login` | 登录 | `views/LoginView.vue` | 图形验证码（点击换图）、注册弹窗 | — |
| `/dashboard` | 工作台 | `views/DashboardView.vue` | 5 格 KPI、6 个快捷入口、最近告警、待派单工单 | 登录 |
| `/alarms` | 告警监控 | `views/AlarmsView.vue` + `views/alarms/RcaDrawer.vue` | 级别/状态/设备/编号筛选、行内建单、根因抽屉、问 AI | `alarm:view` |
| `/tickets` | 工单管理 | `views/TicketsView.vue` | 状态/关键字筛选、详情抽屉、派单/提交/验收/驳回（按后端 `actions` 渲染） | `ticket:view` |
| `/assets` | 站点与设备 | `views/AssetsView.vue` | 站点 CRUD、设备 CRUD、xlsx 模板与批量导入 | `site:view` |
| `/reports` | 统计报表 | `views/ReportsView.vue` + `views/reports/TrendChart.vue` | 7/14/30 天趋势（手写 SVG）、故障原因占比、班组对比、导出 xlsx | `stat:view` |
| `/logs` | 操作日志 | `views/LogsView.vue` | 按模块筛选的审计流水 + 数据结构概览 | `user:manage` |

## 演示账号

密码统一 `123456`，由后端 `netops/sql/schema.sql` 种入。

| 账号 | 角色 | 姓名 | 能看到的菜单 |
| --- | --- | --- | --- |
| `admin` | 系统管理员 | 系统管理员 | 全部 6 项 |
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
  api/endpoints.js    按后端控制器分组：authApi/alarmApi/ticketApi/siteApi/deviceApi/statsApi/metaApi/logApi/aiApi
  stores/auth.js      token、用户、perms、hasPerm
  router/index.js     路由 + 守卫（requiresAuth / meta.perm）
  layouts/AppShell.vue  玻璃侧栏 + 顶栏 + 内容区 + AI 抽屉
  components/         AppIcon / KpiCard / LevelTag / StatusTag / PagerBar / BaseModal / BaseDrawer / PageHead / EmptyState / ToastHost / AiDrawer
  composables/        usePager / useDict / useToast / useDirectory / useAiDrawer
  views/              LoginView / DashboardView / AlarmsView / TicketsView / AssetsView / ReportsView / LogsView
  styles/             tokens.css（设计令牌 + 玻璃组件类）、app.css（弹层/抽屉/表单等应用级样式）
```

## 与后端的约定

- 所有接口返回 `{ code, msg, data }`，`code === 0` 为成功；分页返回 `{ total, page, size, list }`。
- 鉴权头 `Authorization: Bearer <JWT>`，有效期 8 小时；401 时前端清 token 并回 `/login`（提示「登录已过期」）。
- 时间统一 `yyyy-MM-dd HH:mm:ss`（Asia/Shanghai），前端 `src/utils/format.js` 里的 `fmtTime` 做了兼容（后端正则序列化会带 `T`）。
- 状态是后端枚举而不是字典：工单 `PENDING_DISPATCH / PROCESSING / PENDING_ACCEPT / CLOSED`，告警 `NEW / TICKETED / IGNORED`。
- 工单可执行动作以 `GET /api/tickets/{id}` 返回的 `actions[]` 为准，前端只渲染后端给的动作，不自己判断角色。

## 已知后端缺口（前端已按降级处理）

1. **没有成员目录接口**：派单弹窗里的「处理人」只能填用户 ID（界面已注明）。种子账号 id：1 王值班 / 2 李班组 / 3 张检修 / 4 系统管理员 / 5 赵部门。
2. **没有 `/api/users`**：界面上任何「选择处理人」的交互都无法做成下拉；`/api/stats/teams` 只在有 `stat:view` 时可用，无权限时前端回落到内置班组种子（传输班 1 / 电源班 2）。
3. `dicts/ALARM_STATUS`、`dicts/TICKET_STATUS`、`dicts/TEAM` 返回空数组——状态与班组展示一律走枚举映射和上面的回落。
4. `alarm_level` 只有 `CRITICAL / MAJOR / MINOR / WARNING`，没有 `INFO`；`alarm_type` 只接受字典里的 6 个码，否则后端 400。
5. 统计类接口（`/api/stats/*`、`/api/meta/stats`、`/api/op-logs`）需要 `stat:view` 或 `user:manage`，`duty/engineer` 访问会 403；工作台与报表对这些角色改用真实分页 total 或显示「无该指标」，不伪造数字。
6. **`/api/stats/overview` 忽略 `days` 参数**：`days=1 / 7 / 30` 返回同一组数（已实测），所以报表 KPI 标注为「全量口径」，只有 `/api/stats/trend` 真正按天返回点。
7. **`/api/stats/trend` 统计的是工单**（每日新建/闭环），不是告警数；报表卡名因此写「近 N 日趋势」而不是「告警趋势」。
8. `TicketDetail.actions` 的字段是 `{ code, name }`（不是文档里的 `actionCode/actionName`），前端两种都兼容。
9. AI 相关接口（`/api/ai/ask`、`/api/alarms/{id}/rca`）在 AI 服务（8081）未启动时返回 `mode: "offline"`、`degraded: true`、`evidence: []`、`confidence: null`；前端按降级态展示（顶部「离线降级」标签 + 明确告知「以下为后端降级结论」），不把降级包装成结论。
10. 导出接口同时给 `filename="ascii"` 与 `filename*=UTF-8''中文名`，浏览器选后者；前端 `src/api/http.js` 优先解析 `filename*`，否则中文文件名会退化成 `_____20261207.xlsx`。

## 常用验证

```powershell
# 取一个 token（Redis 里拿验证码答案）
$c=(Invoke-RestMethod http://127.0.0.1:8080/api/captcha).data
$code=((& 'D:\redis\redis-cli.exe' GET ("netops:captcha:"+$c.captchaKey)) -join '').Trim()
$b=@{username='admin';password='123456';captchaKey=$c.captchaKey;captchaCode=$code}|ConvertTo-Json -Compress
(Invoke-RestMethod http://127.0.0.1:8080/api/auth/login -Method Post -ContentType 'application/json' -Body $b).data
```

前端把 token 放在 `localStorage['ops.token']`，用户信息放 `localStorage['ops.user']`，手工塞值就能跳过登录页调试。
