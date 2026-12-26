param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only the owned Android9 compatibility emulator." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-DataAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-DataAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1" -or
        [int](Invoke-DataAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne 28) {
    throw "An Android 9 emulator is required."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
foreach ($path in @("debug\embrace-study-debug.apk", "androidTest\debug\embrace-study-debug-androidTest.apk")) {
    Invoke-DataAdb @("install", "-r", (Join-Path $build "outputs\apk\$path"))
}
$result = Invoke-DataAdb @("shell", "am", "instrument", "-w", "-e", "mode", "data",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "16 data connection runtime checks passed" -or
        ($result -join "`n") -match "FAIL|crashed") { throw "Data connection runtime checks failed." }
$folder = Join-Path $build "data-runtime\$Serial"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
foreach ($name in @("data-idle.png", "data-vehicle-api-unavailable.png",
        "data-navigation-synthetic-unverified.png", "data-joint-saved.png", "data-runtime.json", "assistant-session.json")) {
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($arg in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/data-checks/$name")) { $start.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::Start($start)
    $stderr = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $folder $name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Export failed: $($stderr.GetAwaiter().GetResult())" }
    } finally { $output.Dispose(); $process.Dispose() }
}
$verification = Get-Content -LiteralPath (Join-Path $folder "data-runtime.json") -Raw | ConvertFrom-Json
if ($verification.android_api -ne 28 -or $verification.vehicle_connected -or
        $verification.real_navigation_source_tested -or !$verification.receiver_cleanup_verified -or
        !$verification.thirty_second_timeout_verified -or $verification.runtime_checks_passed -ne 16 -or
        !$verification.analysis_checklist_verified -or !$verification.reopened_page_safe_merge_verified -or
        !$verification.session_archive_verified -or !$verification.report_identity_verified -or
        !$verification.missing_api_terminal_verified -or !$verification.bounded_missing_service_recovery_verified -or
        !$verification.connection_stage_backup_verified -or $verification.automatic_projection_restore) {
    throw "Unexpected runtime claims."
}
$verification | Add-Member -NotePropertyName apk_sha256 -NotePropertyValue (
    Get-FileHash -LiteralPath (Join-Path $build "outputs\apk\debug\embrace-study-debug.apk")).Hash
$verification | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $folder "verification.json") -Encoding UTF8
