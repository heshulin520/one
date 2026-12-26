param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only the owned Android9 compatibility emulator." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-GuideAdb([string[]]$Arguments) {
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ([int](Invoke-GuideAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28 -or
        (Invoke-GuideAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        (Invoke-GuideAdb @("emu", "avd", "name"))[0].Trim() -ne "OSNCompatibility28") {
    throw "The owned Android9 AVD is required."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-GuideAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$result = Invoke-GuideAdb @("shell", "am", "instrument", "-w", "-e", "mode", "guide",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "18 navigation guide runtime checks passed" -or
        ($result -join "`n") -match "FAIL|crashed") { throw "Guide runtime checks failed." }
$folder = Join-Path $build "navigation-guide-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("导航左转.png", "导航右转歌词.png", "navigation-guide.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/navigation-guide-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Evidence export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$facts = Get-Content -LiteralPath (Join-Path $folder "navigation-guide.json") -Raw | ConvertFrom-Json
if ($facts.android_api -ne 28 -or $facts.runtime_checks_passed -ne 18 -or $facts.vehicle_connected -or
        $facts.real_navigation_verified -or !$facts.api28_guide_callback_and_canvas_verified) {
    throw "Invalid guide test scope."
}
$facts | Add-Member -NotePropertyName apk_sha256 -NotePropertyValue (
    Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash.ToLowerInvariant()
$facts | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
