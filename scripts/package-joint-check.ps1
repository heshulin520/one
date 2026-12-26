param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$study = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$diagnostic = Join-Path $workspace "InstrumentAssistant\vehicle-diagnostics\build"
$assistantApk = Join-Path $study "outputs\apk\debug\embrace-study-debug.apk"
$diagnosticApk = Join-Path $diagnostic "outputs\apk\debug\vehicle-diagnostics-debug.apk"
$assistantHash = (Get-FileHash -LiteralPath $assistantApk).Hash
$diagnosticHash = (Get-FileHash -LiteralPath $diagnosticApk).Hash
$hostReport = Get-Content -LiteralPath (Join-Path $study "study-verification.json") -Raw | ConvertFrom-Json
if ($hostReport.android_canvas_test_count -ne 104 -or $hostReport.apk_sha256 -ne $assistantHash -or
        !$hostReport.pixel_projection_calibration_implemented -or !$hostReport.joint_session_backup_implemented) {
    throw "Final host verification does not match assistant APK."
}
$checks = @(
    @{ Path = (Join-Path $study "data-runtime\$Serial\verification.json"); Count = 9; Hash = $assistantHash },
    @{ Path = (Join-Path $study "projection-runtime\$Serial\verification.json"); Count = 10; Hash = $assistantHash },
    @{ Path = (Join-Path $study "compatibility-runtime\$Serial\verification.json"); Count = 4; Hash = $assistantHash },
    @{ Path = (Join-Path $diagnostic "diagnostic-runtime-$Serial.json"); Count = 8; Hash = $diagnosticHash },
    @{ Path = (Join-Path $diagnostic "diagnostic-runtime-$Serial-saf.json"); Count = 1; Hash = $diagnosticHash }
)
foreach ($check in $checks) {
    $report = Get-Content -LiteralPath $check.Path -Raw | ConvertFrom-Json
    if ($report.android_api -ne 28 -or $report.runtime_checks_passed -ne $check.Count -or
            $report.apk_sha256 -ne $check.Hash -or $report.vehicle_connected) {
        throw "Missing final Android 9 check: $($check.Path)"
    }
}
$tests = 0
foreach ($xml in Get-ChildItem -LiteralPath (Join-Path $diagnostic "test-results\testDebugUnitTest") -Filter "TEST-*.xml") {
    [xml]$result = Get-Content -LiteralPath $xml.FullName
    if ([int]$result.testsuite.errors -or [int]$result.testsuite.failures -or [int]$result.testsuite.skipped) {
        throw "Diagnostic unit tests failed."
    }
    $tests += [int]$result.testsuite.tests
}
if ($tests -ne 50) { throw "Expected 50 diagnostic unit tests." }
$java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
function Certificate([string]$Path) {
    $result = & $java -jar $signer verify --print-certs $Path
    if ($LASTEXITCODE -ne 0) { throw "Signature verification failed." }
    $certs = @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })
    if ($certs.Count -ne 1) { throw "Expected one signer." }
    return $certs[0]
}
if ((Certificate $assistantApk) -ne (Certificate (Join-Path $workspace "delivery\data-connection-0.6.3\instrument-assistant-0.6.3-data-probe.apk"))) {
    throw "Assistant update signature mismatch."
}
if ((Certificate $diagnosticApk) -ne (Certificate (Join-Path $workspace "delivery\diagnostic-0.2.2\vehicle-diagnostic-0.2.2-osn-flymelink.apk"))) {
    throw "Diagnostic update signature mismatch."
}
$destination = Join-Path $workspace "delivery\joint-check-0.6.4-0.2.3"
function Copy-NewArtifact([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Preserving existing artifact: $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Copy verification failed."
    }
}
Copy-NewArtifact $assistantApk (Join-Path $destination "仪表助手_0.6.4.apk")
Copy-NewArtifact $diagnosticApk (Join-Path $destination "检查助手_0.2.3.apk")
$verification = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $verification | Out-Null
Copy-NewArtifact (Join-Path $study "study-verification.json") (Join-Path $verification "assistant-host.json")
foreach ($check in $checks) {
    Copy-NewArtifact $check.Path (Join-Path $verification (($check.Path -replace '^.*\\build\\','') -replace '[\\/]','-'))
}
foreach ($folder in @("projection-runtime\$Serial", "data-runtime\$Serial")) {
    foreach ($image in Get-ChildItem -LiteralPath (Join-Path $study $folder) -Filter "*.png") {
        Copy-NewArtifact $image.FullName (Join-Path $verification $image.Name)
    }
}
$manifest = [ordered]@{
    assistant_version = "0.6.4-calibration-joint-probe"; assistant_version_code = 14
    diagnostic_version = "0.2.3-joint-inventory"; diagnostic_version_code = 6
    assistant_apk_sha256 = $assistantHash; diagnostic_apk_sha256 = $diagnosticHash
    assistant_host_tests = 104; diagnostic_host_tests = 50; android_api_tested = @(28)
    projection_runtime_checks = 10; data_runtime_checks = 9; compatibility_runtime_checks = 4
    diagnostic_runtime_checks = 8; diagnostic_saf_export_checks = 1
    update_signatures_match_previous_deliveries = $true
    public_sensor_subscription_real_vehicle_verified = $false
    physical_instrument_alignment_verified = $false; real_navigation_connected = $false
    normal_theme_physical_output_enabled = $false
}
$manifest | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
$archive = Join-Path $workspace "delivery\联合测试_0.6.4_0.2.3.zip"
if (Test-Path -LiteralPath $archive) { throw "Preserving previous archive." }
Compress-Archive -LiteralPath $destination -DestinationPath $archive
Write-Host "Delivered both verified Android 9 APKs and the joint parked checklist: $archive"
