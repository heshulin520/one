param(
    [ValidateRange(5554, 5580)][int]$Port = 5560,
    [switch]$NoWindow,
    [ValidateRange(20, 10000)][int]$FrameThreshold = 20,
    [ValidateRange(1, 15)][int]$FrameWaitMinutes = 8,
    # The loading skeleton also renders frames. Require enough non-gray pixels
    # in a real screenshot so a gray placeholder page cannot pass validation.
    [ValidateRange(0.1, 100.0)][double]$ContentColorThreshold = 2.0,
    [ValidateRange(5, 300)][int]$StabilitySeconds = 30
)

$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
$serial = "emulator-$Port"
$packageName = "com.netease.cloudmusic.iot"
# Use the package-relative form shown by PackageManager. This also allows us to
# enable a component that may retain a disabled state across cold boots.
$activity = "$packageName/.app.LoadingActivity"
$startScript = Join-Path $PSScriptRoot "start-arm64-emulator.ps1"
$workaroundScript = Join-Path $PSScriptRoot "apply-arm64-runtime-workarounds.ps1"
$sdcard = Join-Path $workspace ".toolchain\arm64-image-check\sdcard-test.img"
$scrcpy = Join-Path $workspace ".toolchain\scrcpy\v5.0.1\scrcpy-win64-v5.0.1\scrcpy.exe"

foreach ($path in @($adb, $startScript, $workaroundScript, $sdcard)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) {
        throw "Missing required file: $path"
    }
}
if ($Port -eq 5582 -or $Port -eq 5584) {
    throw "Ports 5582 and 5584 are reserved for other test devices."
}

function Test-DeviceOnline {
    $state = (& $adb -s $serial get-state 2>$null | Out-String).Trim()
    return $state -eq "device"
}

function Get-RenderedFrameCount {
    $gfxInfo = (& $adb -s $serial shell "dumpsys gfxinfo $packageName" 2>$null |
        Out-String)
    $match = [regex]::Match($gfxInfo, "Total frames rendered:\s*(\d+)")
    if (!$match.Success) {
        return -1
    }
    return [int]$match.Groups[1].Value
}

function Get-ScreenshotContent {
    param([string]$LocalPath)

    $remotePath = "/sdcard/netease-content-check.png"
    & $adb -s $serial shell screencap -p $remotePath 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0) {
        return $null
    }
    & $adb -s $serial pull $remotePath $LocalPath 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $LocalPath -PathType Leaf)) {
        return $null
    }

    Add-Type -AssemblyName System.Drawing
    $bitmap = [System.Drawing.Bitmap]::new($LocalPath)
    $samples = 0
    $colorful = 0
    $colors = [System.Collections.Generic.HashSet[int]]::new()
    try {
        # Sampling every eighth pixel is sufficient to distinguish a mostly
        # gray skeleton from loaded cover art while keeping TCG screenshots fast.
        for ($y = 0; $y -lt $bitmap.Height; $y += 8) {
            for ($x = 0; $x -lt $bitmap.Width; $x += 8) {
                $pixel = $bitmap.GetPixel($x, $y)
                $maximum = [Math]::Max(
                    $pixel.R, [Math]::Max($pixel.G, $pixel.B)
                )
                $minimum = [Math]::Min(
                    $pixel.R, [Math]::Min($pixel.G, $pixel.B)
                )
                if ($maximum - $minimum -gt 45 -and $maximum -gt 80) {
                    $colorful++
                }
                [void]$colors.Add(
                    ($pixel.R -shl 16) -bor ($pixel.G -shl 8) -bor $pixel.B
                )
                $samples++
            }
        }
        $colorfulPercent = if ($samples -gt 0) {
            100.0 * $colorful / $samples
        } else {
            0.0
        }
        return [pscustomobject]@{
            visible = $colorfulPercent -ge $ContentColorThreshold
            colorful_percent = [Math]::Round($colorfulPercent, 1)
            unique_sampled_colors = $colors.Count
            width = $bitmap.Width
            height = $bitmap.Height
            local_path = $LocalPath
        }
    } finally {
        $bitmap.Dispose()
    }
}

