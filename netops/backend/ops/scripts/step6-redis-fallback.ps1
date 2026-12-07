$base = "http://127.0.0.1:8080"
$token = "netops-alarm-ingest-token-2026"
function Push($body) {
  $resp = Invoke-WebRequest -Uri "$base/api/alarms/ingest" -Method Post -ContentType "application/json" -Headers @{ "X-Alarm-Token" = $token } -Body ($body | ConvertTo-Json) -SkipHttpErrorCheck
  $j = $resp.Content | ConvertFrom-Json
  Write-Host ("HTTP {0} dup={1} status={2} msg={3}" -f $resp.StatusCode, $j.data.duplicate, $j.data.alarmStatus, $j.data.message)
}
Push @{ alarmNo = "AL-T6-010"; deviceCode = "SW-001"; alarmType = "LOS"; alarmLevel = "MAJOR"; content = "没 Redis 的第一条" }
Push @{ alarmNo = "AL-T6-011"; deviceCode = "SW-001"; alarmType = "LOS"; alarmLevel = "MAJOR"; content = "没 Redis 的重复条" }