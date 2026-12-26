param([string]$Serial = "emulator-5584", [switch]$Unified)
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only the owned API28 emulator." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-SceneAdb([string[]]$Arguments) {
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ([int](Invoke-SceneAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28 -or
        (Invoke-SceneAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        (Invoke-SceneAdb @("emu", "avd", "name"))[0].Trim() -ne "OSNCompatibility28") {
    throw "Owned Android9 AVD required."
}
$module = if ($Unified) { "embrace-study" } else { "scene-assistant" }
$package = if ($Unified) { "dev.instrument.embracestudy" } else { "dev.instrument.sceneassistant" }
$count = if ($Unified) { 17 } else { 12 }
$prior = (Invoke-SceneAdb @("shell", "dumpsys", "package", $package)) -join "`n"
$priorCode = if ($prior -match "versionCode=(\d+)") { [int]$Matches[1] } else { $null }
$build = Join-Path $workspace "InstrumentAssistant\$module\build"
foreach ($path in @("debug\$module-debug.apk", "androidTest\debug\$module-debug-androidTest.apk")) {
    Invoke-SceneAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$runner = if ($Unified) { "StudySmokeRunner" } else { "SceneSmokeRunner" }
$result = Invoke-SceneAdb @("shell", "am", "instrument", "-w", "-e", "mode", "scene",
    "$package.test/dev.instrument.embracestudy.$runner")
$result
if (($result -join "`n") -notmatch "$count scene runtime checks passed" -or
        ($result -join "`n") -match "FAIL|crashed") { throw "Scene runtime checks failed." }
$folder = Join-Path $build "scene-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("场景封面.png", "场景歌词.png", "场景对照.png", "scene.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb; $start.UseShellExecute = $false; $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true; $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", $package,
            "cat", "files/scene-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output); $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Evidence export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$facts = Get-Content -LiteralPath (Join-Path $folder "scene.json") -Raw | ConvertFrom-Json
if ($facts.android_api -ne 28 -or $facts.runtime_checks_passed -ne $count -or
        $facts.application_id -ne $package -or !$facts.synthetic_events_only -or
        $facts.vehicle_connected -or $facts.real_navigation_verified -or
        $facts.physical_projection_started_by_rules -or $facts.vehicle_control_writes -ne 0) {
    throw "Unexpected test scope."
}
if ($Unified -and (!$facts.unified_application -or !$facts.single_launcher_verified)) {
    throw "Unified launcher verification failed."
}
$facts | Add-Member -NotePropertyName prior_installed_version_code -NotePropertyValue $priorCode
$facts | Add-Member -NotePropertyName install_replace_succeeded -NotePropertyValue $true
$facts | Add-Member -NotePropertyName apk_sha256 -NotePropertyValue (
    Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\$module-debug.apk")).Hash
$facts | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
