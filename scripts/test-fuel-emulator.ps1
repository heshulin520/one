param([string]$Serial = "emulator-5582")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "This harness must never target a vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-FuelAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-FuelAdb -Arguments @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "The selected device is not an emulator."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-FuelAdb -Arguments @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$result = Invoke-FuelAdb -Arguments @("shell", "am", "instrument", "-w", "-e", "mode", "fuel",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "4 fuel runtime checks passed") { throw "Fuel runtime checks failed." }
$folder = Join-Path $build "fuel-emulator-screenshots\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("fuel-cluster-cover.png", "fuel-cluster-lyrics.png", "fuel-dual-cover.png", "fuel-dual-lyrics.png")) {
    # Preserve PNG bytes; PowerShell native stdout redirection may convert them to text.
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($argument in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/fuel-screenshots/$name")) {
        $start.ArgumentList.Add($argument)
    }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "PNG export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally {
        $output.Dispose()
        $process.Dispose()
    }
}
[ordered]@{
    serial = $Serial
    android_sdk = [int](Invoke-FuelAdb -Arguments @("shell", "getprop", "ro.build.version.sdk"))
    runtime_checks_passed = 4
    apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash
    private_compositor_cover_and_lyrics_checked = $true
    fuel_data_present = $false
    vehicle_connected = $false
    physical_cluster_output_tested = $false
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $build "fuel-runtime-$Serial.json") -Encoding UTF8
Write-Host "Fuel UI passed on $Serial; actual vehicle fuel and physical output remain unverified."
