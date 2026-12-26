param(
    [switch]$Install,
    [switch]$NoBuild,
    [int]$StageMs = 5200,
    [string]$Tag = "auto"
)

# One vehicle trip, every channel: starts the in-app channel matrix, captures Display 2 and the
# compositor proxies on each stage, pulls the app's own artifacts, and prints a field-readable
# verdict. Nothing here needs the operator to read the cluster or tap the screen.

# adb writes routine progress to stderr ("1 file pulled", "error: closed" on a dropped link), and
# under "Stop" PowerShell turns any stderr line into a terminating NativeCommandError that kills the
# stage loop after the first frame. Every step below has an explicit failure check instead, so the
# preference stays Continue and detection stays in the checks.
$ErrorActionPreference = "Continue"
$root = "C:\instrument-assistant-workspace"
$adb = Join-Path $root ".toolchain\sdk\platform-tools\adb.exe"
$png = Join-Path $root "pngtool.py"
$apk = Join-Path $root "InstrumentAssistant\embrace-study\build\outputs\apk\debug\embrace-study-debug.apk"
$pkg = "dev.instrument.embracestudy"
# ParkedProjectionActivity is not exported, so shell cannot start it (Permission Denial: not
# exported from uid). The exported launcher is the door; it forwards the matrix flags.
$activity = "$pkg/.SceneAssistantActivity"
$gapMs = [Math]::Max(150, [Math]::Min(1600, [int]($StageMs / 3)))
$stages = @("dim_light_cold", "dim_light_warm", "dim_full", "classic_direct")

# The first `python` on PATH on this host is a Microsoft Store alias that cannot execute, so
# luma would silently report "missing" for every stage. Probe real interpreters instead.
function Resolve-Python {
    $cands = New-Object System.Collections.Generic.List[string]
    $bundled = Join-Path $env:USERPROFILE ".workbuddy\binaries\python\versions"
    if (Test-Path -LiteralPath $bundled) {
        foreach ($d in @(Get-ChildItem -LiteralPath $bundled -Directory -ErrorAction SilentlyContinue |
            Sort-Object -Property Name -Descending)) {
            $exe = Join-Path $d.FullName "python.exe"
            if (Test-Path -LiteralPath $exe) { $cands.Add($exe) }
        }
    }
    foreach ($name in @("python3", "python", "py")) {
        $cmd = Get-Command $name -ErrorAction SilentlyContinue
        if ($cmd -and $cmd.Source -notmatch "WindowsApps") { $cands.Add($cmd.Source) }
    }
    foreach ($cand in $cands) {
        try {
            $probe = & $cand -c "import sys; print(sys.version_info[0])" 2>&1 | Out-String
            if ($LASTEXITCODE -eq 0 -and $probe.Trim() -match "^3") { return $cand }
        } catch { }
    }
    return ""
}
$py = Resolve-Python

$dev = & $adb devices | Out-String
if ($dev -notmatch "\tdevice") { Write-Output "RESULT=FAIL reason=no_device"; exit 1 }

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$outDir = Join-Path $root "exp-$Tag-$stamp"
New-Item -ItemType Directory -Path $outDir -Force | Out-Null

if ($Install) {
    if (-not $NoBuild) {
        Write-Output "BUILD=start"
        & (Join-Path $root "scripts\build.ps1") -Tasks @(":embrace-study:clean", ":embrace-study:assembleDebug") | Out-Null
        if (-not (Test-Path $apk)) { Write-Output "RESULT=FAIL reason=no_apk"; exit 1 }
    }
    Write-Output "INSTALL=start"
    & $adb install -r -d $apk 2>&1 | Out-String | Write-Output
}

# A real cold start: kill the process so the first light-DIM stage has no warm binder behind it.
& $adb shell "am force-stop $pkg" | Out-Null
Start-Sleep -Milliseconds 600

# Optional but decisive: note whether a map is navigating right now, so the conflict answer is
# tied to a scenario instead of a guess made after the fact.
$naviBefore = (& $adb shell "dumpsys activity services 2>/dev/null | grep -i -c navigation" | Out-String).Trim()

$t0 = Get-Date
$startOutput = & $adb shell "am start -W -n $activity --ez $pkg.extra.AUTO_DIRECT true --ez $pkg.extra.EXPERIMENT true --ei $pkg.extra.EXPERIMENT_STAGE_MS $StageMs" 2>&1 | Out-String
Write-Output "START=$($startOutput.Trim() -replace "`r?`n", " | ")"
if ($startOutput -notmatch "Status: ok") { Write-Output "RESULT=FAIL reason=am_start"; exit 1 }

