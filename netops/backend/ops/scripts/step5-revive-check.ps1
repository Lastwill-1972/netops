$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"
$A = ((Invoke-RestMethod -Uri "$base/api/auth/login" -Method Post -ContentType "application/json" -Body (LoginBody "admin" "123456")).data.token)
$h = @{ Authorization = "Bearer $A" }
function Show($label, $r) { "{0,-24} | {1} | {2}" -f $label, $r.StatusCode, $r.Content.Substring(0, [Math]::Min(200, $r.Content.Length)) }
$d = (Invoke-RestMethod -Uri "$base/api/devices?kw=SDH-003" -Headers $h).data.list[0]
Show "delete SDH-003" (Invoke-WebRequest -Uri "$base/api/devices/$($d.id)" -Method Delete -Headers $h -SkipHttpErrorCheck)
$form = @{ file = Get-Item "scripts\device-import-test.xlsx" }
Show "re-import(revive)" (Invoke-WebRequest -Uri "$base/api/devices/import" -Method Post -Headers $h -Form $form -SkipHttpErrorCheck)
Show "create SDH-009 again" (Invoke-WebRequest -Uri "$base/api/devices" -Method Post -Headers $h -ContentType "application/json" -Body (@{ deviceCode = "SDH-009"; deviceName = "复活设备"; siteId = 1; deviceType = "SDH" } | ConvertTo-Json) -SkipHttpErrorCheck)
Show "oplog latest" (Invoke-WebRequest -Uri "$base/api/op-logs?size=2" -Headers $h -SkipHttpErrorCheck)
