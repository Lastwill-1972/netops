$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"
function Auth($t) { $h = @{}; if ($t) { $h.Authorization = "Bearer $t" }; $h }
function Call($method, $url, $token, $obj) {
  $args = @{ Uri = "$base$url"; Method = $method; Headers = (Auth $token); SkipHttpErrorCheck = $true }
  if ($null -ne $obj) { $args.ContentType = "application/json; charset=utf-8"; $args.Body = ($obj | ConvertTo-Json -Depth 5) }
  Invoke-WebRequest @args
}
function Show($label, $r) {
  $body = $r.Content
  if ($body.Length -gt 240) { $body = $body.Substring(0, 240) + "..." }
  "{0,-26} | {1} | {2}" -f $label, $r.StatusCode, $body
}
$admin = (Call Post "/api/auth/login" $null (LoginBodyObj "admin" "123456")).Content | ConvertFrom-Json
$duty = (Call Post "/api/auth/login" $null (LoginBodyObj "duty" "123456")).Content | ConvertFrom-Json
$A = $admin.data.token
$D = $duty.data.token
"admin perms=" + ($admin.data.perms.Count) + " duty perms=" + ($duty.data.perms.Count)

Show "sites kw=龙泉" (Call Get "/api/sites?kw=%E9%BE%99%E6%B3%89" $A $null)
Show "sites all" (Call Get "/api/sites/all" $A $null)
Show "site create SD-003" (Call Post "/api/sites" $A @{ siteCode = "SD-003"; siteName = "测试变电站"; siteType = "STATION"; address = "测试路 1 号" })
Show "site dup SD-003" (Call Post "/api/sites" $A @{ siteCode = "SD-003"; siteName = "重复站点"; siteType = "STATION" })
Show "site bad type" (Call Post "/api/sites" $A @{ siteCode = "SD-004"; siteName = "类型错误"; siteType = "HOTEL" })
Show "site no name(valid)" (Call Post "/api/sites" $A @{ siteCode = "SD-005"; siteType = "STATION" })
Show "delete site 1(has dev)" (Call Delete "/api/sites/1" $A $null)
$newSite = (Call Get "/api/sites?kw=SD-003" $A $null).Content | ConvertFrom-Json
$newSiteId = $newSite.data.list[0].id
Show "delete empty site" (Call Delete "/api/sites/$newSiteId" $A $null)
Show "duty create site 403" (Call Post "/api/sites" $D @{ siteCode = "SD-006"; siteName = "越权站点"; siteType = "STATION" })
Show "duty read sites" (Call Get "/api/sites?size=2" $D $null)

Show "dev create" (Call Post "/api/devices" $A @{ deviceCode = "SDH-009"; deviceName = "测试新增设备"; siteId = 1; deviceType = "SDH"; vendor = "华为"; model = "OSN9800"; ip = "10.1.1.99" })
$dev = (Call Get "/api/devices?kw=SDH-009" $A $null).Content | ConvertFrom-Json
$devId = $dev.data.list[0].id
Show "dev update" (Call Put "/api/devices/$devId" $A @{ deviceCode = "SDH-009"; deviceName = "测试改名设备"; siteId = 1; deviceType = "SDH"; vendor = "华为"; model = "OSN9800"; ip = "10.1.1.98"; runState = "MAINTENANCE" })
Show "dev delete" (Call Delete "/api/devices/$devId" $A $null)
$sdh1 = (Call Get "/api/devices?kw=SDH-001" $A $null).Content | ConvertFrom-Json
Show "dev delete linked" (Call Delete "/api/devices/$($sdh1.data.list[0].id)" $A $null)
Show "dev filter type" (Call Get "/api/devices?deviceType=SWITCH" $A $null)

$form = @{ file = Get-Item "scripts\device-import-test.xlsx" }
$imp = Invoke-WebRequest -Uri "$base/api/devices/import" -Method Post -Headers (Auth $A) -Form $form -SkipHttpErrorCheck
Show "import xlsx" $imp
Show "duty import 403" (Invoke-WebRequest -Uri "$base/api/devices/import" -Method Post -Headers (Auth $D) -Form @{ file = Get-Item "scripts\device-import-test.xlsx" } -SkipHttpErrorCheck)
Show "dev after import" (Call Get "/api/devices?kw=%E6%B5%8B%E8%AF%95" $A $null)
Show "oplogs admin" (Call Get "/api/op-logs?size=3" $A $null)
Show "oplogs duty 403" (Call Get "/api/op-logs" $D $null)
Show "oplogs module=site" (Call Get "/api/op-logs?module=device&size=2" $A $null)
