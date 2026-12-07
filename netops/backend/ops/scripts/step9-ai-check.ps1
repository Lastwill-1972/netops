$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"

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
$script:pass = 0
$script:fail = 0
function Check($name, $cond, $detail) {
  if ($cond) { $script:pass++; Write-Host "PASS  $name  $detail" } else { $script:fail++; Write-Host "FAIL  $name  -> $detail" }
}

$duty = Login "duty"
$eng = Login "engineer"

# 1 规程问答命中
$q1 = Call "Post" "/api/ai/ask" $duty @{ question = "光缆中断怎么处理，多久内要关单" }
Check "问答命中且带出处" ($q1.status -eq 200 -and $q1.data.hit -eq $true -and $q1.data.sources.Count -ge 1) "status=$($q1.status) hit=$($q1.data.hit) sources=$($q1.data.sources.Count) mode=$($q1.data.mode)"
Check "出处字段齐全" ($q1.data.sources[0].doc -and $q1.data.sources[0].clause -and $q1.data.sources[0].text) "doc=$($q1.data.sources[0].doc) clause=$($q1.data.sources[0].clause)"
Check "未降级" ($q1.data.degraded -eq $false) "degraded=$($q1.data.degraded) mode=$($q1.data.mode)"

# 2 资料里没有
$q2 = Call "Post" "/api/ai/ask" $duty @{ question = "机房空调漏水怎么报修" }
Check "查不到就说没有" ($q2.status -eq 200 -and $q2.data.hit -eq $false -and $q2.data.answer -like "*资料里没有*") "hit=$($q2.data.hit) answer=$($q2.data.answer)"

# 3 参数与鉴权
$q3 = Call "Post" "/api/ai/ask" $duty @{ question = "" }
Check "空问题 -> 400" ($q3.status -eq 400) "status=$($q3.status) msg=$($q3.msg)"
$q4 = Call "Post" "/api/ai/ask" $null @{ question = "光缆中断怎么处理" }
Check "不带 token -> 401" ($q4.status -eq 401) "status=$($q4.status) msg=$($q4.msg)"
$q5 = Call "Post" "/api/ai/ask" $eng @{ question = ("长" * 501) }
Check "超长问题 -> 400" ($q5.status -eq 400) "status=$($q5.status) msg=$($q5.msg)"

# 4 造两条同窗告警（SDH-001 与 SDH-002 之间有光缆连接）
$token = "netops-alarm-ingest-token-2026"
$hdr = @{ "X-Alarm-Token" = $token }
$r1 = Call "Post" "/api/alarms/ingest" $null @{ alarmNo = "AL-T9-001"; deviceCode = "SDH-001"; alarmType = "LINK_DOWN"; alarmLevel = "CRITICAL"; content = "龙泉传输设备链路中断"; occurTime = "2026-11-24 22:50:00"; source = "NMS" } $hdr
$r2 = Call "Post" "/api/alarms/ingest" $null @{ alarmNo = "AL-T9-002"; deviceCode = "SDH-002"; alarmType = "LOS"; alarmLevel = "MAJOR"; content = "双流传输设备收无光"; occurTime = "2026-11-24 22:51:00"; source = "NMS" } $hdr
Check "两条告警入库" ($r1.status -eq 200 -and $r2.status -eq 200) "a1=$($r1.data.alarmId) a2=$($r2.data.alarmId)"
$alarmId = $r1.data.alarmId

# 5 根因建议
$rca = Call "Post" "/api/alarms/$alarmId/rca" $duty
Check "根因建议 200" ($rca.status -eq 200) "status=$($rca.status) msg=$($rca.msg)"
Check "选出 CRITICAL 那条作根因" ($rca.data.rootCauseAlarmNo -eq "AL-T9-001") "rootCause=$($rca.data.rootCauseAlarmNo) device=$($rca.data.rootCauseDevice)"
Check "给了理由与依据" ($rca.data.reason -and $rca.data.evidence.Count -ge 2) "evidence=$($rca.data.evidence.Count) reason=$($rca.data.reason)"
Check "根因未降级" ($rca.data.degraded -eq $false -and $rca.data.mode -ne "offline") "mode=$($rca.data.mode)"
Check "根因不越权（无 token -> 401）" ((Call "Post" "/api/alarms/$alarmId/rca" $null).status -eq 401) "ok"

# 6 不存在的告警
$rca2 = Call "Post" "/api/alarms/999999/rca" $duty
Check "告警不存在 -> 404" ($rca2.status -eq 404 -or $rca2.code -eq 404) "status=$($rca2.status) msg=$($rca2.msg)"

Write-Host "---- pass=$($script:pass) fail=$($script:fail) ----"