function Wait-SystemReady {
    param([switch]$RequirePackage)
    $deadline = (Get-Date).AddMinutes(4)
    do {
        Start-Sleep -Seconds 5
        $services = (& $adb -s $serial shell "service list" 2>$null | Out-String)
        $packagePath = (& $adb -s $serial shell "cmd package path $packageName" 2>$null |
            Out-String).Trim()
        $activities = (& $adb -s $serial shell "dumpsys activity activities" 2>$null |
            Out-String)
        if ($services -match "activity: \[android\.app\.IActivityManager\]" -and
            $activities -match "mResumedActivity:\s+ActivityRecord" -and
            (!$RequirePackage -or $packagePath -match "^package:/")) {
            return
        }
        if ((Get-Date) -gt $deadline) {
            throw "Android ActivityManager or its resumed activity did not become ready."
        }
    } while ($true)
}

if (!(Test-DeviceOnline)) {
    Write-Output "Starting Android 9 ARM64 with compatible cortex-a57 CPU..."
    & $startScript -Port $Port -Engine 37.4.2 -Image r01 `
        -AvdName OSNPreviewArm64DecryptedV2 -Cpu cortex-a57 -Cores 1 `
        -Gpu off -SdCard $sdcard -DisableUserdataEncryption
}

$deadline = (Get-Date).AddMinutes(8)
do {
    Start-Sleep -Seconds 5
    if ((Get-Date) -gt $deadline) {
        throw "Android did not expose PackageManager within eight minutes."
    }
} until ((Test-DeviceOnline) -and
    ((& $adb -s $serial shell "cmd package list packages 2>/dev/null | wc -l" 2>$null |
        Out-String).Trim() -ne "0"))

# The r01 Android 9 ARM64 image ships crashing media/audio HALs. They enter a
# restart loop early enough to prevent sys.boot_completed from being published.
# Apply the runtime-only bind mounts as soon as PackageManager is available,
# rather than waiting for a boot flag that the HAL crash loop may block.
& $workaroundScript -Port $Port

$bootDeadline = (Get-Date).AddMinutes(5)
do {
    $boot = (& $adb -s $serial shell getprop sys.boot_completed 2>$null |
        Out-String).Trim()
    if ($boot -eq "1") { break }
    & $adb -s $serial shell "input keyevent 82" 2>$null | Out-Null
    Start-Sleep -Seconds 5
    if ((Get-Date) -gt $bootDeadline) {
        throw "Android services are ready, but sys.boot_completed did not become 1."
    }
} while ($true)

Wait-SystemReady

& $adb -s $serial shell @'
settings put global hide_error_dialogs 1
settings put global window_animation_scale 0
settings put global transition_animation_scale 0
settings put global animator_duration_scale 0
settings put system screen_off_timeout 2147483647
settings put secure immersive_mode_confirmations confirmed
svc power stayon true
'@

# A resumed Activity can still be frozen behind a display timeout in this
# software-emulated image, so explicitly power on and dismiss the keyguard.
& $adb -s $serial shell "input keyevent 224" 2>$null | Out-Null
& $adb -s $serial shell "wm dismiss-keyguard" 2>$null | Out-Null

# ART's optimized code and JIT produce intermittent Kotlin/Moshi segfaults under
# x86-host ARM64 TCG. Force verified dex plus interpreter execution for this
# compatibility-only device. This is slower, but it has remained stable where
# speed/JIT repeatedly aborted during startup.
$useJit = (& $adb -s $serial shell getprop dalvik.vm.usejit 2>$null |
    Out-String).Trim()
$timeoutMultiplier = (& $adb -s $serial shell getprop ro.hw_timeout_multiplier 2>$null |
    Out-String).Trim()
if ($useJit -ne "false" -or $timeoutMultiplier -ne "10") {
    & $adb -s $serial root | Out-Null
    & $adb -s $serial shell setprop dalvik.vm.usejit false
    & $adb -s $serial shell setprop dalvik.vm.usejitprofiles false
    & $adb -s $serial shell setprop ro.hw_timeout_multiplier 10
    & $adb -s $serial shell setprop ctl.restart zygote
    Wait-SystemReady -RequirePackage
} else {
    Wait-SystemReady -RequirePackage
}

