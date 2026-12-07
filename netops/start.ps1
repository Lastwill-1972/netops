# netops 一键启动：MySQL / Redis / 后端 ops(8080) / opsllm(8081) / 前端(5173)
#   .\start.ps1                 启动（已在跑的会跳过）
#   .\start.ps1 -Restart        先把 5173/8081/8080 上的旧进程停掉再启动
#   .\start.ps1 -NoBrowser      不自动打开浏览器
param([switch]$Restart, [switch]$NoBrowser)

$ErrorActionPreference = "Continue"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Run  = Join-Path $Root ".run"
$Logs = Join-Path $Run "logs"
New-Item -ItemType Directory -Force -Path $Run, $Logs | Out-Null

$Java   = "D:\TemurinJDK\bin\java.exe"
$Jar    = Join-Path $Root "backend\ops\target\ops-0.0.1-SNAPSHOT.jar"
$Redis  = "D:\redis\redis-server.exe"
$VenvPy = Join-Path $Root "opsllm\.venv\Scripts\python.exe"
$Llm    = Join-Path $Root "opsllm"
$Web    = Join-Path $Root "frontend\opsfrontend"

function Say([string]$Text, [string]$Color = "Gray") { Write-Host $Text -ForegroundColor $Color }
function Head([string]$Text) { Write-Host ""; Write-Host $Text -ForegroundColor Cyan }
function Ok([string]$Text)   { Write-Host ("  [OK]   " + $Text) -ForegroundColor Green }
function Skip([string]$Text) { Write-Host ("  [SKIP] " + $Text) -ForegroundColor DarkYellow }
function Fail([string]$Text) { Write-Host ("  [FAIL] " + $Text) -ForegroundColor Red }

# 这个环境里 Get-NetTCPConnection 会「拒绝访问」，netstat 才靠得住；vite 只监听 ::1，两个地址都要试
function Test-Port([int]$Port) {
  foreach ($addr in @("127.0.0.1", "::1")) {
    $c = New-Object Net.Sockets.TcpClient
    try {
      $t = $c.ConnectAsync($addr, $Port)
      if ($t.Wait(400) -and $c.Connected) { return $true }
    } catch { } finally { try { $c.Dispose() } catch { } }
  }
  return $false
}

function Get-PortPids([int]$Port) {
  $found = @()
  foreach ($l in (netstat -ano | Select-String (":" + $Port + "\s+"))) {
    $f = ($l.Line.Trim() -split "\s+")
    if ($f.Count -ge 5 -and $f[3] -eq "LISTENING") { $found += [int]$f[4] }
  }
  return ($found | Sort-Object -Unique)
}

function Stop-Port([int]$Port) {
  $pids = Get-PortPids $Port
  if (-not $pids) { Say ("  " + $Port + " 上没有监听进程") "DarkGray"; return }
  foreach ($p in $pids) {
    try { Stop-Process -Id $p -Force -ErrorAction Stop; Say ("  已停止 " + $Port + " -> PID " + $p) "Gray" }
    catch { Say ("  停不掉 PID " + $p + "（可能需要管理员）: " + $_.Exception.Message) "Yellow" }
  }
}

function Wait-Url([string]$Url, [int]$Seconds) {
  $deadline = (Get-Date).AddSeconds($Seconds)
  while ((Get-Date) -lt $deadline) {
    try {
      $r = Invoke-WebRequest $Url -TimeoutSec 3 -UseBasicParsing -ErrorAction Stop
      if ($r.StatusCode -lt 500) { return $true }
    } catch { }
    Start-Sleep -Milliseconds 700
  }
  return $false
}

Head "netops 启动器"
Say ("  根目录: " + $Root)

if ($Restart) {
  Head "[0/5] 停止旧进程"
  foreach ($port in 5173, 8081, 8080) { Stop-Port $port }
  Start-Sleep -Seconds 2
}

# ---------- 1. 基础设施 ----------
Head "[1/5] MySQL 与 Redis"
$svc = Get-Service -Name "MySQL*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $svc) { Fail "没找到 MySQL 服务（服务名 MySQL*）" }
elseif ($svc.Status -ne "Running") {
  try { Start-Service $svc.Name; Start-Sleep -Seconds 2; Ok ("MySQL 已启动: " + $svc.Name) }
  catch { Fail ("MySQL 启动失败（需要管理员权限）: " + $_.Exception.Message) }
}
else { Ok ("MySQL 在跑: " + $svc.Name) }

if (Test-Port 6379) { Ok "Redis 在跑 (6379)" }
elseif (Test-Path $Redis) {
  Start-Process -FilePath $Redis -WorkingDirectory "D:\redis" -WindowStyle Hidden
  Start-Sleep -Seconds 2
  if (Test-Port 6379) { Ok "Redis 已启动 (6379)" } else { Fail "Redis 没起来，检查 D:\redis\redis-server.exe" }
}
else { Fail "找不到 D:\redis\redis-server.exe" }

