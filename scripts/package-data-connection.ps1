param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$apk = Join-Path $build "outputs\apk\debug\embrace-study-debug.apk"
$hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash
$hostReport = Get-Content -LiteralPath (Join-Path $build "study-verification.json") -Raw | ConvertFrom-Json
if ($hostReport.android_canvas_test_count -ne 88 -or $hostReport.apk_sha256 -ne $hash -or
        !$hostReport.parked_public_vehicle_sensor_probe_implemented -or $hostReport.vehicle_connected) {
    throw "Final host checks do not match this APK."
}
$expected = @(
    @{ Folder = "data-runtime\$Serial"; Count = 7 },
    @{ Folder = "compatibility-runtime\$Serial"; Count = 4 },
    @{ Folder = "projection-runtime\$Serial"; Count = 7 }
)
foreach ($check in $expected) {
    $report = Get-Content -LiteralPath (Join-Path $build "$($check.Folder)\verification.json") -Raw |
        ConvertFrom-Json
    if ($report.android_api -ne 28 -or $report.runtime_checks_passed -ne $check.Count -or
            $report.apk_sha256 -ne $hash -or $report.vehicle_connected) {
        throw "Final Android 9 runtime check missing: $($check.Folder)"
    }
}
$toolchain = Join-Path $workspace ".toolchain"
$java = Join-Path $toolchain "jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $toolchain "sdk\build-tools\34.0.0\lib\apksigner.jar"
$old = Join-Path $workspace "delivery\osn-optimization-0.6.2\instrument-assistant-0.6.2-parked-projection.apk"
function Certificate {
    param([string]$Path)
    $result = & $java -jar $signer verify --print-certs $Path
    if ($LASTEXITCODE -ne 0) { throw "Signature verification failed." }
    $cert = @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })
    if ($cert.Count -ne 1) { throw "Expected one certificate." }
    return $cert[0]
}
if ((Certificate $apk) -ne (Certificate $old)) { throw "Update certificate differs from 0.6.2." }
$destination = Join-Path $workspace "delivery\data-connection-0.6.3"
New-Item -ItemType Directory -Path $destination -Force | Out-Null
function Copy-NewArtifact {
    param([string]$Source, [string]$Target)
    if (Test-Path -LiteralPath $Target) { throw "Preserving existing delivery artifact: $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Copy hash differs."
    }
}
$delivered = Join-Path $destination "instrument-assistant-0.6.3-data-probe.apk"
Copy-NewArtifact $apk $delivered
Copy-NewArtifact (Join-Path $workspace "VEHICLE-DATA-COMPARISON.md") (
    Join-Path $destination "VEHICLE-DATA-COMPARISON.md")
$runtime = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
Copy-NewArtifact (Join-Path $build "study-verification.json") (Join-Path $runtime "host.json")
foreach ($check in $expected) {
    $name = ($check.Folder -split "\\")[0]
    $target = Join-Path $runtime $name
    New-Item -ItemType Directory -Path $target -Force | Out-Null
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $build $check.Folder) -File) {
        Copy-NewArtifact $file.FullName (Join-Path $target $file.Name)
    }
}
[ordered]@{
    file = [IO.Path]::GetFileName($delivered)
    bytes = (Get-Item -LiteralPath $delivered).Length
    sha256 = $hash
    version_code = 13
    version_name = "0.6.3-data-connection-probe"
    android9_only_tested = $true
    host_tests_passed = 88
    data_runtime_checks_passed = 7
    compatibility_runtime_checks_passed = 4
    projection_runtime_checks_passed = 7
    same_certificate_as_0_6_2 = $true
    real_vehicle_data_verified = $false
    real_navigation_data_verified = $false
    physical_instrument_verified = $false
    physical_window_position_changed = $false
    readings_used_for_instrument = $false
} | ConvertTo-Json | Set-Content -LiteralPath "$delivered.verification.json" -Encoding UTF8
Write-Host "Delivered verified Android 9 probe APK; not a verified live instrument."
