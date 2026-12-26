param([string]$Serial = "emulator-5584", [switch]$Saf)
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only the owned Android9 compatibility emulator." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-DiagnosticAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-DiagnosticAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "Only a verified emulator may run these install/runtime checks."
}
$api = [int](Invoke-DiagnosticAdb @("shell", "getprop", "ro.build.version.sdk")).Trim()
if ($api -ne 28) { throw "This diagnostic runtime harness tests only Android 9." }
$build = Join-Path $workspace "InstrumentAssistant\vehicle-diagnostics\build"
Invoke-DiagnosticAdb @("install", "-r", (Join-Path $build "outputs\apk\debug\vehicle-diagnostics-debug.apk"))
Invoke-DiagnosticAdb @("install", "-r", (Join-Path $build "outputs\apk\androidTest\debug\vehicle-diagnostics-debug-androidTest.apk"))
$arguments = @("shell", "am", "instrument", "-w")
if ($Saf) { $arguments += @("-e", "mode", "saf") }
$arguments += @(
    "dev.instrument.diagnostics.test/dev.instrument.diagnostics.DiagnosticSmokeRunner")
$result = Invoke-DiagnosticAdb $arguments
$result
$expected = if ($Saf) { "1 diagnostic SAF export check passed" } else { "8 diagnostic runtime checks passed" }
if (($result -join "`n") -notmatch $expected -or
        ($result -join "`n") -match "crashed|failed") { throw "Diagnostic runtime checks did not pass." }
$report = [ordered]@{
    application_id = "dev.instrument.diagnostics"
    serial = $Serial
    android_api = $api
    runtime_checks_passed = $(if ($Saf) { 1 } else { 8 })
    real_system_document_picker_tested = [bool]$Saf
    failure_injection_in_test_apk_only = !$Saf
    vehicle_connected = $false
    osn_installation_verified = $false
    oem_vehicle_methods_invoked = $false
    physical_display_output_attempted = $false
    apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\vehicle-diagnostics-debug.apk")).Hash.ToLowerInvariant()
}
$suffix = if ($Saf) { "-saf" } else { "" }
$report | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $build "diagnostic-runtime-$Serial$suffix.json") -Encoding UTF8
