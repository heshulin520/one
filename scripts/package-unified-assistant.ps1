param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$apk = Join-Path $build "outputs\apk\debug\embrace-study-debug.apk"
$hash = (Get-FileHash -LiteralPath $apk).Hash
$hostFacts = Get-Content -LiteralPath (Join-Path $build "study-verification.json") -Raw | ConvertFrom-Json
if ($hostFacts.apk_sha256 -ne $hash -or $hostFacts.android_canvas_test_count -ne 209 -or
        !$hostFacts.bounded_session_connection_recovery_implemented -or
        !$hostFacts.connection_stage_trace_implemented -or $hostFacts.automatic_projection_restore) {
    throw "Unified host verification mismatch."
}
$tests = @(Get-ChildItem -LiteralPath (Join-Path $build "test-results\testDebugUnitTest") -Filter "TEST-*.xml" |
    ForEach-Object { [xml]$xml = Get-Content -LiteralPath $_.FullName -Raw; $xml.testsuite })
foreach ($field in @("failures", "errors", "skipped")) {
    if (($tests | Measure-Object -Property $field -Sum).Sum -ne 0) { throw "Host test $field." }
}
if (($tests | Measure-Object -Property tests -Sum).Sum -ne 209) { throw "Host test count mismatch." }
$checks = @(
    @{ Folder = "scene-runtime\emulator-5584"; Count = 17 },
    @{ Folder = "reference-link-runtime\emulator-5584"; Count = 17 },
    @{ Folder = "parked-theme-runtime\emulator-5584"; Count = 10 },
    @{ Folder = "projection-runtime\emulator-5584"; Count = 10 },
    @{ Folder = "data-runtime\emulator-5584"; Count = 12 },
    @{ Folder = "compatibility-runtime\emulator-5584"; Count = 4 }
)
foreach ($check in $checks) {
    $report = Get-Content -LiteralPath (Join-Path $build "$($check.Folder)\verification.json") -Raw | ConvertFrom-Json
    if ($report.android_api -ne 28 -or $report.runtime_checks_passed -ne $check.Count -or
            $report.apk_sha256 -ne $hash -or $report.vehicle_connected) { throw "Runtime mismatch." }
}
$scene = Get-Content -LiteralPath (Join-Path $build "scene-runtime\emulator-5584\verification.json") -Raw | ConvertFrom-Json
if (!$scene.unified_application -or !$scene.single_launcher_verified -or
        $scene.physical_projection_started_by_rules -or !$scene.install_replace_succeeded) {
    throw "Unified runtime scope mismatch."
}
$data = Get-Content -LiteralPath (Join-Path $build "data-runtime\emulator-5584\verification.json") -Raw | ConvertFrom-Json
if (!$data.missing_api_terminal_verified -or !$data.bounded_missing_service_recovery_verified -or
        !$data.connection_stage_backup_verified -or $data.automatic_projection_restore) {
    throw "Recovery runtime evidence mismatch."
}
$lint = Get-Content -LiteralPath (Join-Path $build "reports\lint-results-debug.txt") -Raw
if ($lint -notmatch "0 errors, (\d+) warnings") { throw "Lint errors or missing report." }
$lintWarnings = [int]$Matches[1]
$previous = Join-Path $workspace "delivery\unified-0.6.8\仪表助手_0.6.8.apk"
if ((Get-FileHash -LiteralPath $previous).Hash -ne
        "18EAEEF9200C17566EB7444E474B9D52E7525D71F663A493EC25B3A8D4C0E876") {
    throw "Previous delivery was modified."
}
$java = Join-Path $workspace ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $workspace ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
function Certificate([string]$Path) {
    $result = & $java -jar $signer verify --min-sdk-version 28 --verbose --print-certs $Path
    if ($LASTEXITCODE -ne 0 -or ($result -join "`n") -notmatch "Verified using v2 scheme.*true") {
        throw "API28 signature verification failed."
    }
    return @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })[0]
}
if ((Certificate $apk) -ne (Certificate $previous)) { throw "Update signature changed." }
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $alias
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "Wrong ASCII junction."
}
$nativeApk = Join-Path $alias "InstrumentAssistant\embrace-study\build\outputs\apk\debug\embrace-study-debug.apk"
if ((Get-FileHash -LiteralPath $nativeApk).Hash -ne $hash) { throw "APK alias mismatch." }
$aapt = Join-Path $workspace ".toolchain\sdk\build-tools\34.0.0\aapt.exe"
$metadata = & $aapt dump badging $nativeApk
if ($LASTEXITCODE -ne 0 -or
        ($metadata -join "`n") -notmatch "name='dev.instrument.embracestudy' versionCode='19' versionName='0.6.9-recovery'" -or
        ($metadata -join "`n") -notmatch "sdkVersion:'28'" -or
        ($metadata -join "`n") -notmatch "launchable-activity: name='dev.instrument.embracestudy.SceneAssistantActivity'") {
    throw "Unified package metadata mismatch."
}
$destination = Join-Path $workspace "delivery\unified-0.6.9"
if (!(Test-Path -LiteralPath (Join-Path $destination "测试说明.md"))) { throw "Missing instructions." }
function Copy-New([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Refusing to overwrite $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Copy hash mismatch."
    }
}
Copy-New $apk (Join-Path $destination "仪表助手_0.6.9.apk")
$verification = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $verification | Out-Null
Copy-New (Join-Path $build "study-verification.json") (Join-Path $verification "host.json")
Copy-New (Join-Path $build "reports\lint-results-debug.txt") (Join-Path $verification "lint.txt")
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $build "test-results\testDebugUnitTest") -Filter "TEST-*.xml") {
    Copy-New $file.FullName (Join-Path $verification $file.Name)
}
foreach ($check in $checks) {
    $prefix = $check.Folder.Split('\')[0]
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $build $check.Folder) -File) {
        Copy-New $file.FullName (Join-Path $verification "$prefix-$($file.Name)")
    }
}
Copy-New (Join-Path $workspace "小八场景对照.md") (Join-Path $destination "小八场景对照.md")
Copy-New (Join-Path $workspace "差距优化.md") (Join-Path $destination "差距优化.md")
Copy-New (Join-Path $workspace "连接恢复.md") (Join-Path $destination "连接恢复.md")
[ordered]@{
    application_id = "dev.instrument.embracestudy"; version_code = 19; version_name = "0.6.9-recovery"
    apk_sha256 = $hash; same_update_certificate = $true; api28_v2_signature_verified = $true
    single_launcher_verified = $true; scene_features_inside_instrument_app = $true
    previous_instrument_artifact_preserved = $true
    host_api28_tests_passed = 209; emulator_api28_checks_passed = 70
    lint_errors = 0; lint_warnings = $lintWarnings
    scene_rules_can_start_physical_projection = $false; vehicle_control_writes = 0
    background_scene_execution = $false; full_xiaoba_scene_parity = $false
    vehicle_connected = $false; real_navigation_verified = $false
    full_width_origin_compositor_emulator_verified = $true
    public_sensor_signal_slots = 10; integer_events_preserved = $true
    raw_reference_fuel_subscription_implemented = $true; real_fuel_units_verified = $false
    observed_motion_or_nonpark_stops_preview = $true; parking_signal_verified = $false
    car_signal_fallback_implemented = $false; dim_mode_writes = 0
    bounded_session_connection_recovery_implemented = $true; maximum_connection_attempts_per_source = 4
    recovery_backoff_ms = @(1000, 2000, 4000); automatic_projection_restore = $false
    connection_stage_trace_implemented = $true; stale_generation_callbacks_discarded = $true
    diagnostic_wrapper_schema_version = 2; connection_evidence_version = 1
    physical_alignment_verified = $false; oem_warning_coexistence_verified = $false
    theme_distribution_authorization_confirmed = $false
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
$archive = Join-Path $workspace "delivery\仪表助手_0.6.9.zip"
if (Test-Path -LiteralPath $archive) { throw "Refusing to overwrite archive." }
Compress-Archive -LiteralPath $destination -DestinationPath $archive
Write-Output "Unified instrument assistant packaged: $archive"
