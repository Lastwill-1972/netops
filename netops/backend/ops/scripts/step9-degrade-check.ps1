$ErrorActionPreference = "Stop"
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"
$r = Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -ContentType "application/json" -Body (LoginBody "duty" "123456")
$h = @{ Authorization = "Bearer $($r.data.token)" }
$ask = Invoke-RestMethod -Uri "$base/api/ai/ask" -Method Post -ContentType "application/json" -Headers $h -Body (@{ question = "光缆中断怎么处理" } | ConvertTo-Json)
Write-Host "ask -> degraded=$($ask.data.degraded) mode=$($ask.data.mode) sources=$($ask.data.sources.Count) answer=$($ask.data.answer)"
$rca = Invoke-RestMethod -Uri "$base/api/alarms/5/rca" -Method Post -Headers $h
Write-Host "rca -> degraded=$($rca.data.degraded) mode=$($rca.data.mode) rootCause=$($rca.data.rootCauseAlarmNo) reason=$($rca.data.reason)"
