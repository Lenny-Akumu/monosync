$ErrorActionPreference = 'Stop'
$w = Join-Path $env:RUNNER_TEMP 'upd'
$rel = "$w\rel"; $url = 'http://127.0.0.1:8792/releases'
New-Item -ItemType Directory -Force $rel, "$w\my apps" | Out-Null

function Wait-For($what, $test) {
    # Files vanish for a moment while the installer replaces them.
    foreach ($i in 1..120) { if ($(try { & $test } catch { $false })) { Write-Host "$what UPDATED"; return }; Start-Sleep 1 }
    Get-ChildItem "$env:LOCALAPPDATA\MonoSyncUpdate" -Recurse | ForEach-Object { $_.FullName }
    Get-Content "$env:LOCALAPPDATA\MonoSyncUpdate\updates\install.log" -ErrorAction SilentlyContinue
    throw "$what was not updated"
}
# Not Start-Process -Wait: it also waits for the restarted app, which stays open.
function Update-App($exe, $what) {
    $p = Start-Process $exe -ArgumentList '--self-update', $url -PassThru -NoNewWindow
    $null = $p.Handle
    if (-not $p.WaitForExit(180000)) { throw "${what}: update did not finish" }
    if ($p.ExitCode -ne 0) { throw "${what}: update failed to start" }
}
function Stop-App { Get-Process MonoSync -ErrorAction SilentlyContinue | Stop-Process -Force; Start-Sleep 2 }

Copy-Item -Recurse base "$w\next\MonoSync"
Set-Content "$w\next\MonoSync\app\marker" new
Compress-Archive "$w\next\MonoSync" "$rel\MonoSync-windows-portable.zip"
Copy-Item (Get-ChildItem desktop\build\compose\binaries\main\msi\*60000*.msi) "$rel\MonoSync-1.0.60000.msi"
$server = Start-Process python -ArgumentList '.github\scripts\fake-releases.py', $rel, 8792 -PassThru -NoNewWindow
Start-Sleep 3

$app = "$w\my apps\MonoSync"
Copy-Item -Recurse base $app
Update-App "$app\MonoSync.exe" portable
Wait-For 'PORTABLE' { (Test-Path "$app\app\marker") -and (Get-Process MonoSync -ErrorAction SilentlyContinue) }
Stop-App

$msi = (Get-ChildItem "out\MonoSync-$env:APP_VERSION.msi").FullName
Start-Process msiexec -ArgumentList "/i `"$msi`" /quiet /norestart" -Wait
$app = "$env:LOCALAPPDATA\MonoSync"
if (-not (Test-Path "$app\MonoSync.exe")) { throw 'msi: not installed where the app looks for itself' }
Update-App "$app\MonoSync.exe" msi
Wait-For 'MSI' { (Select-String -Path "$app\app\MonoSync.cfg" -Pattern '1\.0\.60000' -Quiet -ErrorAction SilentlyContinue) -and (Get-Process MonoSync -ErrorAction SilentlyContinue) }
Stop-App
Stop-Process -Id $server.Id
