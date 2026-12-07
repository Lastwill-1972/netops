# 登录/注册现在都要验证码：取一张图、从 Redis 读出答案，拼成请求体。
$script:RedisCli = "D:\redis\redis-cli.exe"

function LoginBodyObj($u, $p) {
  $c = (Invoke-RestMethod -Uri "$base/api/captcha").data
  $code = ((& $script:RedisCli GET "netops:captcha:$($c.captchaKey)") -join "").Trim()
  @{ username = $u; password = $p; captchaKey = $c.captchaKey; captchaCode = $code }
}

function LoginBody($u, $p) { (LoginBodyObj $u $p) | ConvertTo-Json }
