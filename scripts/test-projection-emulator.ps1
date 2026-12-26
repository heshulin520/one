param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "Only an emulator may run this harness." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-ProjectionAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-ProjectionAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        [int](Invoke-ProjectionAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28) {
    throw "An Android 9 emulator is required."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-ProjectionAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$result = Invoke-ProjectionAdb @("shell", "am", "instrument", "-w", "-e", "mode", "projection",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "10 projection runtime checks passed" -or
        ($result -join "`n") -match "FAIL|crashed") { throw "Projection runtime checks failed." }
$folder = Join-Path $build "projection-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("projection-selection.png", "projection-submitted.png", "projection-compositor.png", "projection-upper720.png", "projection-adjusted.png", "projection.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/projection-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Result export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$facts = Get-Content -LiteralPath (Join-Path $folder "projection.json") -Raw | ConvertFrom-Json
if ($facts.android_api -ne 28 -or $facts.runtime_checks_passed -ne 10 -or
        !$facts.owned_private_virtual_display_only -or !$facts.actual_compositor_frame_verified -or
        $facts.vehicle_connected -or $facts.physical_instrument_verified -or $facts.vehicle_data_projected) {
    throw "Unexpected projection test scope."
}
[ordered]@{
    android_api = 28
    serial = $Serial
    runtime_checks_passed = 10
    compositor_frame_verified = $true
    physical_instrument_verified = $false
    vehicle_connected = $false
    apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
