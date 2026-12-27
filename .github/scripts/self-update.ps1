$ErrorActionPreference = 'Stop'
$w = Join-Path $env:RUNNER_TEMP 'upd'
$rel = "$w\rel"; $url = 'http://127.0.0.1:8792/releases'
New-Item -ItemType Directory -Force $rel, "$w\мої програми" | Out-Null

function Wait-For($what, $test) {
    foreach ($i in 1..120) { if (& $test) { Write-Host "$what UPDATED"; return }; Start-Sleep 1 }
    Get-ChildItem "$env:LOCALAPPDATA\MonoSyncUpdate" -Recurse | ForEach-Object { $_.FullName }
    Get-Content "$env:LOCALAPPDATA\MonoSyncUpdate\updates\install.log" -ErrorAction SilentlyContinue
    throw "$what was not updated"
}
function Stop-App { Get-Process MonoSync -ErrorAction SilentlyContinue | Stop-Process -Force; Start-Sleep 2 }

Copy-Item -Recurse base "$w\next\MonoSync"
Set-Content "$w\next\MonoSync\app\marker" new
Compress-Archive "$w\next\MonoSync" "$rel\MonoSync-windows-portable.zip"
Copy-Item (Get-ChildItem desktop\build\compose\binaries\main\msi\*60000*.msi) "$rel\MonoSync-1.0.60000.msi"
$server = Start-Process python -ArgumentList '.github\scripts\fake-releases.py', $rel, 8792 -PassThru -NoNewWindow
Start-Sleep 3

$app = "$w\мої програми\MonoSync"
Copy-Item -Recurse base $app
$p = Start-Process "$app\MonoSync.exe" -ArgumentList '--self-update', $url -PassThru -Wait -NoNewWindow
if ($p.ExitCode -ne 0) { throw 'portable: update failed to start' }
Wait-For 'PORTABLE' { (Test-Path "$app\app\marker") -and (Get-Process MonoSync -ErrorAction SilentlyContinue) }
Stop-App

$msi = (Get-ChildItem "out\MonoSync-$env:APP_VERSION.msi").FullName
Start-Process msiexec -ArgumentList "/i `"$msi`" /quiet /norestart" -Wait
$app = "$env:LOCALAPPDATA\MonoSync"
if (-not (Test-Path "$app\MonoSync.exe")) { throw 'msi: not installed where the app looks for itself' }
$p = Start-Process "$app\MonoSync.exe" -ArgumentList '--self-update', $url -PassThru -Wait -NoNewWindow
if ($p.ExitCode -ne 0) { throw 'msi: update failed to start' }
Wait-For 'MSI' { (Select-String -Path "$app\app\MonoSync.cfg" -Pattern '1\.0\.60000' -Quiet -ErrorAction SilentlyContinue) -and (Get-Process MonoSync -ErrorAction SilentlyContinue) }
Stop-App
Stop-Process -Id $server.Id
