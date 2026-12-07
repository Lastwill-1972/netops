$ErrorActionPreference = "Continue"
$base = "http://127.0.0.1:8080"
. "$PSScriptRoot\_captcha.ps1"
function Call($method, $path, $token, $json) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $params = @{ Uri = "$base$path"; Method = $method; Headers = $h; SkipHttpErrorCheck = $true }
  if ($json) { $params["Body"] = $json; $params["ContentType"] = "application/json" }
  $r = Invoke-WebRequest @params
  [pscustomobject]@{ status = [int]$r.StatusCode; body = $r.Content }
}
function Login($u, $p) { Call "POST" "/api/auth/login" $null (LoginBody $u $p) }
$out = @()
$tokens = @{}
foreach ($u in @("duty","leader","engineer","admin","manager")) {
  $r = Login $u "123456"
  $j = $r.body | ConvertFrom-Json
  $out += "{0,-9} login -> {1} role={2} perms={3}" -f $u, $r.status, $j.data.roleName, $j.data.perms.Count
  $tokens[$u] = $j.data.token
}
$r = Login "duty" "wrong"; $out += "wrong pwd -> " + $r.status + " " + $r.body
$r = Call "GET" "/api/meta/stats" $null $null; $out += "stats no-token -> " + $r.status + " " + $r.body
$r = Call "GET" "/api/meta/stats" $tokens["duty"] $null; $out += "stats duty -> " + $r.status + " " + $r.body
$r = Call "GET" "/api/meta/stats" $tokens["leader"] $null; $out += "stats leader -> " + $r.status + " " + $r.body
$r = Call "GET" "/api/meta/dicts/alarm_level" $tokens["duty"] $null; $out += "dicts duty -> " + $r.status + " " + $r.body.Substring(0, [Math]::Min(130, $r.body.Length))
$r = Call "GET" "/api/ping" $null $null; $out += "ping no-token -> " + $r.status + " " + $r.body
$r = Call "GET" "/api/auth/me" $tokens["engineer"] $null; $out += "me engineer -> " + $r.status + " " + $r.body
$r = Call "GET" "/api/auth/me" "garbage.token.x" $null; $out += "me bad-token -> " + $r.status + " " + $r.body
$out -join "`n"