# simulate-metrics.ps1 — 模拟北向监测向 POST /api/metrics/ingest 推送设备指标时序采样
#
# 用法：
#   .\simulate-metrics.ps1                         # 默认生成最近 24 小时、每 30 分钟一个点的仿真指标（约 750 个点）
#   .\simulate-metrics.ps1 -Hours 6 -StepMinutes 10
#   .\simulate-metrics.ps1 -DryRun                 # 只统计将发送的采样，不发请求
#
# 说明：
#   - 设备清单复用同目录 devices.json；指标编码与阈值规则来自 mon_metric_rule 表；
#   - 默认场景在最近几个点里注入了越限：PWR-001 温度超过 65℃（紧急 HIGH_TEMP，自动建单）、
#     OLT-001 收光功率低于 -32dBm（重要 LOS）、RT-001 丢包/时延/端口利用率越限（PERF_THRESHOLD）、
#     SDH-001 温度超过 55℃（次要 HIGH_TEMP），用来演示时序、阈值预警与链路质量变差；
#   - 同一设备同一告警类型在 5 分钟去重窗口内只保留一条，批量注入历史点时越限告警会按当前分钟桶去重；
#   - 口令取环境变量 NETOPS_ALARM_TOKEN，没设时用开发默认值 netops-alarm-ingest-token-2026。
param(
    [int]$Hours = 24,
    [int]$StepMinutes = 30,
    [switch]$DryRun,
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$AlarmToken = '',
    [string]$DevicesFile = '',
    [int]$Seed = 20261217,
    [int]$ChunkSize = 200
)

$ErrorActionPreference = 'Stop'
if (-not $AlarmToken) {
    if ($env:NETOPS_ALARM_TOKEN) { $AlarmToken = $env:NETOPS_ALARM_TOKEN }
    else { $AlarmToken = 'netops-alarm-ingest-token-2026' }
}
if (-not $DevicesFile) { $DevicesFile = Join-Path $PSScriptRoot 'devices.json' }
if (-not (Test-Path -LiteralPath $DevicesFile)) {
    Write-Host ("找不到设备清单: " + $DevicesFile) -ForegroundColor Red
    exit 1
}
if ($Hours -lt 1 -or $Hours -gt 168) { Write-Host 'Hours 需在 1~168 之间' -ForegroundColor Red; exit 1 }
if ($StepMinutes -lt 1 -or $StepMinutes -gt 240) { Write-Host 'StepMinutes 需在 1~240 之间' -ForegroundColor Red; exit 1 }

$devices = Get-Content -LiteralPath $DevicesFile -Raw -Encoding UTF8 | ConvertFrom-Json
$rng = [System.Random]::new($Seed)
$samples = [System.Collections.Generic.List[object]]::new()
$steps = [int][math]::Floor($Hours * 60 / $StepMinutes)
$now = Get-Date

function Add-Sample([string]$deviceCode, [string]$metricCode, [double]$value, [datetime]$time) {
    $samples.Add([ordered]@{
        deviceCode  = $deviceCode
        metricCode  = $metricCode
        value       = [math]::Round($value, 2)
        collectTime = $time.ToString('yyyy-MM-dd HH:mm:ss')
        source      = '指标监测模拟器'
    })
}

