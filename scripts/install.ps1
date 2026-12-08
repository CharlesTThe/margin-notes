# Backs up the phone's notes, then builds, installs and launches a debug build of Margin on the connected phone.
# Usage: .\scripts\install.ps1
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

$devices = @((adb devices) -match "\tdevice$")
if (-not $devices) { throw "No phone connected. Run: adb connect <ip>:<port>; Android calls this Wireless debugging." }
# After `adb connect`, the same phone often also appears under its wireless-debugging name; talk to one entry only.
$env:ANDROID_SERIAL = ($devices[0] -split "`t")[0]

# 1. Safety copy of the phone's notes before every install (PRD, Data model rules)
$probe = adb shell "ls /sdcard/Documents/Margin 2>/dev/null"
if ($LASTEXITCODE -eq 0 -and $probe) {
    $backup = Join-Path $root ("backups\" + (Get-Date -Format "yyyyMMdd-HHmmss"))
    New-Item -ItemType Directory -Force $backup | Out-Null
    adb pull /sdcard/Documents/Margin $backup | Out-Null
    Write-Host "Backed up phone notes to $backup"
} else {
    Write-Host "No Documents/Margin on the phone yet; nothing to back up."
}

# 2. Build and install
& "$root\gradlew.bat" -p $root ":app:installDebug"
if ($LASTEXITCODE -ne 0) { throw "Build or install failed." }

# 3. Launch
$appId = "app.margin"
# monkey prints its arguments on stderr; discard them on the phone, or Windows PowerShell treats them as an error
adb shell "monkey -p $appId -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"
Write-Host "Installed and launched $appId"
