<#
.SYNOPSIS
    Read-only LYNK OS N head-unit evidence collector for the InstrumentAssistant project.

.DESCRIPTION
    Captures firmware, package, display, service, settings and MediaSession evidence needed
    for real-vehicle adaptation, and saves them to one folder that can be brought back for
    analysis. Optionally pulls APKs (static analysis only). Never installs, roots, changes
    settings, force-stops services, or writes anything outside /sdcard temp screenshots.

.EXAMPLE
    .\collect-device-info.ps1 -Serial <adb-serial>
    Play a song in the car music app first, then run this, so dumpsys media_session is useful.

.EXAMPLE
    .\collect-device-info.ps1 -Serial <adb-serial> -Pull com.geely.flymelink,com.xiaoba.launcher -Screenshots
#>
param(
    [Parameter(Mandatory = $true)][string]$Serial,
    [string[]]$Pull = @(),
    [switch]$Screenshots,
    [string]$OutDir
)

$ErrorActionPreference = "Continue"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
# adb lookup order: kit-local platform-tools, repo toolchain, PATH (portable laptop kit)
$candidates = @(
    (Join-Path $PSScriptRoot "platform-tools\adb.exe"),
    (Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe")
)
$adb = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $adb) {
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { $adb = $cmd.Source }
}
if (-not $adb) { throw "adb.exe not found. Ship platform-tools next to this script or install Android platform-tools." }

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
# Output next to the repo workspace when present; otherwise next to the script (portable laptop kit)
$defaultBase = if (Test-Path -LiteralPath (Join-Path $workspace ".toolchain")) { $workspace } else { $PSScriptRoot }
if (-not $OutDir) { $OutDir = Join-Path $defaultBase ("device-dumps\" + ($Serial -replace '[^\w.-]','_') + "-" + $stamp) }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$summary = Join-Path $OutDir "summary.txt"
("device info pack  stamp=$stamp  serial=$Serial  (read-only collection)") | Set-Content -LiteralPath $summary -Encoding UTF8

function Invoke-Adb {
    param([string[]]$Arguments)
    $out = & $adb -s $Serial @Arguments 2>&1
    [pscustomobject]@{ Exit = $LASTEXITCODE; Lines = @($out | ForEach-Object { "$_" }) }
}

function Save-Section {
    param([string]$Label, [string[]]$Arguments, [string]$FileName)
    $r = Invoke-Adb $Arguments
    $path = Join-Path $OutDir $FileName
    Set-Content -LiteralPath $path -Value $r.Lines -Encoding UTF8
    ("[{0}] adb {1} -> {2} (exit={3}, {4} lines)" -f $Label, ($Arguments -join ' '), $FileName, $r.Exit, $r.Lines.Count) | Add-Content -LiteralPath $summary -Encoding UTF8
    return $r
}

Write-Host "Read-only checks only. Device must be parked and authorized."
$state = Invoke-Adb @("get-state")
("get-state: " + ($state.Lines -join ' ')) | Add-Content -LiteralPath $summary -Encoding UTF8

# 1. Firmware identity (full build id still unconfirmed for this car)
$props = Save-Section "props" @("shell","getprop") "props.txt"
foreach ($p in @("ro.product.manufacturer","ro.product.model","ro.product.device","ro.build.version.release","ro.build.version.sdk","ro.build.display.id","ro.build.version.incremental","ro.flyme.version","ro.bootloader")) {
    $prefix = "[" + $p + "]"
    $v = ($props.Lines | Where-Object { $_.StartsWith($prefix) } | Select-Object -First 1)
    ("  {0} = {1}" -f $p, $v) | Add-Content -LiteralPath $summary -Encoding UTF8
}

# 2. Package inventory (does flymelink / cluster / nav / music apps exist?)
Save-Section "packages-system" @("shell","pm","list","packages","-s") "packages-system.txt" | Out-Null
Save-Section "packages-user" @("shell","pm","list","packages","-3") "packages-user.txt" | Out-Null
Save-Section "features" @("shell","pm","list","features") "features.txt" | Out-Null
Save-Section "users" @("shell","pm","list","users") "users.txt" | Out-Null

$all = @()
$all += (Get-Content -LiteralPath (Join-Path $OutDir "packages-system.txt"))
$all += (Get-Content -LiteralPath (Join-Path $OutDir "packages-user.txt"))
$patterns = 'flyme','geely','lynk','lvn','cluster','speedo','instrument','dash','carplay','carlife','hicar','iccoa','carlink','autonavi','amap','gaode','map','navi','music','qq','netease','cloudmusic','ximalaya','radio','launcher','xiaoba','xbcars','vehicle','car\.','diplay','mirror'
$interesting = $all | ForEach-Object { if ($_ -match '^package:([^=]+)') { $Matches[1] } } | Where-Object { $pkg = $_; ($patterns | Where-Object { $pkg -match $_ }).Count -gt 0 } | Sort-Object -Unique
Set-Content -LiteralPath (Join-Path $OutDir "packages-interesting.txt") -Value $interesting -Encoding UTF8
("interesting packages: " + $interesting.Count) | Add-Content -LiteralPath $summary -Encoding UTF8

# Per-package detail (versions, code path, requested permissions) capped to keep size sane
$detailFile = Join-Path $OutDir "packages-detail.txt"
New-Item -ItemType Directory -Force -Path (Join-Path $OutDir "packages-detail") | Out-Null
$count = 0
foreach ($pkg in $interesting) {
    if ($count -ge 40) { break }
    $count++
    $r = Invoke-Adb @("shell","dumpsys","package",$pkg)
    $keep = $r.Lines | Where-Object { $_ -match 'versionName|versionCode|codePath|primaryAbi|requested permissions|install permissions|Signatures|sharedUser|pkgSetting' }
    ("`n===== $pkg =====") | Add-Content -LiteralPath $detailFile -Encoding UTF8
    ($keep | Select-Object -First 80) | Add-Content -LiteralPath $detailFile -Encoding UTF8
}

# 3. Displays and cluster link (resolves the unfixed instrument Display ID question)
Save-Section "wm-size" @("shell","wm","size") "displays.txt" | Out-Null
Add-Content -LiteralPath (Join-Path $OutDir "displays.txt") -Value "===== wm density =====" -Encoding UTF8
(Invoke-Adb @("shell","wm","density")).Lines | Add-Content -LiteralPath (Join-Path $OutDir "displays.txt") -Encoding UTF8
Add-Content -LiteralPath (Join-Path $OutDir "displays.txt") -Value "===== dumpsys display =====" -Encoding UTF8
Save-Section "display" @("shell","dumpsys","display") "display-dump.txt" | Out-Null
Get-Content -LiteralPath (Join-Path $OutDir "display-dump.txt") | Add-Content -LiteralPath (Join-Path $OutDir "displays.txt") -Encoding UTF8
Save-Section "surfaceflinger" @("shell","dumpsys","SurfaceFlinger","--display-id") "surfaceflinger.txt" | Out-Null
Save-Section "window" @("shell","dumpsys","window","displays") "window.txt" | Out-Null
Save-Section "activities" @("shell","dumpsys","activity","activities") "activities.txt" | Out-Null

# 4. OEM services and vehicle data path
Save-Section "services" @("shell","service","list") "services.txt" | Out-Null
Save-Section "car_service" @("shell","dumpsys","car_service") "car_service.txt" | Out-Null

# 5. Music / player integration evidence (run while a song is playing)
Save-Section "media_session" @("shell","dumpsys","media_session") "media_session.txt" | Out-Null

# 6. Relevant settings (how installed launchers/apps hook in)
$settingsFile = Join-Path $OutDir "settings.txt"
foreach ($s in @("global overlay_display_devices","secure enabled_accessibility_services","secure enabled_notification_listeners","global air_mode_on")) {
    $parts = $s -split ' ',2
    $r = Invoke-Adb @("shell","settings","get",$parts[0],$parts[1])
    ("{0} {1} = {2}" -f $parts[0],$parts[1],($r.Lines -join ' ')) | Add-Content -LiteralPath $settingsFile -Encoding UTF8
}
Get-Content -LiteralPath $settingsFile | Add-Content -LiteralPath $summary -Encoding UTF8

# 7. Optional screenshots (secure-flagged surfaces may come back black)
if ($Screenshots) {
    New-Item -ItemType Directory -Force -Path (Join-Path $OutDir "screens") | Out-Null
    $r = Invoke-Adb @("shell","screencap","-p","/sdcard/codex-screen-0.png")
    if ($r.Exit -eq 0) {
        Invoke-Adb @("pull","/sdcard/codex-screen-0.png",(Join-Path $OutDir "screens")) | Out-Null
        Invoke-Adb @("shell","rm","/sdcard/codex-screen-0.png") | Out-Null
        "[screens] pulled display0 screenshot" | Add-Content -LiteralPath $summary -Encoding UTF8
    } else {
        "[screens] screencap failed (exit=$($r.Exit))" | Add-Content -LiteralPath $summary -Encoding UTF8
    }
}

# 8. Optional APK pull for static analysis (base APKs only; never reinstallable, keys stay on device)
if ($Pull.Count -gt 0) {
    $apkDir = Join-Path $OutDir "apks"
    New-Item -ItemType Directory -Force -Path $apkDir | Out-Null
    foreach ($pkg in $Pull) {
        $paths = (Invoke-Adb @("shell","pm","path",$pkg)).Lines | Where-Object { $_ -match '^package:' } | ForEach-Object { $_ -replace '^package:','' }
        if (-not $paths) { "[pull] $pkg NOT installed" | Add-Content -LiteralPath $summary -Encoding UTF8; continue }
        foreach ($remote in $paths) {
            $leaf = [IO.Path]::GetFileNameWithoutExtension($remote)
            $dest = Join-Path $apkDir ($pkg + "__" + $leaf + ".apk")
            Invoke-Adb @("pull",$remote,$dest) | Out-Null
            ("[pull] {0} {1} -> {2}" -f $pkg,$remote,$dest) | Add-Content -LiteralPath $summary -Encoding UTF8
        }
    }
}

Write-Host "Done. Bring back the whole folder:"
Write-Host $OutDir
Write-Host "Tips: run once while a song plays (media_session), and once while CarPlay/HiCar/phone-link is active if available."
