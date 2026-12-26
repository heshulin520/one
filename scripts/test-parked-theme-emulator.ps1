param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only the owned API28 compatibility emulator on port 5584." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-ThemeAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-ThemeAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        [int](Invoke-ThemeAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28 -or
        (Invoke-ThemeAdb @("emu", "avd", "name"))[0].Trim() -ne "OSNCompatibility28") {
    throw "The owned Android 9 compatibility AVD is required."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-ThemeAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$previous = (Invoke-ThemeAdb @("shell", "appops", "get", "dev.instrument.embracestudy", "SYSTEM_ALERT_WINDOW")) -join "`n"
$previousMode = "default"
if ($previous -match "SYSTEM_ALERT_WINDOW:\s*(allow|deny|ignore|default)") { $previousMode = $Matches[1] }
try {
    # Grant only in the isolated emulator fixture and restore the prior app-op below.
    Invoke-ThemeAdb @("shell", "appops", "set", "dev.instrument.embracestudy", "SYSTEM_ALERT_WINDOW", "allow")
    $result = Invoke-ThemeAdb @("shell", "am", "instrument", "-w", "-e", "mode", "parked-theme",
        "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
    $result
    if (($result -join "`n") -notmatch "15 parked theme runtime checks passed" -or
            ($result -join "`n") -match "FAIL|crashed") { throw "Parked theme runtime checks failed." }
} finally {
    Invoke-ThemeAdb @("shell", "appops", "set", "dev.instrument.embracestudy", "SYSTEM_ALERT_WINDOW", $previousMode)
}
$folder = Join-Path $build "parked-theme-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("theme-empty.png", "theme-cover.png", "theme-lyrics.png", "theme-overlay.png", "theme-full.png", "theme-fit-orange.png", "theme-fit-blue.png", "theme-fit-lyrics.png", "theme-fit-missing.png", "theme.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/parked-theme-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Evidence export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$facts = Get-Content -LiteralPath (Join-Path $folder "theme.json") -Raw | ConvertFrom-Json
if ($facts.android_api -ne 28 -or $facts.runtime_checks_passed -ne 15 -or
        !$facts.standard_theme_compositor_verified -or !$facts.overlay_2038_compositor_verified -or
        !$facts.transparent_perimeter_underlay_visible -or !$facts.full_width_origin_compositor_verified -or
        $facts.full_width_measured_px -ne 1920 -or $facts.full_height_measured_px -ne 720 -or $facts.physical_instrument_verified -or
        $facts.vehicle_connected -or $facts.live_netease_connection_verified -or
        !$facts.fitted_header_footer_clear -or !$facts.blue_orange_backdrop_switch_verified -or
        !$facts.missing_artwork_backdrop_clear_verified) { throw "Invalid test scope." }
[ordered]@{
    android_api = 28
    serial = $Serial
    runtime_checks_passed = 15
    full_width_origin_compositor_verified = $true
    physical_instrument_verified = $false
    live_netease_connection_verified = $false
    apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash
    evidence = @(Get-ChildItem -LiteralPath $folder -File | Where-Object { $_.Name -ne "verification.json" } |
        ForEach-Object { [ordered]@{ file = $_.Name; sha256 = (Get-FileHash -LiteralPath $_.FullName).Hash } })
} | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