for ($i = 0; $i -le $steps; $i++) {
    $t = $now.AddMinutes(-1 * ($steps - $i) * $StepMinutes)
    $fromEnd = $steps - $i
    foreach ($d in $devices) {
        $code = $d.deviceCode
        $type = $d.deviceType
        $jitter = { param([double]$amp) ($rng.NextDouble() * 2 - 1) * $amp }

        $cpu = 36 + (& $jitter 14)
        $mem = 48 + (& $jitter 12)
        $temp = 40 + (& $jitter 6)
        $portUtil = 32 + (& $jitter 22)
        $loss = [math]::Max(0.02, 0.2 + (& $jitter 0.18))
        $latency = [math]::Max(1, 6 + (& $jitter 3))
        $rxPower = -19 - $rng.NextDouble() * 5

        # 注入越限场景（集中在最近几个采样点，便于时序图和预警演示）
        if ($code -eq 'SDH-001' -and $fromEnd -le 6) { $temp = 56 + $rng.NextDouble() * 2 }
        if ($code -eq 'PWR-001' -and $fromEnd -le 5) { $temp = 67 + $rng.NextDouble() * 3 }
        if ($code -eq 'OLT-001' -and $fromEnd -le 4) { $rxPower = -30 - $rng.NextDouble() * 5 }
        if ($code -eq 'SW-001' -and $fromEnd -le 5) { $loss = 1.2 + $rng.NextDouble() * 0.9; $latency = 32 + $rng.NextDouble() * 10 }
        if ($code -eq 'RT-001' -and $fromEnd -le 4) {
            $portUtil = 88 + $rng.NextDouble() * 8
            $loss = 3 + $rng.NextDouble() * 4
            $latency = 65 + $rng.NextDouble() * 60
        }

        Add-Sample $code 'cpu_usage' $cpu $t
        Add-Sample $code 'mem_usage' $mem $t
        Add-Sample $code 'temp' $temp $t

        if ($type -in @('SDH', 'OLT')) {
            Add-Sample $code 'rx_power' $rxPower $t
        }
        if ($type -in @('SDH', 'SWITCH', 'ROUTER', 'OLT')) {
            Add-Sample $code 'port_util' $portUtil $t
            Add-Sample $code 'packet_loss' $loss $t
            Add-Sample $code 'latency' $latency $t
        }
    }
}

Write-Host ("仿真指标 -> " + $BaseUrl + "/api/metrics/ingest  时间范围 " + $Hours + " 小时 / 步长 " + $StepMinutes + " 分钟，共 " + $samples.Count + " 个采样点") -ForegroundColor Cyan
if ($DryRun) {
    Write-Host ("[DRY-RUN] 首个采样：" + ($samples[0] | ConvertTo-Json -Compress)) -ForegroundColor DarkGray
    Write-Host ("[DRY-RUN] 末个采样：" + ($samples[$samples.Count - 1] | ConvertTo-Json -Compress)) -ForegroundColor DarkGray
    exit 0
}

$accepted = 0; $alerts = 0; $deduped = 0; $failed = 0; $messages = @()
for ($offset = 0; $offset -lt $samples.Count; $offset += $ChunkSize) {
    $count = [math]::Min($ChunkSize, $samples.Count - $offset)
    $chunk = $samples.GetRange($offset, $count)
    $json = ConvertTo-Json -InputObject $chunk -Depth 4 -Compress
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    try {
        $resp = Invoke-RestMethod -Uri ($BaseUrl.TrimEnd('/') + '/api/metrics/ingest') -Method Post -Body $bytes -ContentType 'application/json; charset=utf-8' -Headers @{ 'X-Alarm-Token' = $AlarmToken }
        $d = $resp.data
        $accepted += [int]$d.accepted
        $alerts += [int]$d.alerts
        $deduped += [int]$d.deduped
        if ($d.messages) { $messages += $d.messages }
        Write-Host ("  批次 " + ($offset / $ChunkSize + 1) + "：" + $count + " 点，预警 +" + $d.alerts + "，去重 " + $d.deduped) -ForegroundColor Gray
    } catch {
        $failed++
        $msg = $_.Exception.Message
        if ($_.ErrorDetails -and $_.ErrorDetails.Message) { $msg = $_.ErrorDetails.Message }
        Write-Host ("  批次失败：" + $msg) -ForegroundColor Red
    }
}

Write-Host ""
Write-Host ("完成：接入 " + $accepted + " 点 · 触发预警 " + $alerts + " 条 · 同窗口去重 " + $deduped + " 条 · 失败批次 " + $failed) -ForegroundColor Cyan
if ($messages.Count -gt 0) {
    Write-Host "预警回执：" -ForegroundColor Cyan
    $messages | Select-Object -First 8 | ForEach-Object { Write-Host ("  - " + $_) -ForegroundColor DarkYellow }
}
if ($failed -gt 0) { exit 2 }