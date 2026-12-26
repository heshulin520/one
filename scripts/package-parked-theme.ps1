param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use the owned Android 9 compatibility emulator evidence." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$study = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$assistantApk = Join-Path $study "outputs\apk\debug\embrace-study-debug.apk"
$oldDelivery = Join-Path $workspace "delivery\joint-check-0.6.4-0.2.3"
$diagnosticApk = Join-Path $oldDelivery "检查助手_0.2.3.apk"
$assistantHash = (Get-FileHash -LiteralPath $assistantApk).Hash
$diagnosticHash = (Get-FileHash -LiteralPath $diagnosticApk).Hash
if ($diagnosticHash -ne "46C400FE14BBD1199F97FAC3ED996154FBE5B679E38C36AE34D64A60A760C9A5") {
    throw "The reused diagnostic APK differs from the immutable previous delivery."
}
$hostReport = Get-Content -LiteralPath (Join-Path $study "study-verification.json") -Raw | ConvertFrom-Json
if ($hostReport.android_canvas_test_count -ne 117 -or $hostReport.apk_sha256 -ne $assistantHash -or
        !$hostReport.parked_theme_output_implemented -or !$hostReport.authorized_overlay_2038_option_implemented) {
    throw "Host verification is not bound to this APK."
}
$checks = @(
    @{ Folder = "parked-theme-runtime\$Serial"; Count = 9 },
    @{ Folder = "projection-runtime\$Serial"; Count = 10 },
    @{ Folder = "data-runtime\$Serial"; Count = 9 },
    @{ Folder = "compatibility-runtime\$Serial"; Count = 4 }
)
foreach ($check in $checks) {
    $report = Get-Content -LiteralPath (Join-Path $study "$($check.Folder)\verification.json") -Raw | ConvertFrom-Json
    if ($report.android_api -ne 28 -or $report.runtime_checks_passed -ne $check.Count -or
            $report.apk_sha256 -ne $assistantHash -or $report.vehicle_connected) {
        throw "Missing matching final Android 9 evidence: $($check.Folder)"
    }
}
$java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
function Certificate([string]$Path) {
    $result = & $java -jar $signer verify --print-certs $Path
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed." }
    return @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })[0]
}
if ((Certificate $assistantApk) -ne (Certificate (Join-Path $oldDelivery "仪表助手_0.6.4.apk"))) {
    throw "Assistant update signature mismatch."
}
Certificate $diagnosticApk | Out-Null
$destination = Join-Path $workspace "delivery\joint-check-0.6.5-0.2.3"
if (!(Test-Path -LiteralPath (Join-Path $destination "测试说明.md"))) { throw "Missing parked test instructions." }
function Copy-New([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Preserving existing artifact: $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Copy hash mismatch."
    }
}
Copy-New $assistantApk (Join-Path $destination "仪表助手_0.6.5.apk")
Copy-New $diagnosticApk (Join-Path $destination "检查助手_0.2.3.apk")
$verification = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $verification | Out-Null
Copy-New (Join-Path $study "study-verification.json") (Join-Path $verification "assistant-host.json")
foreach ($check in $checks) {
    $folder = Join-Path $study $check.Folder
    $prefix = $check.Folder.Split('\')[0]
    Copy-New (Join-Path $folder "verification.json") (Join-Path $verification "$prefix.json")
    foreach ($file in Get-ChildItem -LiteralPath $folder -File | Where-Object { $_.Name -ne "verification.json" }) {
        Copy-New $file.FullName (Join-Path $verification "$prefix-$($file.Name)")
    }
}
[ordered]@{
    assistant_version = "0.6.5-parked-theme"; assistant_version_code = 15
    diagnostic_version = "0.2.3-joint-inventory"; diagnostic_reused_unchanged = $true
    diagnostic_rebuilt_this_turn = $false
    assistant_apk_sha256 = $assistantHash; diagnostic_apk_sha256 = $diagnosticHash
    assistant_host_tests = 117; android_api_tested = @(28)
    parked_theme_runtime_checks = 9; positioning_runtime_checks = 10
    data_runtime_checks = 9; compatibility_runtime_checks = 4
    update_signature_matches_previous_delivery = $true
    transparent_perimeter_simulator_compositor_verified = $true
    authorized_overlay_2038_simulator_verified = $true
    public_sensor_three_argument_overload_implemented = $true
    public_sensor_subscription_vehicle_verified = $false
    physical_instrument_alignment_verified = $false
    oem_warning_coexistence_verified = $false
    real_navigation_connected = $false; live_netease_vehicle_verified = $false
    output_scope = "Explicit parked 15-second test; no background or driving output"
} | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
$archive = Join-Path $workspace "delivery\联合测试_0.6.5_0.2.3.zip"
if (Test-Path -LiteralPath $archive) { throw "Preserving previous archive." }
Compress-Archive -LiteralPath $destination -DestinationPath $archive
Write-Host "Delivered parked theme joint package: $archive"
