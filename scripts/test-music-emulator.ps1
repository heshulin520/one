param([string]$Serial = "emulator-5580")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "Music tests must never target a vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-MusicAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-MusicAdb -Arguments @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "The selected target is not an emulator."
}
$study = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$player = Join-Path $workspace "InstrumentAssistant\test-player\build\outputs\apk\debug\test-player-debug.apk"
$hostApk = Join-Path $study "outputs\apk\debug\embrace-study-debug.apk"
$test = Join-Path $study "outputs\apk\androidTest\debug\embrace-study-debug-androidTest.apk"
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
if (@($certificates | Select-Object -Unique).Count -ne 1) { throw "The local player and dashboard must have the same signer." }
# Install the permission owner first; no notification access or runtime grant is used.
Invoke-MusicAdb -Arguments @("install", "-r", $player)
Invoke-MusicAdb -Arguments @("install", "-r", $hostApk)
Invoke-MusicAdb -Arguments @("install", "-r", $test)
Invoke-MusicAdb -Arguments @("shell", "am", "start", "-W", "-n",
    "dev.instrument.testplayer/.PlayerActivity")
Start-Sleep -Seconds 3
$result = Invoke-MusicAdb -Arguments @("shell", "am", "instrument", "-w", "-e", "mode", "music",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "6 music runtime checks passed") { throw "Music runtime checks did not pass." }
Invoke-MusicAdb -Arguments @("shell", "am", "start", "-W", "-n",
    "dev.instrument.embracestudy/.StudyActivity", "--ez", "connect_test_player", "true")
Start-Sleep -Seconds 4
$folder = Join-Path $study "music-emulator-screenshots"
New-Item -ItemType Directory -Force -Path $folder | Out-Null
Invoke-MusicAdb -Arguments @("shell", "screencap", "-p", "/sdcard/music-live-cover.png")
Invoke-MusicAdb -Arguments @("pull", "/sdcard/music-live-cover.png", (Join-Path $folder "music-live-cover.png"))
$report = [ordered]@{
    application_id = "dev.instrument.embracestudy"
    local_player_id = "dev.instrument.testplayer"
    emulator_serial = $Serial
    qemu_identity_verified = $true
    emulator_api = (Invoke-MusicAdb -Arguments @("shell", "getprop", "ro.build.version.sdk")).Trim()
    host_apk_sha256 = (Get-FileHash -LiteralPath $hostApk -Algorithm SHA256).Hash.ToLowerInvariant()
    player_apk_sha256 = (Get-FileHash -LiteralPath $player -Algorithm SHA256).Hash.ToLowerInvariant()
    matching_apk_signers_verified = $true
    media_session_instrumentation_passed = $true
    runtime_check_count = 6
    fixed_indicator_and_continuous_right_arc_checks_passed = $true
    instrumentation_result = $result -join "`n"
    audio_fixture = "Two original 30-second synthesized instrumentals, not commercial songs or vocals"
    lyric_fixture = "Authored ordinary LRC test text, not word-timed lyrics"
    global_notification_access_granted = $false
    real_vehicle_connected = $false
    original_xiaoba_apk_executed = $false
    osn_compatibility_verified = $false
    host_audio_audibility_verified_by_human = $false
    actual_screen_capture = "music-emulator-screenshots/music-live-cover.png"
}
$report | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $study "music-emulator-verification.json") -Encoding UTF8