# ---------- 2. 后端 ----------
Head "[2/5] 后端 ops (8080)"
if (Test-Port 8080) { Skip "8080 已有服务，沿用" }
elseif (-not (Test-Path $Jar)) { Fail ("找不到 jar: " + $Jar) }
elseif (-not (Test-Path $Java)) { Fail ("找不到 java: " + $Java) }
else {
  $out = Join-Path $Logs "backend.out.log"
  $err = Join-Path $Logs "backend.err.log"
  $p = Start-Process -FilePath $Java -ArgumentList @("-Dfile.encoding=UTF-8", "-jar", $Jar, "--server.port=8080") -WorkingDirectory (Join-Path $Root "backend\ops") -WindowStyle Hidden -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
  Set-Content -Path (Join-Path $Run "backend.pid") -Value $p.Id
  if (Wait-Url "http://127.0.0.1:8080/api/ping" 90) { Ok ("后端就绪 PID " + $p.Id) }
  else { Fail ("后端 90 秒没起来，看日志: " + $err) }
}

# ---------- 3. opsllm ----------
Head "[3/5] opsllm (8081)"
if (Test-Port 8081) { Skip "8081 已有服务，沿用" }
elseif (-not (Test-Path $VenvPy)) { Fail ("找不到 venv: " + $VenvPy) }
else {
  $out = Join-Path $Logs "opsllm.out.log"
  $err = Join-Path $Logs "opsllm.err.log"
  $p = Start-Process -FilePath $VenvPy -ArgumentList @("-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", "8081") -WorkingDirectory $Llm -WindowStyle Hidden -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
  Set-Content -Path (Join-Path $Run "opsllm.pid") -Value $p.Id
  if (Wait-Url "http://127.0.0.1:8081/health" 60) { Ok ("opsllm 就绪 PID " + $p.Id) }
  else { Fail ("opsllm 60 秒没起来，看日志: " + $err) }
}

# ---------- 4. 前端 ----------
Head "[4/5] 前端 Vue (5173)"
if (Wait-Url "http://localhost:5173/" 2) { Skip "5173 已有 dev server，沿用" }
else {
  if (-not (Test-Path (Join-Path $Web "node_modules"))) {
    Say "  node_modules 不存在，先装依赖（缓存目录 D:\Paper\.npmcache）..."
    $cp = Start-Process -FilePath "cmd.exe" -ArgumentList @("/c", "npm install --cache D:\Paper\.npmcache --registry https://registry.npmmirror.com") -WorkingDirectory $Web -WindowStyle Hidden -PassThru -Wait
    if ($cp.ExitCode -ne 0) { Fail ("npm install 失败，请进 " + $Web + " 手动执行") }
  }
  $out = Join-Path $Logs "vite.log"
  $p = Start-Process -FilePath "cmd.exe" -ArgumentList @("/c", "npm run dev > " + $out + " 2>&1") -WorkingDirectory $Web -WindowStyle Hidden -PassThru
  Set-Content -Path (Join-Path $Run "vite.pid") -Value $p.Id
  if (Wait-Url "http://localhost:5173/" 60) { Ok ("前端就绪 PID " + $p.Id) }
  else { Fail ("前端 60 秒没起来，看日志: " + $out) }
}

# ---------- 5. 汇总 ----------
Head "[5/5] 状态"
$checks = @(
  @{ n = "前端";   u = "http://localhost:5173";          t = "页面" },
  @{ n = "后端";   u = "http://127.0.0.1:8080/api/ping"; t = "接口" },
  @{ n = "opsllm"; u = "http://127.0.0.1:8081/health";   t = "接口" }
)
foreach ($c in $checks) { Write-Host ("  {0,-8} {1,-30} {2}" -f $c.n, $c.u, $c.t) -ForegroundColor Green }
foreach ($pair in @(@("MySQL", 3306), @("Redis", 6379))) {
  if (Test-Port $pair[1]) { Write-Host ("  {0,-8} 端口 {1} 已监听" -f $pair[0], $pair[1]) -ForegroundColor Green }
  else { Write-Host ("  {0,-8} 端口 {1} 未监听" -f $pair[0], $pair[1]) -ForegroundColor Red }
}

Say ""
Say "  演示账号（密码都是 123456）："
Say "    admin     系统管理员   全部菜单"
Say "    duty      王值班       工作台 / 告警 / 工单 / 站点（无统计、无日志）"
Say "    leader    李班组       可派单；engineer 张检修 可提交"
Say ""
Say ("  日志: " + $Logs)
Say "  停止: powershell -ExecutionPolicy Bypass -File .\stop.ps1"

if (-not $NoBrowser) { Start-Process "http://localhost:5173" }
