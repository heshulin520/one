param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only owned API28 evidence." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$study = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$apk = Join-Path $study "outputs\apk\debug\embrace-study-debug.apk"
$previous = Join-Path $workspace "delivery\joint-check-0.6.5-0.2.3"
$diagnostic = Join-Path $previous "检查助手_0.2.3.apk"
$hash = (Get-FileHash -LiteralPath $apk).Hash
$hostReport = Get-Content -LiteralPath (Join-Path $study "study-verification.json") -Raw | ConvertFrom-Json
if ($hostReport.apk_sha256 -ne $hash -or $hostReport.android_canvas_test_count -ne 139 -or
        !$hostReport.exported_navigation_json_subscription_implemented -or
        !$hostReport.parked_reference_callbacks_to_theme_implemented) { throw "Host evidence mismatch." }
$checks = @(
    @{ Folder = "reference-link-runtime\$Serial"; Count = 11 },
    @{ Folder = "parked-theme-runtime\$Serial"; Count = 9 },
    @{ Folder = "projection-runtime\$Serial"; Count = 10 },
    @{ Folder = "data-runtime\$Serial"; Count = 9 },
    @{ Folder = "compatibility-runtime\$Serial"; Count = 4 }
)
foreach ($check in $checks) {
    $report = Get-Content -LiteralPath (Join-Path $study "$($check.Folder)\verification.json") -Raw | ConvertFrom-Json
    if ($report.android_api -ne 28 -or $report.runtime_checks_passed -ne $check.Count -or
            $report.apk_sha256 -ne $hash -or $report.vehicle_connected) { throw "Runtime evidence mismatch." }
}
$diagnosticHash = (Get-FileHash -LiteralPath $diagnostic).Hash
if ($diagnosticHash -ne "46C400FE14BBD1199F97FAC3ED996154FBE5B679E38C36AE34D64A60A760C9A5") {
    throw "Preserving the original diagnostic artifact."
}
$java = Join-Path $workspace ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $workspace ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
function Certificate([string]$Path) {
    $result = & $java -jar $signer verify --print-certs $Path
    if ($LASTEXITCODE -ne 0) { throw "Signature check failed." }
    return @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })[0]
}
if ((Certificate $apk) -ne (Certificate (Join-Path $previous "仪表助手_0.6.5.apk"))) {
    throw "Update certificate changed."
}
Certificate $diagnostic | Out-Null
$destination = Join-Path $workspace "delivery\joint-check-0.6.6-0.2.3"
if (!(Test-Path -LiteralPath (Join-Path $destination "测试说明.md"))) { throw "Missing instructions." }
function Copy-New([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Refusing to overwrite $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Copy hash mismatch."
    }
}
Copy-New $apk (Join-Path $destination "仪表助手_0.6.6.apk")
Copy-New $diagnostic (Join-Path $destination "检查助手_0.2.3.apk")
$verification = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $verification | Out-Null
Copy-New (Join-Path $study "study-verification.json") (Join-Path $verification "assistant-host.json")
foreach ($check in $checks) {
    $prefix = $check.Folder.Split('\')[0]
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $study $check.Folder) -File) {
        Copy-New $file.FullName (Join-Path $verification "$prefix-$($file.Name)")
    }
}
Copy-New (Join-Path $workspace "小八接口追踪.md") (Join-Path $destination "接口说明.md")
[ordered]@{
    assistant_version = "0.6.6-reference-link"; assistant_version_code = 16
    assistant_apk_sha256 = $hash; diagnostic_apk_sha256 = $diagnosticHash
    diagnostic_reused_unchanged = $true; diagnostic_rebuilt_this_turn = $false
    host_api28_tests = 139; emulator_api28_checks = 43
    navigation_public_aidl_registration_implemented = $true
    passive_registration_only = $true; navigation_requests_sent = 0
    parked_reference_vehicle_callbacks_to_theme_implemented = $true
    vehicle_unit_profile = "normal_ISensor_speed_times_3.6_rpm_raw_uncalibrated"
    cached_getters_used_as_live_gauge_data = $false
    vehicle_connection_verified = $false; real_navigation_verified = $false
    physical_instrument_alignment_verified = $false; oem_warning_coexistence_verified = $false
    multiple_light_direction_matching_implemented = $false
    output_scope = "Manual opt-in parked 15-second preview only; no driving or background output"
    certificate_matches_previous_delivery = $true
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
$archive = Join-Path $workspace "delivery\联合测试_0.6.6.zip"
if (Test-Path -LiteralPath $archive) { throw "Refusing to overwrite archive." }
Compress-Archive -LiteralPath $destination -DestinationPath $archive
Write-Host "Delivered reference integration package: $archive"
