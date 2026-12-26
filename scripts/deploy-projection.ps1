param(
    [switch]$SkipBuild,
    [switch]$SkipInstall,
    [int]$WaitSeconds = 8
)

$ErrorActionPreference = "Continue"
$root = "C:\instrument-assistant-workspace"
$adb = Join-Path $root ".toolchain\sdk\platform-tools\adb.exe"
$apk = Join-Path $root "InstrumentAssistant\embrace-study\build\outputs\apk\debug\embrace-study-debug.apk"

function Fail([string]$why) {
    Write-Output "RESULT=FAIL reason=$why"
    exit 1
}

# 0. device
$dev = & $adb devices 2>&1 | Out-String
if ($dev -notmatch "device\s*$" -and $dev -notmatch "device\s*\r?\n") {
    if ($dev -notmatch "\tdevice") { Fail "no_device" }
}

# 1. build
if (-not $SkipBuild) {
    $out = & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root "scripts\build.ps1") -Tasks ":embrace-study:assembleDebug" 2>&1
    if ($out -notmatch "BUILD SUCCESSFUL") { Write-Output ($out | Select-Object -Last 12); Fail "build_failed" }
}

# 2. install
if (-not $SkipInstall) {
    $ins = & $adb install -r $apk 2>&1 | Out-String
    if ($ins -notmatch "Success") { Write-Output $ins; Fail "install_failed" }
}

# 3. display inventory before launch
$dispBefore = & $adb shell "dumpsys display" 2>&1 | Out-String
$d2State = "unknown"
$m = [regex]::Match($dispBefore, 'mDisplayId=2[\s\S]{0,400}?state\s+(\w+)')
if ($m.Success) { $d2State = $m.Groups[1].Value }

# 4. launch straight into classic direct
& $adb shell "am force-stop dev.instrument.embracestudy" | Out-Null
Start-Sleep -Seconds 2
& $adb shell "am start -f 0x10008000 -n dev.instrument.embracestudy/.SceneAssistantActivity --ez dev.instrument.embracestudy.extra.AUTO_DIRECT true --ez dev.instrument.embracestudy.extra.AUTO_CONFIRM true" | Out-Null
Start-Sleep -Seconds $WaitSeconds

# 5. did a presentation window actually land on display 2
$win = & $adb shell "dumpsys window windows" 2>&1 | Out-String
$blocks = [regex]::Split($win, "Window #\d+ ")
$present = $false
$presentDetail = ""
foreach ($b in $blocks) {
    if ($b -match "embracestudy" -and $b -match "mDisplayId=2") {
        $present = $true
        if ($b -match "mFrame=\[([^\]]+)\]\[([^\]]+)\]") { $presentDetail = "frame=$($Matches[1])-$($Matches[2])" }
    }
}

# 6. grab evidence
$stamp = Get-Date -Format "HHmmss"
$d2 = Join-Path $root "run-d2-$stamp.png"
$d0 = Join-Path $root "run-d0-$stamp.png"
& $adb shell "screencap -p -d 2 /data/local/tmp/rd2.png" | Out-Null
& $adb pull /data/local/tmp/rd2.png $d2 2>&1 | Out-Null
& $adb shell "screencap -p -d 0 /data/local/tmp/rd0.png" | Out-Null
& $adb pull /data/local/tmp/rd0.png $d0 2>&1 | Out-Null

# 7. is the projection surface actually drawing (non-black pixels)
$lum = & python (Join-Path $root "pngtool.py") lum $d2 2>&1 | Out-String
$dark = $false
if ($lum -match "([\d.]+)") { if ([double]$Matches[1] -lt 4) { $dark = $true } }

# 8. app's own refusal text, if any
$statusLine = ""
$top = & $adb shell "dumpsys activity top" 2>&1 | Out-String
if ($top -match "mText=([^\r\n]{0,80})") { $statusLine = $Matches[1] }

Write-Output "display2_state=$d2State"
Write-Output "presentation_on_display2=$present $presentDetail"
Write-Output "d2_mean_luma=$($lum.Trim())"
Write-Output "screenshots=$d2 ; $d0"
if ($present -and -not $dark) { Write-Output "RESULT=OK" }
elseif ($present -and $dark) { Write-Output "RESULT=BLACK reason=window_present_but_surface_empty" }
else { Write-Output "RESULT=NO_PRESENTATION reason=window_not_on_display2 status=$statusLine" }