# Capture near the end of each dwell but before the stage stops its window.
for ($i = 0; $i -lt $stages.Count; $i++) {
    $target = $t0.AddMilliseconds(900 + $i * ($StageMs + $gapMs) + $StageMs * 0.8)
    $wait = ($target - (Get-Date)).TotalMilliseconds
    if ($wait -gt 0) { Start-Sleep -Milliseconds ([int]$wait) }

    $name = $stages[$i]
    $remote = "/data/local/tmp/exp-$($i + 1).png"
    & $adb shell "screencap -p -d 2 $remote" | Out-Null
    $shot = Join-Path $outDir ("display2-{0}-{1}.png" -f ($i + 1), $name)
    & $adb pull $remote $shot 2>&1 | Out-Null
    $luma = "missing"
    if ((Test-Path $shot) -and $py) { $luma = (& $py $png lum $shot 2>&1 | Out-String).Trim() }

    $disp = & $adb shell "dumpsys display" 2>&1 | Out-String
    Set-Content -Path (Join-Path $outDir ("probe-{0}-{1}-display.txt" -f ($i + 1), $name)) -Value $disp -Encoding utf8

    $win = & $adb shell "dumpsys window windows" 2>&1 | Out-String
    Set-Content -Path (Join-Path $outDir ("probe-{0}-{1}-windows-raw.txt" -f ($i + 1), $name)) -Value $win -Encoding utf8
    $blocks = [regex]::Split($win, "Window #")
    $own = ($blocks | Where-Object { $_ -match "embracestudy" }) -join "`n"
    $visible = if ($own -match "isVisible=true" -or $own -match "mHasSurface=true") { "surface_present" } else { "no_surface" }
    Set-Content -Path (Join-Path $outDir ("probe-{0}-{1}-windows-own.txt" -f ($i + 1), $name)) -Value $own -Encoding utf8

    $layers = & $adb shell "dumpsys SurfaceFlinger --list" 2>&1 | Out-String
    $ownLayers = (($layers -split "`r?`n") | Where-Object { $_ -match "embracestudy" }) -join "`n"
    Set-Content -Path (Join-Path $outDir ("probe-{0}-{1}-layers.txt" -f ($i + 1), $name)) -Value $ownLayers -Encoding utf8

    Write-Output ("STAGE {0}/{1} {2} luma={3} window={4} layers={5}" -f ($i + 1), $stages.Count, $name, $luma, $visible, $(if ($ownLayers) { "own_layer_present" } else { "no_own_layer" }))
}

Start-Sleep -Milliseconds 1500

# Pull the app's own artifacts: per-stage JSON, DIM trace and the probe text it managed to write.
$remoteDir = "/sdcard/Android/data/$pkg/files/experiments"
$listing = & $adb shell "ls $remoteDir 2>/dev/null" | Out-String
$names = ($listing -split "`r?`n") | Where-Object { $_ -match "^\d{8}-\d{6}$" } | Sort-Object
$pulled = ""
if ($names) {
    $latest = $names[-1]
    $pulled = Join-Path $outDir $latest
    & $adb pull "$remoteDir/$latest" $pulled 2>&1 | Out-Null
    Write-Output "PULLED=$pulled"
} else {
    Write-Output "PULLED=none reason=no_experiment_dir"
}

$report = if ($pulled) { Join-Path $pulled "experiment.json" } else { $null }
if ($report -and (Test-Path $report)) {
    $j = Get-Content $report -Raw | ConvertFrom-Json
    Write-Output ("REPORT version={0} api={1} stages={2} stage_ms={3}" -f $j.version_name, $j.android_api, $j.stage_count, $j.stage_ms)
    foreach ($s in $j.stages) {
        $late = $s.late
        $dimStage = if ($late.dim) { $late.dim.stage } else { "-" }
        $showing = if ($late.window) { $late.window.presentation_showing } else { $false }
        Write-Output ("  [{0}] {1} channel={2} showing={3} dim={4} nav_domain={5} ref_frames={6} display2={7}" -f `
            $s.index, $s.name, $s.channel, $showing, $dimStage, $s.requested_navigation_domain, $late.reference.frames, $late.display.exists)
    }
    $v = $j.verdict
    Write-Output ("VERDICT light={0} cold_regression={1} full={2} classic_in_app={3} map_conflict={4}" -f `
        $v.dim_light_window_present_proxy, $v.dim_light_cold_start_regression, $v.dim_full_window_present_proxy, `
        $v.classic_window_present_in_app_only, $v.map_conflict_structural)
} else {
    Write-Output "REPORT=missing"
}

$naviAfter = (& $adb shell "dumpsys activity services 2>/dev/null | grep -i -c navigation" | Out-String).Trim()
Write-Output "NAVI_SERVICES before=$naviBefore after=$naviAfter"
Write-Output "OUT=$outDir"
Write-Output "RESULT=COLLECTED"
