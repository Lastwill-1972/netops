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
| admin | 系统管理员 | 全部（含统计报表、操作日志） |
| duty | 王值班 | 工作台 / 告警监控 / 工单管理 / 站点与设备 |
| leader | 李班组 | 同上 + 可派单 |
| engineer | 张检修 | 同上 + 可提交处理结果 |
| manager | 赵部门 | 统计报表 + 验收 |

## 排错

- **端口被占**：`start.ps1 -Restart`，或 `netstat -ano | findstr :5173` 找到 PID 后 `taskkill /PID <pid> /F`。
- **后端 90 秒没起来**：看 `.run\logs\backend.err.log`；最常见是 3306 没起，或者 jar 被换成没打补丁的版本。
- **前端起来了但接口 403**：后端 CORS 只放行 `localhost:5173` 与 `127.0.0.1:5173`，别用别的端口直连 8080；vite 的代理已经去掉 Origin 头。
- **页面能开但没数据**：确认 8081 的 `/health` 里 `llm` 与 `cache` 字段；`llm=false` 是没读到 `.env` 里的 key，服务本身是好的。
- 本机 `Get-NetTCPConnection` 在受限终端里会「拒绝访问」，脚本用 `netstat -ano` 代替；vite 只监听 `::1`，所以端口探测同时试 `127.0.0.1` 和 `::1`。
