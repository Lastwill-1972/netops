# run-fault-tests.ps1 — 用 fault-scenarios.json 里的预设故障场景验证告警接入、分类、去重、自动建单与非法输入拦截
#
# 用法：
#   .\run-fault-tests.ps1
#   .\run-fault-tests.ps1 -BaseUrl http://127.0.0.1:8080 -ReportFile D:\Paper\netops\scripts\fault-test-result.json
#
# 说明：
#   - 场景 S3 依赖 S1 的「设备 + 告警类型」在本轮已接入，测试去重窗口（netops.alarm.dedupe-minutes=5）；
#   - 脚本会对每个场景记录耗时（ms）、HTTP 是否成功、duplicate、alarmStatus、ticketNo，并与 expect 逐项比对；
#   - 5 分钟内重复运行可能受上一轮去重键影响，建议间隔 5 分钟以上，或先清理 Redis 的 netops:alarm:dedupe:* 键。
param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$AlarmToken = '',
    [string]$ScenariosFile = '',
    [string]$ReportFile = ''
)

$ErrorActionPreference = 'Stop'
if (-not $AlarmToken) {
    if ($env:NETOPS_ALARM_TOKEN) { $AlarmToken = $env:NETOPS_ALARM_TOKEN }
    else { $AlarmToken = 'netops-alarm-ingest-token-2026' }
}
if (-not $ScenariosFile) { $ScenariosFile = Join-Path $PSScriptRoot 'fault-scenarios.json' }
if (-not (Test-Path -LiteralPath $ScenariosFile)) {
    Write-Host ("找不到故障场景文件: " + $ScenariosFile) -ForegroundColor Red
    exit 1
}
$scenarios = Get-Content -LiteralPath $ScenariosFile -Raw -Encoding UTF8 | ConvertFrom-Json
$stamp = Get-Date -Format 'yyyyMMddHHmmss'
$payloads = @{}
$results = @()
$passed = 0; $failed = 0

function Invoke-Ingest($payload) {
    $uri = $BaseUrl.TrimEnd('/') + '/api/alarms/ingest'
    $json = $payload | ConvertTo-Json -Compress
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    try {
        $resp = Invoke-RestMethod -Uri $uri -Method Post -Body $bytes -ContentType 'application/json; charset=utf-8' -Headers @{ 'X-Alarm-Token' = $AlarmToken }
        $sw.Stop()
        return [pscustomobject]@{ ok = $true; ms = $sw.ElapsedMilliseconds; data = $resp.data; error = '' }
    } catch {
        $sw.Stop()
        $msg = $_.Exception.Message
        if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
            try {
                $errObj = $_.ErrorDetails.Message | ConvertFrom-Json
                if ($errObj.msg) { $msg = $errObj.msg } elseif ($errObj.message) { $msg = $errObj.message } else { $msg = $_.ErrorDetails.Message }
            } catch { $msg = $_.ErrorDetails.Message }
        }
        return [pscustomobject]@{ ok = $false; ms = $sw.ElapsedMilliseconds; data = $null; error = $msg }
    }
}

Write-Host ("故障场景验证 -> " + $BaseUrl + "/api/alarms/ingest  （共 " + $scenarios.Count + " 个场景）") -ForegroundColor Cyan
foreach ($s in $scenarios) {
    $payload = $null
    if ($s.repeatOf) {
        $src = $payloads[$s.repeatOf]
        $payload = [ordered]@{}
        foreach ($k in $src.Keys) { $payload[$k] = $src[$k] }
    } else {
        $payload = [ordered]@{
            alarmNo    = 'FT' + $stamp + '-' + $s.id
            deviceCode = $s.deviceCode
            alarmType  = $s.alarmType
            alarmLevel = $s.alarmLevel
            content    = $s.content
            occurTime  = (Get-Date).ToString('yyyy-MM-dd HH:mm:ss')
            source     = $s.source
        }
    }
    $payloads[$s.id] = $payload
    $r = Invoke-Ingest $payload
    $duplicate = $false; $alarmStatus = ''; $ticketNo = ''
    if ($r.ok -and $r.data) {
        $duplicate = [bool]$r.data.duplicate
        $alarmStatus = [string]$r.data.alarmStatus
        $ticketNo = [string]$r.data.ticketNo
    }
    $problems = @()
    $e = $s.expect
    if ($null -ne $e.ok) {
        if ([bool]$e.ok -ne $r.ok) { $problems += ("期望 ok=" + $e.ok + "，实际 " + $r.ok + " " + $r.error) }
    }
    if ($e.ok) {
        if ($null -ne $e.duplicate -and [bool]$e.duplicate -ne $duplicate) { $problems += ("期望 duplicate=" + $e.duplicate + "，实际 " + $duplicate) }
        if ($e.alarmStatus -and $e.alarmStatus -ne $alarmStatus) { $problems += ("期望 status=" + $e.alarmStatus + "，实际 " + $alarmStatus) }
        if ($null -ne $e.hasTicket) {
            $hasTicket = -not [string]::IsNullOrWhiteSpace($ticketNo)
            if ([bool]$e.hasTicket -ne $hasTicket) { $problems += ("期望 hasTicket=" + $e.hasTicket + "，实际 " + $hasTicket) }
        }
    } else {
        if ($e.errorContains -and ($r.error -notlike ('*' + $e.errorContains + '*'))) {
            $problems += ("期望错误包含「" + $e.errorContains + "」，实际：" + $r.error)
        }
    }
    $pass = $problems.Count -eq 0
    if ($pass) { $passed++ } else { $failed++ }
    $color = if ($pass) { 'Green' } else { 'Red' }
    $tag = if ($pass) { 'PASS' } else { 'FAIL' }
    $extra = if ($r.ok) { "duplicate=" + $duplicate + " status=" + $alarmStatus + " ticket=" + $(if ($ticketNo) { $ticketNo } else { '—' }) } else { "error=" + $r.error }
    Write-Host ("[$tag] " + $s.id + " " + $s.name + "  (" + $r.ms + "ms)  " + $extra) -ForegroundColor $color
    if (-not $pass) { $problems | ForEach-Object { Write-Host ("       -> " + $_) -ForegroundColor Red } }
    $results += [pscustomobject]@{
        id = $s.id; name = $s.name; pass = $pass; ms = $r.ms; ok = $r.ok;
        duplicate = $duplicate; alarmStatus = $alarmStatus; ticketNo = $ticketNo;
        error = $r.error; problems = $problems; alarmNo = $payload.alarmNo
    }
}

Write-Host ""
Write-Host ("结果：通过 " + $passed + " / " + $scenarios.Count + "，失败 " + $failed) -ForegroundColor Cyan
if ($ReportFile) {
    $report = [ordered]@{ runAt = (Get-Date).ToString('yyyy-MM-dd HH:mm:ss'); baseUrl = $BaseUrl; passed = $passed; total = $scenarios.Count; results = $results }
    [IO.File]::WriteAllText($ReportFile, ($report | ConvertTo-Json -Depth 6), [Text.UTF8Encoding]::new($false))
    Write-Host ("结果已写入 " + $ReportFile) -ForegroundColor Gray
}
if ($failed -gt 0) { exit 1 }