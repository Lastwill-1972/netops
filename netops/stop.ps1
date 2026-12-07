# 停止 netops 的应用进程（MySQL / Redis 默认不动，加 -IncludeInfra 才停）
param([switch]$IncludeInfra)
$ErrorActionPreference = "Continue"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Run  = Join-Path $Root ".run"

function Get-PortPids([int]$Port) {
  $found = @()
  foreach ($l in (netstat -ano | Select-String (":" + $Port + "\s+"))) {
    $f = ($l.Line.Trim() -split "\s+")
    if ($f.Count -ge 5 -and $f[3] -eq "LISTENING") { $found += [int]$f[4] }
  }
  return ($found | Sort-Object -Unique)
}

foreach ($port in 5173, 8081, 8080) {
  $pids = Get-PortPids $port
  if (-not $pids) { Write-Host ("  " + $port + " 没在监听") -ForegroundColor DarkGray; continue }
  foreach ($p in $pids) {
    try { Stop-Process -Id $p -Force -ErrorAction Stop; Write-Host ("  已停止 " + $port + " -> PID " + $p) -ForegroundColor Green }
    catch { Write-Host ("  停不掉 PID " + $p + "（可能需要管理员）: " + $_.Exception.Message) -ForegroundColor Red }
  }
}

Get-ChildItem $Run -Filter "*.pid" -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue

if ($IncludeInfra) {
  try { Get-Service -Name "MySQL*" | Stop-Service -Force; Write-Host "  MySQL 已停止" -ForegroundColor Green } catch { Write-Host ("  MySQL 停止失败: " + $_.Exception.Message) -ForegroundColor Red }
  try { & "D:\redis\redis-cli.exe" shutdown nosave | Out-Null; Write-Host "  Redis 已停止" -ForegroundColor Green } catch { Write-Host "  Redis 停止失败" -ForegroundColor DarkYellow }
}

Write-Host ""
Write-Host "完成。" -ForegroundColor Cyan
