$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"
$MYSQL = "C:\Program Files\MySQL\MySQL Server 9.7\bin\mysql.exe"
$env:MYSQL_PWD = "#698648Ab"

function Login($u) {
  $r = Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -ContentType "application/json" -Body (LoginBody $u "123456")
  return $r.data.token
}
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
  $d = if ($r.data) { ($r.data | ConvertTo-Json -Compress -Depth 5) } else { "" }
  Write-Host "$label => HTTP $($r.status) code=$($r.code) msg=$($r.msg) data=$d"
}

$duty = Login "duty"; $eng = Login "engineer"
Write-Host "login ok"

$alarm = @{ alarmNo = "AL-T6-001"; deviceCode = "SDH-001"; alarmType = "LINK_DOWN"; alarmLevel = "CRITICAL"; content = "龙泉传输设备链路中断"; occurTime = "2026-11-23 22:30:00"; source = "NMS" }
Show "1 口令错" (Call "Post" "/api/alarms/ingest" $null $alarm @{ "X-Alarm-Token" = "bad" })

$token = "netops-alarm-ingest-token-2026"
$r3 = Call "Post" "/api/alarms/ingest" $null $alarm @{ "X-Alarm-Token" = $token }
Show "2 CRITICAL 自动建单" $r3
$alarmId = $r3.data.alarmId

Show "3 同编号重发" (Call "Post" "/api/alarms/ingest" $null $alarm @{ "X-Alarm-Token" = $token })

$dup = @{ alarmNo = "AL-T6-002"; deviceCode = "SDH-001"; alarmType = "LINK_DOWN"; alarmLevel = "CRITICAL"; content = "同分钟重复" }
Show "4 同分钟同设备同类型" (Call "Post" "/api/alarms/ingest" $null $dup @{ "X-Alarm-Token" = $token })

$major = @{ alarmNo = "AL-T6-003"; deviceCode = "SDH-002"; alarmType = "HIGH_TEMP"; alarmLevel = "MAJOR"; content = "双流传输设备温度偏高" }
$r6 = Call "Post" "/api/alarms/ingest" $null $major @{ "X-Alarm-Token" = $token }
Show "5 MAJOR 只落库" $r6
$majorId = $r6.data.alarmId

Show "6 检修工确认告警(无权限)" (Call "Post" "/api/alarms/$majorId/confirm" $eng $null)
Show "7 值班员确认建单" (Call "Post" "/api/alarms/$majorId/confirm" $duty $null)
Show "8 重复确认" (Call "Post" "/api/alarms/$majorId/confirm" $duty $null)

& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "update cm_device set run_state='MAINTENANCE' where device_code='PWR-001';" | Out-Null
$maint = @{ alarmNo = "AL-T6-004"; deviceCode = "PWR-001"; alarmType = "POWER_FAULT"; alarmLevel = "CRITICAL"; content = "检修中电源告警" }
Show "9 检修设备告警" (Call "Post" "/api/alarms/ingest" $null $maint @{ "X-Alarm-Token" = $token })
& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "update cm_device set run_state='IN_USE' where device_code='PWR-001';" | Out-Null

Show "10 值班员查列表" (Call "Get" "/api/alarms?page=1&size=10" $duty $null)
Show "11 只查 CRITICAL" (Call "Get" "/api/alarms?level=CRITICAL" $duty $null)
Show "12 检修工查详情" (Call "Get" "/api/alarms/$alarmId" $eng $null)
Show "13 告警类型不在字典" (Call "Post" "/api/alarms/ingest" $null @{ alarmNo = "AL-T6-005"; deviceCode = "SDH-001"; alarmType = "EARTHQUAKE"; alarmLevel = "MAJOR" } @{ "X-Alarm-Token" = $token })
Show "14 设备不存在" (Call "Post" "/api/alarms/ingest" $null @{ alarmNo = "AL-T6-006"; deviceCode = "SDH-999"; alarmType = "LOS"; alarmLevel = "MAJOR" } @{ "X-Alarm-Token" = $token })

& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "select id,alarm_no,alarm_level,status,ticket_id,dedupe_key from al_alarm; select id,ticket_no,title,level,status,alarm_id,creator_id,deadline_time from wo_ticket;"