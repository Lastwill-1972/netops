$ErrorActionPreference = "Stop"
$p = Start-Process -FilePath "java" -ArgumentList "-jar","target\ops-0.0.1-SNAPSHOT.jar" -RedirectStandardOutput "logs\app-out.log" -RedirectStandardError "logs\app-err.log" -PassThru -WindowStyle Hidden
for ($i = 0; $i -lt 80; $i++) { Start-Sleep -Milliseconds 500; if (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue) { break } }
"PID=" + $p.Id
"Listen=" + [bool](Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)
(Invoke-WebRequest -Uri "http://127.0.0.1:8080/api/ping" -SkipHttpErrorCheck).Content
Get-Content logs\app-out.log -Tail 3