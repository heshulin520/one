param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$diagnostic = Join-Path $workspace "InstrumentAssistant\vehicle-diagnostics\build"
$assistant = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$diagnosticDir = Join-Path $workspace "delivery\diagnostic-0.2.2"
$assistantDir = Join-Path $workspace "delivery\osn-optimization-0.6.2"
foreach ($suffix in @("", "-saf")) {
    $result = Get-Content -LiteralPath (Join-Path $diagnostic "diagnostic-runtime-$Serial$suffix.json") -Raw |
        ConvertFrom-Json
    $expected = if ($suffix) { 1 } else { 8 }
    if ($result.android_api -ne 28 -or $result.runtime_checks_passed -ne $expected -or $result.vehicle_connected) {
        throw "Final diagnostic Android 9 runtime verification is missing."
    }
    $hash = (Get-FileHash -LiteralPath (Join-Path $diagnostic "outputs\apk\debug\vehicle-diagnostics-debug.apk")).Hash
    if ($hash -ne $result.apk_sha256) { throw "Diagnostic runtime verification targets another build." }
}
$compatibility = Join-Path $assistant "compatibility-runtime\$Serial"
$info = Get-Content -LiteralPath (Join-Path $compatibility "verification.json") -Raw | ConvertFrom-Json
$projectionDir = Join-Path $assistant "projection-runtime\$Serial"
$projection = Get-Content -LiteralPath (Join-Path $projectionDir "verification.json") -Raw | ConvertFrom-Json
$fuel = Get-Content -LiteralPath (Join-Path $assistant "fuel-runtime-$Serial.json") -Raw | ConvertFrom-Json
$hostReport = Get-Content -LiteralPath (Join-Path $assistant "study-verification.json") -Raw | ConvertFrom-Json
$hash = (Get-FileHash -LiteralPath (Join-Path $assistant "outputs\apk\debug\embrace-study-debug.apk")).Hash
if ($info.android_api -ne 28 -or $info.runtime_checks_passed -ne 4 -or $info.apk_sha256 -ne $hash -or
        $fuel.android_sdk -ne 28 -or $fuel.runtime_checks_passed -ne 4 -or $fuel.apk_sha256 -ne $hash -or
        $projection.android_api -ne 28 -or $projection.runtime_checks_passed -ne 7 -or
        $projection.apk_sha256 -ne $hash -or !$projection.compositor_frame_verified -or
        $projection.physical_instrument_verified -or $projection.vehicle_connected -or
        $hostReport.android_canvas_test_count -ne 71 -or $hostReport.apk_sha256 -ne $hash) {
    throw "Final assistant Android 9 checks are missing or target another APK."
}
function Copy-NewArtifact {
    param([string]$Source, [string]$Destination)
    if (Test-Path -LiteralPath $Destination) { throw "Preserving existing artifact: $Destination" }
    Copy-Item -LiteralPath $Source -Destination $Destination
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Destination).Hash) {
        throw "Delivery copy differs from verified source."
    }
}
New-Item -ItemType Directory -Path $diagnosticDir, $assistantDir -Force | Out-Null
$diagnosticApk = Join-Path $diagnosticDir "vehicle-diagnostic-0.2.2-osn-flymelink.apk"
$assistantApk = Join-Path $assistantDir "instrument-assistant-0.6.2-parked-projection.apk"
Copy-NewArtifact (Join-Path $diagnostic "outputs\apk\debug\vehicle-diagnostics-debug.apk") $diagnosticApk
Copy-NewArtifact (Join-Path $assistant "outputs\apk\debug\embrace-study-debug.apk") $assistantApk
foreach ($suffix in @("", "-saf")) {
    Copy-NewArtifact (Join-Path $diagnostic "diagnostic-runtime-$Serial$suffix.json") (
        Join-Path $diagnosticDir "diagnostic-runtime-$Serial$suffix.json")
}
$runtime = Join-Path $assistantDir "runtime"
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
foreach ($name in @("car-info.png", "car-info-return.png", "compatibility.json", "verification.json")) {
    Copy-NewArtifact (Join-Path $compatibility $name) (Join-Path $runtime $name)
}
Copy-NewArtifact (Join-Path $assistant "study-verification.json") (Join-Path $runtime "study-verification.json")
Copy-NewArtifact (Join-Path $assistant "fuel-runtime-$Serial.json") (Join-Path $runtime "fuel-verification.json")
$projectionRuntime = Join-Path $runtime "projection"
New-Item -ItemType Directory -Path $projectionRuntime -Force | Out-Null
foreach ($name in @("projection-selection.png", "projection-submitted.png", "projection-compositor.png",
        "projection.json", "verification.json")) {
    Copy-NewArtifact (Join-Path $projectionDir $name) (Join-Path $projectionRuntime $name)
}
foreach ($apk in @($diagnosticApk, $assistantApk)) {
    [ordered]@{
        file = [IO.Path]::GetFileName($apk)
        bytes = (Get-Item -LiteralPath $apk).Length
        sha256 = (Get-FileHash -LiteralPath $apk).Hash
        android9_emulator_tested = $true
        vehicle_connection_tested = $false
        physical_instrument_output_enabled = $false
        parked_standard_presentation_probe = ($apk -eq $assistantApk)
        physical_instrument_verified = $false
    } | ConvertTo-Json | Set-Content -LiteralPath "$apk.verification.json" -Encoding UTF8
}
Write-Host "Copied verified APKs without replacing any previous delivery."
