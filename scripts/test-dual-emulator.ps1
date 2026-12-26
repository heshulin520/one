param([string]$Serial = "emulator-5580")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "Dual-display tests must never target a vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-DualAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-DualAdb -Arguments @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "The selected target is not an emulator."
}
$study = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$hostApk = Join-Path $study "outputs\apk\debug\embrace-study-debug.apk"
$test = Join-Path $study "outputs\apk\androidTest\debug\embrace-study-debug-androidTest.apk"
$player = Join-Path $workspace "InstrumentAssistant\test-player\build\outputs\apk\debug\test-player-debug.apk"
$java = Join-Path $workspace ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $workspace ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
$certificates = @()
foreach ($apk in @($player, $hostApk, $test)) {
    $verification = & $java -jar $signer verify --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw "APK signing failed: $apk" }
    $digest = $verification | Select-String "^Signer #1 certificate SHA-256 digest:"
    if (!$digest) { throw "No signer certificate: $apk" }
    $certificates += $digest.ToString()
}
if (@($certificates | Select-Object -Unique).Count -ne 1) { throw "All local APKs must have the same signer." }
Invoke-DualAdb -Arguments @("install", "-r", $player)
Invoke-DualAdb -Arguments @("install", "-r", $hostApk)
Invoke-DualAdb -Arguments @("install", "-r", $test)
Invoke-DualAdb -Arguments @("shell", "am", "start", "-W", "-n", "dev.instrument.testplayer/.PlayerActivity")
Start-Sleep -Seconds 2
$result = Invoke-DualAdb -Arguments @("shell", "am", "instrument", "-w", "-e", "mode", "dual",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "11 dual runtime checks passed") { throw "Dual-display runtime checks did not pass." }
$folder = Join-Path $study "dual-emulator-screenshots"
New-Item -ItemType Directory -Force -Path $folder | Out-Null
Invoke-DualAdb -Arguments @("pull", "/sdcard/Android/data/dev.instrument.embracestudy/files/dual-screenshots/.", $folder)
# Launch through the public primary Activity, not by exporting the internal dual Activity.
Invoke-DualAdb -Arguments @("shell", "am", "start", "-W", "-n", "dev.instrument.embracestudy/.StudyActivity",
    "--ez", "connect_test_player", "true", "--ez", "open_dual_preview", "true")
Start-Sleep -Seconds 4
Invoke-DualAdb -Arguments @("shell", "screencap", "-p", "/sdcard/dual-live.png")
Invoke-DualAdb -Arguments @("pull", "/sdcard/dual-live.png", (Join-Path $folder "dual-live.png"))
$report = [ordered]@{
    application_id = "dev.instrument.embracestudy"
    emulator_serial = $Serial
    qemu_identity_verified = $true
    apk_sha256 = (Get-FileHash -LiteralPath $hostApk -Algorithm SHA256).Hash.ToLowerInvariant()
    matching_signers_verified = $true
    runtime_check_count = 11
    dual_display_instrumentation_passed = $true
    secondary_display_type = "App-created private OWN_CONTENT_ONLY virtual display with Presentation"
    secondary_size = "1920x720 / 160dpi"
    compositor_capture_method = "PixelCopy of the virtual display output surface; UiAutomation screenshot of main display"
    instrumentation_result = $result -join "`n"
    physical_display_selected = $false
    oem_window_type_or_overlay_permission_used = $false
    global_overlay_display_setting_changed = $false
    original_xiaoba_apk_executed = $false
    vehicle_output_implemented = $false
    osn_compatibility_verified = $false
    traffic_demo_clock_and_visibility_checked = $true
    live_traffic_source_connected = $false
    navigation_capsule_compositor_and_visibility_checked = $true
    live_navigation_route_source_connected = $false
    fixed_inset_layout_and_all_center_mode_progress_checked = $true
    actual_main_screen_capture = "dual-emulator-screenshots/dual-live.png"
}
$report | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $study "dual-emulator-verification.json") -Encoding UTF8
