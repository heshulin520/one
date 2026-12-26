param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$build = Join-Path $workspace "InstrumentAssistant\scene-assistant\build"
$apk = Join-Path $build "outputs\apk\debug\scene-assistant-debug.apk"
$hash = (Get-FileHash -LiteralPath $apk).Hash
$runtimeFolder = Join-Path $build "scene-runtime\emulator-5584"
$runtime = Get-Content -LiteralPath (Join-Path $runtimeFolder "verification.json") -Raw | ConvertFrom-Json
if ($runtime.apk_sha256 -ne $hash -or $runtime.android_api -ne 28 -or
        $runtime.runtime_checks_passed -ne 12 -or !$runtime.synthetic_events_only -or
        $runtime.vehicle_connected -or $runtime.physical_projection_started_by_rules -or
        $runtime.full_xiaoba_scene_parity) { throw "Runtime evidence mismatch." }
$tests = @(Get-ChildItem -LiteralPath (Join-Path $build "test-results\testDebugUnitTest") -Filter "TEST-*.xml" |
    ForEach-Object { [xml]$xml = Get-Content -LiteralPath $_.FullName -Raw; $xml.testsuite })
if (($tests | Measure-Object -Property tests -Sum).Sum -ne 20 -or
        ($tests | Measure-Object -Property failures -Sum).Sum -ne 0 -or
        ($tests | Measure-Object -Property errors -Sum).Sum -ne 0 -or
        ($tests | Measure-Object -Property skipped -Sum).Sum -ne 0) { throw "Host tests mismatch." }
$lint = Get-Content -LiteralPath (Join-Path $build "reports\lint-results-debug.txt") -Raw
if ($lint -notmatch "0 errors, 2 warnings") { throw "Lint must have no errors; inspect actual warnings." }
$java = Join-Path $workspace ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $workspace ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
$certificate = & $java -jar $signer verify --min-sdk-version 28 --verbose --print-certs $apk
if ($LASTEXITCODE -ne 0 -or ($certificate -join "`n") -notmatch "Verified using v2 scheme.*true") {
    throw "APK signature verification failed."
}
$original = Join-Path $workspace "delivery\joint-check-0.6.6-0.2.3\仪表助手_0.6.6.apk"
if ((Get-FileHash -LiteralPath $original).Hash -ne
        "F70673D304A8006BDE98247EE33AFACFFE6D5F18E391176079151DA575AED6B2") {
    throw "Original instrument delivery changed."
}
$aapt = Join-Path $workspace ".toolchain\sdk\build-tools\34.0.0\aapt.exe"
$asciiWorkspace = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$junction = Get-Item -LiteralPath $asciiWorkspace
if ($junction.LinkType -ne "Junction" -or
        [IO.Path]::GetFullPath([string]$junction.Target) -ne $workspace) {
    throw "Validated ASCII workspace junction required for aapt."
}
$asciiApk = Join-Path $asciiWorkspace "InstrumentAssistant\scene-assistant\build\outputs\apk\debug\scene-assistant-debug.apk"
if ((Get-FileHash -LiteralPath $asciiApk).Hash -ne $hash) { throw "ASCII APK alias mismatch." }
$metadata = & $aapt dump badging $asciiApk
if ($LASTEXITCODE -ne 0 -or ($metadata -join "`n") -notmatch "name='dev.instrument.sceneassistant' versionCode='1'" -or
        ($metadata -join "`n") -notmatch "sdkVersion:'28'") { throw "Wrong application metadata." }
$permissions = @($metadata | Where-Object { $_ -match "^uses-permission:" })
if ($permissions.Count -ne 2 -or ($permissions -join "`n") -notmatch "dev.instrument.testplayer.ACCESS_SESSION" -or
        ($permissions -join "`n") -notmatch "android.permission.SYSTEM_ALERT_WINDOW") { throw "Permission allowlist changed." }
$destination = Join-Path $workspace "delivery\scene-assistant-0.1.0"
function Copy-New([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Refusing to overwrite $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Copy hash mismatch."
    }
}
Copy-New $apk (Join-Path $destination "场景助手_0.1.0.apk")
Copy-New (Join-Path $workspace "小八场景对照.md") (Join-Path $destination "小八场景对照.md")
$reports = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $reports | Out-Null
foreach ($file in Get-ChildItem -LiteralPath $runtimeFolder -File) {
    Copy-New $file.FullName (Join-Path $reports $file.Name)
}
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $build "test-results\testDebugUnitTest") -Filter "TEST-*.xml") {
    Copy-New $file.FullName (Join-Path $reports $file.Name)
}
Copy-New (Join-Path $build "reports\lint-results-debug.txt") (Join-Path $reports "lint.txt")
[ordered]@{
    application_id = "dev.instrument.sceneassistant"
    version_name = "0.1.0-scene-study"; version_code = 1; apk_sha256 = $hash
    signature_verified_api28 = $true; signature_v2_verified = $true
    host_api28_tests_passed = 20; emulator_api28_checks_passed = 12
    lint_errors = 0; lint_warnings = 2
    independent_install = $true; original_instrument_apk_unchanged = $true
    recovered_embrace_renderer_reused = $true; entry_definitions_traced = 22
    dynamic_entry_definitions = 19; legacy_layout_entries = 3
    full_xiaoba_scene_module_parity = $false
    foreground_simulator_rule_trigger_types = 5; local_preview_action_types = 4
    synthetic_events_only = $true; background_rules_enabled = $false
    rules_can_start_physical_projection = $false; vehicle_control_writes = 0
    vehicle_connected = $false; real_navigation_verified = $false
    live_netease_music_verified = $false; physical_alignment_verified = $false
    oem_warning_coexistence_verified = $false
    theme_distribution_authorization_confirmed = $false
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
$archive = Join-Path $workspace "delivery\场景助手_0.1.0.zip"
if (Test-Path -LiteralPath $archive) { throw "Refusing to overwrite the delivery archive." }
Compress-Archive -LiteralPath $destination -DestinationPath $archive
Write-Output "Scene assistant packaged: $archive"
