# simulate-alarms.ps1 — 模拟北向网管向 POST /api/alarms/ingest 推送告警
#
# 用法：
#   .\simulate-alarms.ps1                    # 按配对不重复地推 14 条（默认）
#   .\simulate-alarms.ps1 -Count 25          # 推 25 条（超过不重复配对数时，多出的会被去重窗口拦下）
#   .\simulate-alarms.ps1 -DryRun            # 只打印将要发送的报文，不发请求
#   .\simulate-alarms.ps1 -Loop -IntervalMs 15000   # 常驻演示：每 15 秒随机推一条，Ctrl+C 停止
#
# 说明：
#   - 设备清单在 devices.json（设备编码、类型、管理 IP、可发生的告警类型与级别），换设备时改这份文件；
#   - alarm_type / alarm_level 只使用字典里已有的编码，否则后端返回 400；
#   - 同一设备同一类型在去重窗口（5 分钟，见 application.yml dedupe-minutes）内只收第一条，因此单次批量发送会先洗牌，
#     优先让「设备 + 告警类型」不重复；重复的会如实显示「已去重」；
#   - 紧急（CRITICAL）告警会被后端自动建单，其余级别进入「待处理」等值班员确认；
#   - 口令取环境变量 NETOPS_ALARM_TOKEN，没设时用开发默认值 netops-alarm-ingest-token-2026。
param(
    [int]$Count = 14,
    [int]$IntervalMs = 0,
    [switch]$Loop,
    [switch]$DryRun,
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$AlarmToken = '',
    [string]$DevicesFile = ''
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

$devices = Get-Content -LiteralPath $DevicesFile -Raw -Encoding UTF8 | ConvertFrom-Json
$rng = New-Object System.Random

$ports = @('GE0/0/1', 'GE0/0/2', 'GE0/0/3', 'GE0/0/24', '10GE0/0/1', 'STM-1', 'STM-4', 'PON0/1/1')

function Format-Content([string]$type, $device) {
    $port = $ports[$rng.Next($ports.Length)]
    $ip = $device.ip
    switch ($type) {
        'LOS' {
            $power = [math]::Round(-30 - $rng.NextDouble() * 12, 1)
            return "$($device.deviceName)（$ip）端口 $port 收光功率 ${power}dBm，低于灵敏度门限，LOS 光信号丢失"
        }
        'LINK_DOWN' {
            $sec = 5 + $rng.Next(90)
            return "$($device.deviceName)（$ip）端口 $port 链路协议断开，已持续 ${sec} 秒，业务倒换未成功"
        }
        'DEVICE_OFFLINE' {
            $min = 2 + $rng.Next(12)
            return "$($device.deviceName)（$ip）连续 ${min} 分钟无心跳，ICMP 探测超时，网管判定设备离线"
        }
        'POWER_FAULT' {
            $volt = [math]::Round(43 + $rng.NextDouble() * 5, 1)
            return "$($device.deviceName)（$ip）整流模块输出电压 ${volt}V 低于告警门限，疑似交流输入失电"
        }
        'HIGH_TEMP' {
            $temp = 66 + $rng.Next(16)
            return "$($device.deviceName)（$ip）主控板温度 ${temp}℃，超过告警门限 65℃"
        }
        'LOOP' {
            $pps = 800 + $rng.Next(4000)
            return "$($device.deviceName)（$ip）端口 $port 检测到环路风暴，广播包速率 ${pps}pps"
        }
        default {
            return "$($device.deviceName)（$ip）上报告警 $type"
        }
    }
}

function Pick-Level($levels) {
    # 第一个级别权重最高（多发生高等级告警），第二个次之，其余均分
    $n = $levels.Count
    if ($n -eq 1) { return $levels[0] }
    $roll = $rng.Next(100)
    if ($n -eq 2) {
        if ($roll -lt 60) { return $levels[0] }
        return $levels[1]
    }
    if ($roll -lt 55) { return $levels[0] }
    if ($roll -lt 90) { return $levels[1] }
    return $levels[2]
}

function New-Payload($pair, [int]$seq) {
    $device = $pair.Device
    $alarm = $pair.Alarm
    $level = Pick-Level $alarm.levels
    $now = Get-Date
    $alarmNo = 'GW' + $now.ToString('yyyyMMddHHmmss') + '-' + $seq.ToString('000') + '-' + $rng.Next(100, 1000)
    $occur = $now.AddSeconds(-1 * $rng.Next(0, 20))
    return [ordered]@{
        alarmNo    = $alarmNo
        deviceCode = $device.deviceCode
        alarmType  = $alarm.type
        alarmLevel = $level
        content    = Format-Content $alarm.type $device
        occurTime  = $occur.ToString('yyyy-MM-dd HH:mm:ss')
        source     = '北向网管模拟器'
    }
}

function Send-Alarm($payload) {
    if ($DryRun) {
        Write-Host ("[DRY-RUN] " + ($payload | ConvertTo-Json -Compress)) -ForegroundColor DarkGray
        return [pscustomobject]@{ Ok = $true; Duplicate = $false; TicketNo = $null; Message = '演练，未发送' }
    }
    $uri = $BaseUrl.TrimEnd('/') + '/api/alarms/ingest'
    $json = $payload | ConvertTo-Json -Compress
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    try {
        $resp = Invoke-RestMethod -Uri $uri -Method Post -Body $bytes -ContentType 'application/json; charset=utf-8' -Headers @{ 'X-Alarm-Token' = $AlarmToken }
        $d = $resp.data
        return [pscustomobject]@{ Ok = $true; Duplicate = [bool]$d.duplicate; TicketNo = $d.ticketNo; Message = $d.message }
    } catch {
        $msg = $_.Exception.Message
        if ($_.ErrorDetails -and $_.ErrorDetails.Message) { $msg = $_.ErrorDetails.Message }
        return [pscustomobject]@{ Ok = $false; Duplicate = $false; TicketNo = $null; Message = $msg }
    }
}

# 展开所有「设备 + 告警类型」配对并洗牌（Fisher-Yates）
$pairs = New-Object System.Collections.ArrayList
foreach ($d in $devices) {
    foreach ($a in $d.alarms) {
        [void]$pairs.Add([pscustomobject]@{ Device = $d; Alarm = $a })
    }
}
for ($i = $pairs.Count - 1; $i -gt 0; $i--) {
    $j = $rng.Next($i + 1)
    $tmp = $pairs[$i]; $pairs[$i] = $pairs[$j]; $pairs[$j] = $tmp
}

$total = 0; $accepted = 0; $duplicated = 0; $ticketed = 0; $failed = 0
$seq = 1

function Write-Result([int]$index, $payload, $r) {
    if (-not $r.Ok) {
        Write-Host ("[{0,2}] 失败  {1} {2} -> {3}" -f $index, $payload.deviceCode, $payload.alarmType, $r.Message) -ForegroundColor Red
        return
    }
    $tag = if ($r.Duplicate) { '去重' } else { '接入' }
    $color = if ($r.Duplicate) { 'DarkYellow' } elseif ($r.TicketNo) { 'Yellow' } else { 'Gray' }
    $extra = ''
    if ($r.TicketNo) { $extra = '  自动建单 ' + $r.TicketNo }
    Write-Host ("[{0,2}] {1}  {2} {3} {4}  {5}{6}" -f $index, $tag, $payload.deviceCode, $payload.alarmType, $payload.alarmLevel, $r.Message, $extra) -ForegroundColor $color
}

if ($Loop) {
    Write-Host ("持续推送模式：每 " + $IntervalMs + " ms 一条，Ctrl+C 停止（接口 " + $BaseUrl + "）") -ForegroundColor Cyan
    while ($true) {
        $pair = $pairs[$rng.Next($pairs.Count)]
        $payload = New-Payload $pair $seq
        $seq = ($seq % 999) + 1
        $r = Send-Alarm $payload
        $total++
        if (-not $r.Ok) { $failed++ } elseif ($r.Duplicate) { $duplicated++ } else { $accepted++; if ($r.TicketNo) { $ticketed++ } }
        Write-Result $total $payload $r
        if ($IntervalMs -gt 0) { Start-Sleep -Milliseconds $IntervalMs }
    }
}

Write-Host ("模拟北向网管推送告警 -> " + $BaseUrl + "/api/alarms/ingest  （共 " + $Count + " 条，候选配对 " + $pairs.Count + " 个）") -ForegroundColor Cyan
for ($n = 0; $n -lt $Count; $n++) {
    $pair = $pairs[$n % $pairs.Count]
    $payload = New-Payload $pair $seq
    $seq = ($seq % 999) + 1
    $r = Send-Alarm $payload
    $total++
    if (-not $r.Ok) { $failed++ } elseif ($r.Duplicate) { $duplicated++ } else { $accepted++; if ($r.TicketNo) { $ticketed++ } }
    Write-Result $total $payload $r
    if ($IntervalMs -gt 0 -and $n -lt $Count - 1) { Start-Sleep -Milliseconds $IntervalMs }
}

Write-Host ""
if ($DryRun) {
    Write-Host ("演练完成：共 " + $total + " 条，未发送任何请求。") -ForegroundColor Cyan
} else {
    Write-Host ("完成：共 " + $total + " 条 · 新接入 " + $accepted + "（其中自动建单 " + $ticketed + "）· 去重 " + $duplicated + " · 失败 " + $failed) -ForegroundColor Cyan
    if ($failed -gt 0) { exit 2 }
}