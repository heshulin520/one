param(
    [string]$Tag = "manual"
)

# One-shot collection: grab both screens, the app's saved layout values, and report.
$root = "C:\instrument-assistant-workspace"
$adb = Join-Path $root ".toolchain\sdk\platform-tools\adb.exe"
$png = Join-Path $root "pngtool.py"

$dev = & $adb devices | Out-String
if ($dev -notmatch "\tdevice") { Write-Output "RESULT=FAIL reason=no_device"; exit 1 }

$stamp = Get-Date -Format "HHmmss"
$d2 = Join-Path $root "cap-$Tag-d2-$stamp.png"
$d0 = Join-Path $root "cap-$Tag-d0-$stamp.png"

& $adb shell "screencap -p -d 2 /data/local/tmp/c2.png" | Out-Null
& $adb pull /data/local/tmp/c2.png $d2 2>&1 | Out-Null
& $adb shell "screencap -p -d 0 /data/local/tmp/c0.png" | Out-Null
& $adb pull /data/local/tmp/c0.png $d0 2>&1 | Out-Null

$lum2 = (& python $png lum $d2 2>&1 | Out-String).Trim()
$lum0 = (& python $png lum $d0 2>&1 | Out-String).Trim()

Write-Output "cluster=$d2 mean_luma=$lum2"
Write-Output "centre=$d0 mean_luma=$lum0"

# Saved layout values the UI persisted (drag offsets etc.)
$prefs = & $adb shell "run-as dev.instrument.embracestudy sh -c 'cat shared_prefs/*.xml'" 2>&1 | Out-String
foreach ($key in @("navigation_card_position", "reference_enabled", "gauge", "layout")) {
    $m = [regex]::Matches($prefs, "<[^>]*name=`"([^`"]*$key[^`"]*)`"[^>]*>([^<]{0,40})</")
    foreach ($x in $m) { Write-Output "pref $($x.Groups[1].Value)=$($x.Groups[2].Value)" }
}

# Projection window frame on display 2, if any
$win = & $adb shell "dumpsys window windows" 2>&1 | Out-String
$blocks = [regex]::Split($win, "Window #\d+ ")
foreach ($b in $blocks) {
    if ($b -match "embracestudy" -and $b -match "mDisplayId=2") {
        if ($b -match "mFrame=\[([^\]]+)\]\[([^\]]+)\]") { Write-Output "presentation_frame=$($Matches[1])-$($Matches[2])" }
        if ($b -match "mAttrs=\{([^\r\n]{0,120})") { Write-Output "presentation_attrs=$($Matches[1])" }
    }
}

Write-Output "RESULT=COLLECTED"
