$ErrorActionPreference='Stop'
$base='http://127.0.0.1:8080'
$redis='D:\redis\redis-cli.exe'
$pass=0; $fail=0
function Check($name,$cond,$detail){ if($cond){ $script:pass++; "PASS  $name" } else { $script:fail++; "FAIL  $name  -> $detail" } }
function Captcha { ((Invoke-WebRequest "$base/api/captcha").Content | ConvertFrom-Json).data }
function CodeOf($key) { ((& $redis GET "netops:captcha:$key") -join '').Trim() }
function Post($path,$body) { $r=Invoke-WebRequest -Uri "$base$path" -Method Post -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 5 -Compress) -SkipHttpErrorCheck; [pscustomobject]@{ status=[int]$r.StatusCode; body=($r.Content | ConvertFrom-Json) } }

Write-Host '--- 1 取验证码 ---'
$c1 = Captcha
$img = $c1.image
$b64 = $img.Substring($img.IndexOf(',')+1)
[IO.File]::WriteAllBytes('target\captcha-sample.png', [Convert]::FromBase64String($b64))
$len = (Get-Item 'target\captcha-sample.png').Length
Check '取验证码返回 32 位 key 与 PNG' ($c1.captchaKey.Length -eq 32 -and $img.StartsWith('data:image/png;base64,') -and $len -gt 500) "key=$($c1.captchaKey) len=$len"
$ttl = [int]((& $redis TTL "netops:captcha:$($c1.captchaKey)") -join '')
Check '答案已写入 Redis 且带 TTL' ($ttl -gt 0) "ttl=$ttl"

Write-Host '--- 2 验证码错误与作废 ---'
$bad = Post '/api/auth/login' @{ username='duty'; password='123456'; captchaKey=$c1.captchaKey; captchaCode='ZZZZ' }
Check '验证码错 -> 400' ($bad.status -eq 400 -and $bad.body.msg -like '*验证码不正确*') "$($bad.status) $($bad.body.msg)"
$reuse = Post '/api/auth/login' @{ username='duty'; password='123456'; captchaKey=$c1.captchaKey; captchaCode='ZZZZ' }
Check '同一 key 第二次使用被拒（一次性）' ($reuse.status -eq 400) "$($reuse.status) $($reuse.body.msg)"

Write-Host '--- 3 正确验证码登录 ---'
$c2 = Captcha
$code2 = CodeOf $c2.captchaKey
$ok = Post '/api/auth/login' @{ username='duty'; password='123456'; captchaKey=$c2.captchaKey; captchaCode=$code2 }
Check '正确验证码 + 正确密码 -> 200' ($ok.status -eq 200 -and $ok.body.data.token.Length -gt 20) "$($ok.status) $($ok.body.msg) code=$code2"
Check '返回岗位与权限（值班员 8 个）' ($ok.body.data.roleName -eq '值班员' -and $ok.body.data.perms.Count -eq 8) "$($ok.body.data.roleName) $($ok.body.data.perms.Count)"
$again = Post '/api/auth/login' @{ username='duty'; password='123456'; captchaKey=$c2.captchaKey; captchaCode=$code2 }
Check '同一 key 第二次使用被拒' ($again.status -eq 400) "$($again.status) $($again.body.msg)"

Write-Host '--- 4 密码错但验证码对 ---'
$c3 = Captcha
$wrongPwd = Post '/api/auth/login' @{ username='duty'; password='badpass'; captchaKey=$c3.captchaKey; captchaCode=(CodeOf $c3.captchaKey) }
Check '验证码对、密码错 -> 401 账号或密码错误' ($wrongPwd.status -eq 401 -and $wrongPwd.body.msg -eq '账号或密码错误') "$($wrongPwd.status) $($wrongPwd.body.msg)"

Write-Host '--- 5 注册 ---'
$c4 = Captcha
$reg = Post '/api/auth/register' @{ username='testuser01'; password='abc123456'; realName='测试员'; captchaKey=$c4.captchaKey; captchaCode=(CodeOf $c4.captchaKey) }
Check '注册成功 -> 200 且角色为值班员' ($reg.status -eq 200 -and $reg.body.data.roleCode -eq 'DUTY' -and $reg.body.data.username -eq 'testuser01') "$($reg.status) $($reg.body.msg)"
$c5 = Captcha
$dup = Post '/api/auth/register' @{ username='testuser01'; password='abc123456'; realName='测试员'; captchaKey=$c5.captchaKey; captchaCode=(CodeOf $c5.captchaKey) }
Check '重复用户名 -> 400' ($dup.status -eq 400 -and $dup.body.msg -like '*已被占用*') "$($dup.status) $($dup.body.msg)"
$c6 = Captcha
$weak = Post '/api/auth/register' @{ username='ab'; password='123'; realName=''; captchaKey=$c6.captchaKey; captchaCode=(CodeOf $c6.captchaKey) }
Check '用户名/密码/姓名不合规 -> 400 字段校验' ($weak.status -eq 400 -and ($weak.body.msg -like '*长度需在*' -or $weak.body.msg -like '*username*')) "$($weak.status) $($weak.body.msg)"
$c6b = Captcha
$badName = Post '/api/auth/register' @{ username='ab'; password='abc123456'; realName='张三'; captchaKey=$c6b.captchaKey; captchaCode=(CodeOf $c6b.captchaKey) }
Check '用户名不合规单独拦截' ($badName.status -eq 400 -and $badName.body.msg -like '*username*') "$($badName.status) $($badName.body.msg)"
$nocap = Post '/api/auth/login' @{ username='duty'; password='123456' }
Check '登录不带验证码字段 -> 400 字段校验' ($nocap.status -eq 400 -and $nocap.body.msg -like '*captcha*') "$($nocap.status) $($nocap.body.msg)"

Write-Host '--- 6 新账号登录与 /me ---'
$c8 = Captcha
$newLogin = Post '/api/auth/login' @{ username='testuser01'; password='abc123456'; captchaKey=$c8.captchaKey; captchaCode=(CodeOf $c8.captchaKey) }
Check '新注册账号可登录' ($newLogin.status -eq 200) "$($newLogin.status) $($newLogin.body.msg)"
$tok = $newLogin.body.data.token
$me = (Invoke-WebRequest -Uri "$base/api/auth/me" -Headers @{ Authorization = "Bearer $tok" } -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '/me 返回本人信息' ($me.code -eq 0 -and $me.data.username -eq 'testuser01' -and $me.data.realName -eq '测试员') "$($me.msg)"
$noToken = (Invoke-WebRequest -Uri "$base/api/auth/me" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '/me 不带 token -> 401' ($noToken.code -eq 401) "$($noToken.code)"

"---- pass=$pass fail=$fail ----"