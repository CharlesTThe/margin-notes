# Checks that no note went missing between the phone and the laptop.
# Lists every capture id in Documents/Margin on the phone (over adb) and in the laptop's Margin folder, and names any
# capture found on one side only, any capture found in more than one file, and any sync conflict copy left over.
#
# Usage: .\scripts\check-sync.ps1
#        .\scripts\check-sync.ps1 -Laptop "D:\elsewhere\Margin"
#        .\scripts\check-sync.ps1 -PhoneCopy .\backups\20261119-101500\Margin    (a folder copied from the phone, no adb)
param(
    [string]$Laptop = (Join-Path $env:USERPROFILE "OneDrive\Margin"),
    [string]$PhoneCopy = ""
)
$ErrorActionPreference = "Stop"
$marker = '<!-- capture: (\S+) at \S+ -->'
$skip = '^(\.|_margin-feedback$)'

# Note: PowerShell names are case-insensitive, so no variable may be called $laptop (it would be the [string] $Laptop).
# capture id -> list of note files ("folder/note.md") it was found in
function Read-Captures([string[]]$lines) {
    $found = @{}
    foreach ($line in $lines) {
        # each line: "<folder>/<note>.md:<marker>"
        if ($line -match "^(.+?\.md):\s*$marker") {
            $file = $Matches[1] -replace '\\', '/'
            $id = $Matches[2]
            if (-not $found.ContainsKey($id)) { $found[$id] = @() }
            $found[$id] += $file
        }
    }
    return $found
}

function Folder-Lines([string]$root) {
    if (-not (Test-Path $root)) { throw "Folder not found: $root" }
    $out = @()
    foreach ($folder in Get-ChildItem -LiteralPath $root -Directory) {
        if ($folder.Name -match $skip) { continue }
        foreach ($note in Get-ChildItem -LiteralPath $folder.FullName -Filter *.md -File) {
            if ($note.Name.StartsWith(".")) { continue }
            foreach ($m in Select-String -LiteralPath $note.FullName -Pattern $marker) {
                $out += "$($folder.Name)/$($note.Name):$($m.Line.Trim())"
            }
        }
    }
    return $out
}

function Phone-Lines {
    $devices = @((adb devices) -match "\tdevice$")
    if (-not $devices) { throw "No phone connected. Check wireless debugging, then: adb devices" }
    $env:ANDROID_SERIAL = ($devices[0] -split "`t")[0]
    # One level down, like Margin itself: Documents/Margin/<article>/<note>.md
    $raw = adb shell "cd /sdcard/Documents/Margin 2>/dev/null && grep -H -E '<!-- capture: [^ ]+ at [^ ]+ -->' */*.md 2>/dev/null"
    return @($raw | Where-Object { $_ -and ($_ -split '/')[0] -notmatch $skip })
}

$phoneSide = if ($PhoneCopy) { "phone copy ($PhoneCopy)" } else { "phone" }
$onPhone = Read-Captures $(if ($PhoneCopy) { Folder-Lines $PhoneCopy } else { Phone-Lines })
$onLaptop = Read-Captures (Folder-Lines $Laptop)

$problems = 0
function Report([string]$title, $items) {
    if (-not $items) { return }
    $script:problems += @($items).Count
    Write-Host ""
    Write-Host $title
    $items | ForEach-Object { Write-Host "  $_" }
}

Report "Only on the $($phoneSide) (not yet on the laptop):" ($onPhone.Keys | Where-Object { -not $onLaptop.ContainsKey($_) } | Sort-Object | ForEach-Object { "$_  in $($onPhone[$_] -join ', ')" })
Report "Only on the laptop (not yet on the phone):" ($onLaptop.Keys | Where-Object { -not $onPhone.ContainsKey($_) } | Sort-Object | ForEach-Object { "$_  in $($onLaptop[$_] -join ', ')" })
foreach ($side in @(@{ Name = $phoneSide; Map = $onPhone }, @{ Name = "laptop"; Map = $onLaptop })) {
    $map = $side.Map
    Report "In more than one file on the $($side.Name) (a sync conflict copy, or a note copied by hand):" ($map.Keys | Where-Object { @($map[$_]).Count -gt 1 } | Sort-Object | ForEach-Object { "$_  in $($map[$_] -join ', ')" })
}

Write-Host ""
Write-Host "Captures: $($onPhone.Count) on the $($phoneSide), $($onLaptop.Count) on the laptop ($Laptop)."
if ($problems -eq 0) { Write-Host "In sync: every capture is on both sides, once." } else { Write-Host "$problems to look at (above). Waiting for a sync is normal for notes made in the last minutes." }
