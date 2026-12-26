param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "Only an emulator may run this harness." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-CarInfoAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-CarInfoAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        [int](Invoke-CarInfoAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28) {
    throw "An Android 9 emulator is required."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-CarInfoAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$result = Invoke-CarInfoAdb @("shell", "am", "instrument", "-w", "-e", "mode", "compatibility",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "4 compatibility runtime checks passed" -or
        ($result -join "`n") -match "FAIL|crashed") { throw "Compatibility runtime checks failed." }
$folder = Join-Path $build "compatibility-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("car-info.png", "car-info-return.png", "compatibility.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/compatibility-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Result export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$metadata = Get-Content -LiteralPath (Join-Path $folder "compatibility.json") -Raw | ConvertFrom-Json
if ($metadata.android_api -ne 28 -or $metadata.scope_package -ne "dev.instrument.embracestudy" -or
        $metadata.physical_output_attempted -or $metadata.live_vehicle_data_connected) {
    throw "Unexpected runtime facts."
}
[ordered]@{
    android_api = 28
    serial = $Serial
    runtime_checks_passed = 4
    physical_output_attempted = $false
    vehicle_connected = $false
    apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
