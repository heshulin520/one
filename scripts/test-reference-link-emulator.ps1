param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Only the owned Android9 compatibility emulator is allowed." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-ReferenceAdb([string[]]$Arguments) {
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ([int](Invoke-ReferenceAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28 -or
        (Invoke-ReferenceAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        (Invoke-ReferenceAdb @("emu", "avd", "name"))[0].Trim() -ne "OSNCompatibility28") {
    throw "The owned Android9 AVD is required."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-ReferenceAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$result = Invoke-ReferenceAdb @("shell", "am", "instrument", "-w", "-e", "mode", "reference-link",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "17 reference link runtime checks passed" -or
        ($result -join "`n") -match "FAIL|crashed") { throw "Reference runtime checks failed." }
$folder = Join-Path $build "reference-link-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("reference-fixture.png", "reference.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/reference-link-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Evidence export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$facts = Get-Content -LiteralPath (Join-Path $folder "reference.json") -Raw | ConvertFrom-Json
if ($facts.android_api -ne 28 -or $facts.runtime_checks_passed -ne 17 -or $facts.vehicle_connected -or
        $facts.real_navigation_verified -or $facts.physical_instrument_verified -or
        !$facts.binder_wire_api28_verified -or !$facts.reference_gauge_canvas_verified -or
        !$facts.parked_opt_in_missing_endpoints_verified) {
    throw "Invalid reference test scope."
}
$facts | Add-Member -NotePropertyName apk_sha256 -NotePropertyValue (
    Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash
$facts | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
