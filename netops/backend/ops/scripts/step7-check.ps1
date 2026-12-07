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
  $d = if ($r.data) { ($r.data | ConvertTo-Json -Compress -Depth 4) } else { "" }
  if ($d.Length -gt 420) { $d = $d.Substring(0, 420) + "..." }
  Write-Host "$label => HTTP $($r.status) code=$($r.code) msg=$($r.msg) data=$d"
}
function Push($body) { (Call "Post" "/api/alarms/ingest" $null $body @{ "X-Alarm-Token" = $token }) }

$duty = Login "duty"; $leader = Login "leader"; $eng = Login "engineer"; $admin = Login "admin"; $mgr = Login "manager"
Write-Host "login ok"

# ---- 工单 1：紧急告警自动建单 -> 派单 -> 提交 -> 验收关闭 ----
$r = Push @{ alarmNo = "AL-T7-001"; deviceCode = "SDH-001"; alarmType = "LINK_DOWN"; alarmLevel = "CRITICAL"; content = "第7步主流程" }
$t1 = $r.data.ticketId
Write-Host "工单1 id=$t1 号=$($r.data.ticketNo)"
$d = Call "Get" "/api/tickets/$t1" $eng $null
Write-Host "1 检修工看详情的按钮 => $(($d.data.actions | ConvertTo-Json -Compress))"
Show "2 检修工派单(接口权限)" (Call "Post" "/api/tickets/$t1/dispatch" $eng @{ teamId = 1; assigneeId = 3 })
Show "3 派给别班的人" (Call "Post" "/api/tickets/$t1/dispatch" $leader @{ teamId = 1; assigneeId = 4 })
Show "4 班组长派给张检修" (Call "Post" "/api/tickets/$t1/dispatch" $leader @{ teamId = 1; assigneeId = 3 })
Show "5 值班员提交处理(接口权限)" (Call "Post" "/api/tickets/$t1/submit" $duty @{ handleDesc = "我去处理" })
Show "6 提交空描述" (Call "Post" "/api/tickets/$t1/submit" $eng @{ handleDesc = "" })
Show "7 检修工提交处理" (Call "Post" "/api/tickets/$t1/submit" $eng @{ handleDesc = "更换光模块，链路恢复" })
$d2 = Call "Get" "/api/tickets/$t1" $eng $null
Write-Host "8 待验收时检修工能点的按钮 => $(($d2.data.actions | ConvertTo-Json -Compress))"
$d3 = Call "Get" "/api/tickets/$t1" $mgr $null
Write-Host "9 待验收时部门负责人能点的按钮 => $(($d3.data.actions | ConvertTo-Json -Compress))"
Show "10 验收缺处理描述" (Call "Post" "/api/tickets/$t1/accept" $mgr @{ faultCause = "FIBER_BREAK"; handleDesc = "" })
Show "11 故障原因不在字典" (Call "Post" "/api/tickets/$t1/accept" $mgr @{ faultCause = "ALIEN_ATTACK"; handleDesc = "换模块" })
Show "12 部门负责人验收关闭" (Call "Post" "/api/tickets/$t1/accept" $mgr @{ faultCause = "FIBER_BREAK"; handleDesc = "更换光模块后链路恢复，观察半小时无异常" })
Show "13 关闭后再验收" (Call "Post" "/api/tickets/$t1/accept" $mgr @{ faultCause = "FIBER_BREAK"; handleDesc = "重复点" })

# ---- 工单 2：退回 ----
$r2 = Push @{ alarmNo = "AL-T7-002"; deviceCode = "SDH-002"; alarmType = "HIGH_TEMP"; alarmLevel = "MAJOR"; content = "第7步退回流程" }
$c2 = Call "Post" "/api/alarms/$($r2.data.alarmId)/confirm" $duty $null
Show "14 人工确认建单2" $c2
$t2 = $c2.data.id
Call "Post" "/api/tickets/$t2/dispatch" $leader @{ teamId = 1; assigneeId = 3 } | Out-Null
Call "Post" "/api/tickets/$t2/submit" $eng @{ handleDesc = "已清理风扇" } | Out-Null
Show "15 班组长退回" (Call "Post" "/api/tickets/$t2/reject" $leader @{ reason = "现场照片不清晰，补拍后再提交" })
$d4 = Call "Get" "/api/tickets/$t2" $eng $null
Write-Host "16 退回后检修工的按钮 => $(($d4.data.actions | ConvertTo-Json -Compress)) handleDesc=$($d4.data.ticket.handleDesc) submitTime=$($d4.data.ticket.submitTime)"

# ---- 改表就能改流程：把 accept 这一行停用 ----
& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "update wo_ticket_transition set enabled=0 where action_code='accept';" | Out-Null
$r3 = Push @{ alarmNo = "AL-T7-003"; deviceCode = "RT-001"; alarmType = "LOOP"; alarmLevel = "CRITICAL"; content = "第7步改表验证" }
$t3 = $r3.data.ticketId
Call "Post" "/api/tickets/$t3/dispatch" $leader @{ teamId = 1; assigneeId = 3 } | Out-Null
Call "Post" "/api/tickets/$t3/submit" $eng @{ handleDesc = "已处理环路" } | Out-Null
Show "17 停用 accept 行后验收" (Call "Post" "/api/tickets/$t3/accept" $mgr @{ faultCause = "CONFIG_ERROR"; handleDesc = "改配置" })
& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "update wo_ticket_transition set enabled=1 where action_code='accept';" | Out-Null
Show "18 恢复表后验收" (Call "Post" "/api/tickets/$t3/accept" $mgr @{ faultCause = "CONFIG_ERROR"; handleDesc = "改配置" })

Show "19 班组长查处理中工单" (Call "Get" "/api/tickets?status=PROCESSING" $leader $null)
Show "20 按工单号搜" (Call "Get" "/api/tickets?kw=WO2026" $mgr $null)

& $MYSQL -uroot --default-character-set=utf8mb4 netops -e "select id,ticket_no,status,team_id,assignee_id,dispatch_time,submit_time,close_time,fault_cause from wo_ticket;"