function Get-PackageDexoptStatus {
    foreach ($attempt in 1..3) {
        $dexopt = (& $adb -s $serial shell "dumpsys package dexopt" 2>$null |
            Out-String)
        $match = [regex]::Match(
            $dexopt,
            [regex]::Escape("[$packageName]") +
                "[\s\S]*?arm64:\s*\[status=([^\]]+)\]"
        )
        if ($match.Success) {
            return $match.Groups[1].Value
        }
        Start-Sleep -Seconds 2
    }
    return $null
}

$dexoptStatus = Get-PackageDexoptStatus
if ($dexoptStatus -ne "verify") {
    Write-Output "Recompiling $packageName in verify mode (JIT disabled)..."
    $compileOutput = (& $adb -s $serial shell `
        "cmd package compile -m verify -f $packageName" 2>&1 | Out-String)
    $compileOutput | Out-Host
    if ($LASTEXITCODE -ne 0 -or
        $compileOutput -match "Failure|Error|Exception") {
        Write-Output (
            "WARNING: verify compilation did not complete. Continuing with " +
            "the single-vCPU runtime and the strict display/frame checks."
        )
    }
    $dexoptStatus = Get-PackageDexoptStatus
}

$packageInfo = & $adb -s $serial shell "dumpsys package $packageName"
if (($packageInfo | Out-String) -notmatch "primaryCpuAbi=arm64-v8a") {
    throw "$packageName is not installed with primaryCpuAbi=arm64-v8a."
}

# The launcher Activity can retain a disabled component state. Android reports
# that as "does not exist" from both `am start` and direct intent resolution.
$enableOutput = (& $adb -s $serial shell "pm enable --user 0 $activity" 2>&1 |
    Out-String)
$enableOutput | Out-Host
if ($LASTEXITCODE -ne 0 -or $enableOutput -match "Exception|Error") {
    throw "Could not enable the NetEase launcher Activity."
}

# This emulator also hosts an OSN collector. It can reclaim the foreground
# while NetEase is being validated, which resets gfxinfo and invalidates the
# screenshot-based stability check.
$collectorPackage = "dev.instrument.osncollector"
if ((& $adb -s $serial shell "pm path $collectorPackage" 2>$null |
    Out-String) -match "^package:") {
    & $adb -s $serial shell "am force-stop $collectorPackage" 2>$null |
        Out-Null
}

Write-Output "Starting $packageName..."
$startOutput = (& $adb -s $serial shell "am start -n $activity" 2>&1 |
    Out-String)
$startOutput | Out-Host
if ($LASTEXITCODE -ne 0 -or
    $startOutput -match "Error|Exception occurred|does not exist") {
    throw "Android rejected the NetEase launch request."
}

$activityDeadline = (Get-Date).AddMinutes(3)
do {
    Start-Sleep -Seconds 5
    $top = & $adb -s $serial shell `
        "dumpsys activity activities | grep mResumedActivity" 2>$null
    if (($top | Out-String) -match [regex]::Escape(
        "com.netease.cloudmusic.activity.CloudMusicRNActivity")) {
        break
    }
    if ((Get-Date) -gt $activityDeadline) {
        throw "NetEase did not reach CloudMusicRNActivity."
    }
} while ($true)

# CloudMusicRNActivity can be resumed while its first draw is still blocked in
# DrawFrameTask::postAndWait. Activity presence is therefore not success.
Write-Output "Waiting for rendered frames and loaded content..."
$frameDeadline = (Get-Date).AddMinutes($FrameWaitMinutes)
$lastFrames = -1
$content = $null
$screenshotPath = Join-Path $workspace `
    "arm64-runtime-tests\netease-content-verified.png"
$screenshotDirectory = Split-Path $screenshotPath
if (!(Test-Path -LiteralPath $screenshotDirectory -PathType Container)) {
    New-Item -ItemType Directory -Path $screenshotDirectory -Force | Out-Null
}
do {
    Start-Sleep -Seconds 5
    $lastFrames = Get-RenderedFrameCount
    Write-Output "Rendered frames: $lastFrames"
    if ($lastFrames -ge $FrameThreshold) {
        $content = Get-ScreenshotContent -LocalPath $screenshotPath
        if ($null -ne $content) {
            Write-Output (
                "Colorful screenshot pixels: " +
                "$($content.colorful_percent)% " +
                "(threshold: $ContentColorThreshold%)"
            )
            if ($content.visible) {
                break
            }
        } else {
            Write-Output "Screenshot could not be read; continuing to wait."
        }
    }
    if ((Get-Date) -gt $frameDeadline) {
        throw "NetEase did not render loaded content within $FrameWaitMinutes minutes. Last frame count: $lastFrames."
    }
} while ($true)

$verifiedPid = (& $adb -s $serial shell pidof $packageName 2>$null |
    Out-String).Trim()
if (!$verifiedPid) {
    throw "NetEase disappeared after content became visible."
}

Write-Output (
    "Content is visible. Checking process stability for " +
    "$StabilitySeconds seconds..."
)
$framesBeforeStability = $lastFrames
Start-Sleep -Seconds $StabilitySeconds
$stablePid = (& $adb -s $serial shell pidof $packageName 2>$null |
    Out-String).Trim()
$framesAfterStability = Get-RenderedFrameCount
$stableContent = Get-ScreenshotContent -LocalPath $screenshotPath
if (!$stablePid -or $stablePid -ne $verifiedPid) {
    throw "NetEase process restarted or exited during stability validation."
}
if ($framesAfterStability -lt $framesBeforeStability) {
    Write-Output (
        "gfxinfo was reset during the wait (before: $framesBeforeStability, " +
        "after: $framesAfterStability); validating the live screen instead."
    )
}
if ($null -eq $stableContent -or !$stableContent.visible) {
    throw "NetEase no longer shows loaded content after the stability wait."
}
$stableTop = (& $adb -s $serial shell `
    "dumpsys activity activities | grep mResumedActivity" 2>$null |
    Out-String)
