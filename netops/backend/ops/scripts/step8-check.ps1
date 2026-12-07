$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"
$token = "netops-alarm-ingest-token-2026"
$MYSQL = "C:\Program Files\MySQL\MySQL Server 9.7\bin\mysql.exe"
$env:MYSQL_PWD = "#698648Ab"

function Login($u) { (Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -ContentType "application/json" -Body (LoginBody $u "123456")).data.token }
function Call($method, $url, $token, $body, $headers) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  if ($headers) { $headers.GetEnumerator() | ForEach-Object { $h[$_.Key] = $_.Value } }
  $p = @{ Uri = "$base$url"; Method = $method; Headers = $h; SkipHttpErrorCheck = $true }
  if ($body -ne $null) { $p["ContentType"] = "application/json"; $p["Body"] = ($body | ConvertTo-Json -Depth 5) }
  $resp = Invoke-WebRequest @p
  $json = $resp.Content | ConvertFrom-Json
  return [pscustomobject]@{ status = [int]$resp.StatusCode; code = $json.code; msg = $json.msg; data = $json.data }
}
function Show($label, $r) {
  $d = if ($r.data) { ($r.data | ConvertTo-Json -Compress -Depth 6) } else { "" }
  if ($d.Length -gt 700) { $d = $d.Substring(0, 700) + "..." }
  Write-Host "$label => HTTP $($r.status) code=$($r.code) msg=$($r.msg) data=$d"
}
function Push($body) { (Call "Post" "/api/alarms/ingest" $null $body @{ "X-Alarm-Token" = $token }) }

$duty = Login "duty"; $leader = Login "leader"; $eng = Login "engineer"; $mgr = Login "manager"

$a = Push @{ alarmNo = "AL-T8-001"; deviceCode = "SDH-001"; alarmType = "LINK_DOWN"; alarmLevel = "CRITICAL"; content = "A" }
$b = Push @{ alarmNo = "AL-T8-002"; deviceCode = "SDH-002"; alarmType = "HIGH_TEMP"; alarmLevel = "MAJOR"; content = "B" }
$c = Push @{ alarmNo = "AL-T8-003"; deviceCode = "SW-001"; alarmType = "LOS"; alarmLevel = "MINOR"; content = "C" }
$d = Push @{ alarmNo = "AL-T8-004"; deviceCode = "PWR-001"; alarmType = "POWER_FAULT"; alarmLevel = "CRITICAL"; content = "D" }
$ta = $a.data.ticketId; $td = $d.data.ticketId
$tb = (Call "Post" "/api/alarms/$($b.data.alarmId)/confirm" $duty $null).data.id
$tc = (Call "Post" "/api/alarms/$($c.data.alarmId)/confirm" $duty $null).data.id
Write-Host "tickets A=$ta B=$tb C=$tc D=$td"

foreach ($t in @($ta, $tb, $tc, $td)) { Call "Post" "/api/tickets/$t/dispatch" $leader @{ teamId = 1; assigneeId = 3 } | Out-Null }
foreach ($t in @($ta, $tb, $tc)) { Call "Post" "/api/tickets/$t/submit" $eng @{ handleDesc = "处理完成" } | Out-Null }
Call "Post" "/api/tickets/$ta/accept" $mgr @{ faultCause = "FIBER_BREAK"; handleDesc = "换光模块" } | Out-Null
Call "Post" "/api/tickets/$tb/accept" $mgr @{ faultCause = "DEVICE_FAULT"; handleDesc = "换风扇" } | Out-Null

& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "update wo_ticket set create_time=now()-interval 2 hour, deadline_time=now()-interval 1 hour where id=$ta; update wo_ticket set deadline_time=now()-interval 2 hour where id=$td;" | Out-Null

Show "1 概览(班组长)" (Call "Get" "/api/stats/overview?days=30" $leader $null)
Show "2 按故障类型" (Call "Get" "/api/stats/fault-causes?days=30" $leader $null)
Show "3 按班组" (Call "Get" "/api/stats/teams?days=30" $leader $null)
Show "4 趋势(7天)" (Call "Get" "/api/stats/trend?days=7" $leader $null)
Show "5 检修工看统计" (Call "Get" "/api/stats/overview" $eng $null)
Show "6 值班员看统计" (Call "Get" "/api/stats/overview" $duty $null)

$h = @{ Authorization = "Bearer $mgr" }
$resp = Invoke-WebRequest -Uri "$base/api/stats/export?days=30" -Headers $h -SkipHttpErrorCheck
Write-Host "7 导出 => HTTP $($resp.StatusCode) type=$($resp.Headers['Content-Type']) bytes=$($resp.RawContentLength)"
[System.IO.File]::WriteAllBytes("$PWD\target\stats-check.xlsx", $resp.Content)
Write-Host "8 落盘 => $((Get-Item target\stats-check.xlsx).Length) 字节"

& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "select id,ticket_no,status,level,fault_cause,create_time,deadline_time,close_time from wo_ticket;"