if ($stableTop -notmatch [regex]::Escape(
    "com.netease.cloudmusic.activity.CloudMusicRNActivity")) {
    throw "Another Activity took the foreground during stability validation."
}
$lastFrames = $framesAfterStability

$gfxSummary = (& $adb -s $serial shell "dumpsys gfxinfo $packageName" |
    Select-String "Total frames rendered|Janky frames|50th percentile|90th percentile" |
    ForEach-Object { $_.Line.Trim() }) -join "; "

if (!$NoWindow -and (Test-Path -LiteralPath $scrcpy -PathType Leaf)) {
    $existing = Get-Process -Name scrcpy -ErrorAction SilentlyContinue |
        Where-Object { $_.MainWindowTitle -match [regex]::Escape($serial) }
    if (!$existing) {
        Start-Process -FilePath $scrcpy -WorkingDirectory (Split-Path $scrcpy) `
            -ArgumentList @(
                "--adb", $adb, "-s", $serial, "--no-audio",
                "--power-on",
                "--max-fps", "10", "--video-bit-rate", "2M",
                "--window-title", "NetEase Android 9 ARM64 - $serial"
            ) | Out-Null
    }
}

[ordered]@{
    serial = $serial
    guest_abi = "arm64-v8a"
    app_primary_abi = "arm64-v8a"
    cpu_model = "cortex-a57"
    cpu_cores = 1
    cpu_acceleration = "TCG software emulation"
    host_emulator_architecture = "x86_64"
    app_activity = "com.netease.cloudmusic.activity.CloudMusicRNActivity"
    display_verified = $true
    content_verified = $true
    rendered_frames = $lastFrames
    frame_threshold = $FrameThreshold
    colorful_pixel_percent = $stableContent.colorful_percent
    content_color_threshold = $ContentColorThreshold
    stability_seconds = $StabilitySeconds
    process_pid = $stablePid
    dexopt_status = $dexoptStatus
    screenshot = $screenshotPath
    gfx_summary = $gfxSummary
    speed_expectation = (
        "software-translated ARM64; first screen can take several minutes " +
        "on this Intel host"
    )
    error_dialogs = "suppressed for this slow emulator"
    interactive_window = !$NoWindow
} | ConvertTo-Json
