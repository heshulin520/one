param([string]$Serial = "emulator-5580", [string]$EvidenceDirectory = "")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "Only an emulator may run this harness, not a vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
$build = Join-Path $workspace "InstrumentAssistant\car-launcher\build"
$listener = "dev.cockpit.launcher/dev.cockpit.launcher.LauncherMediaService"
function Invoke-LauncherAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
function Export-LauncherScreenshot {
    param([string]$Name, [string]$Directory)
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($argument in @("-s", $Serial, "exec-out", "run-as", "dev.cockpit.launcher",
        "cat", "files/launcher-screenshots/$Name")) { $start.ArgumentList.Add($argument) }
    $process = [Diagnostics.Process]::Start($start)
    $file = [IO.File]::Create((Join-Path $Directory $Name))
    try {
        # Copy the binary stream, not PowerShell's text redirection of native output.
        $process.StandardOutput.BaseStream.CopyTo($file)
        $errorText = $process.StandardError.ReadToEnd()
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "Screenshot export failed: $errorText" }
    } finally {
        $file.Dispose()
        $process.Dispose()
    }
}
if ((Invoke-LauncherAdb @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "The target must be a verified emulator."
}
if ((Invoke-LauncherAdb @("shell", "getprop", "ro.build.version.sdk")).Trim() -ne "28") {
    throw "This launcher evidence harness targets Android 9 / API 28 only."
}
$enabled = (Invoke-LauncherAdb @("shell", "settings", "get", "secure", "enabled_notification_listeners")) -join ""
$wasEnabled = ($listener -in $enabled.Split(":")) -or
    ("dev.cockpit.launcher/.LauncherMediaService" -in $enabled.Split(":"))
$apk = Join-Path $build "outputs\apk\debug\car-launcher-debug.apk"
Invoke-LauncherAdb @("install", "-r", $apk)
Invoke-LauncherAdb @("install", "-r",
    (Join-Path $build "outputs\apk\androidTest\debug\car-launcher-debug-androidTest.apk"))
$packageDump = (Invoke-LauncherAdb @("shell", "dumpsys", "package", "dev.cockpit.launcher")) -join "`n"
$version = [regex]::Match($packageDump, "versionName=([^\s]+)")
if (!$version.Success) { throw "Could not read installed launcher version." }
try {
    if (!$wasEnabled) { Invoke-LauncherAdb @("shell", "cmd", "notification", "allow_listener", $listener) }
    $result = Invoke-LauncherAdb @("shell", "am", "instrument", "-w",
        "dev.cockpit.launcher.test/dev.cockpit.launcher.LauncherSmokeRunner")
    $result
    $output = $result -join "`n"
    $evidence = if ($EvidenceDirectory) { [IO.Path]::GetFullPath($EvidenceDirectory) } else { $build }
    New-Item -ItemType Directory -Force -Path $evidence | Out-Null
    $match = [regex]::Match($output, "(\d+) launcher runtime checks passed")
    if (!$match.Success -or $output -match "crashed|failed") {
        $output | Set-Content -LiteralPath (Join-Path $evidence "launcher-failed.txt") -Encoding UTF8
        try { Export-LauncherScreenshot -Name "launcher-failed.png" -Directory $evidence }
        catch { Write-Warning "Failure screenshot unavailable: $_" }
        throw "Launcher runtime checks did not pass."
    }
    $count = [int]$match.Groups[1].Value
    $screenshots = Join-Path $evidence "runtime-screenshots"
    New-Item -ItemType Directory -Force -Path $screenshots | Out-Null
    foreach ($name in @("launcher-day.png", "launcher-night.png", "launcher-apps.png",
        "launcher-settings.png", "launcher-media-test.png", "launcher-wallpaper.png",
        "launcher-navigation.png", "launcher-max-favorites.png", "launcher-custom-wallpaper-test.png")) {
        Export-LauncherScreenshot -Name $name -Directory $screenshots
    }
    [ordered]@{
        application_id = "dev.cockpit.launcher"
        serial = $Serial
        viewport = (Invoke-LauncherAdb @("shell", "wm", "size")) -join "; "
        density = (Invoke-LauncherAdb @("shell", "wm", "density")) -join "; "
        runtime_checks_passed = $count
        version_name = $version.Groups[1].Value
        android_api = 28
        vehicle_connected = $false
        osn_compatibility_verified = $false
        original_apk_installed = $false
        default_home_changed = $false
        media_source = "Callback/LRC assertions use an instrumentation-created standard MediaSession; no test audio"
        screenshots_may_include_preexisting_media_session = $true
        real_saf_picker_verified = $false
        local_wallpaper_decode_and_restore_verified = $true
        android9_immersive_recovery_verified = $true
        apk_sha256 = (Get-FileHash -LiteralPath $apk).Hash.ToLowerInvariant()
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $evidence "launcher-runtime.json") -Encoding UTF8
} finally {
    if (!$wasEnabled) { Invoke-LauncherAdb @("shell", "cmd", "notification", "disallow_listener", $listener) }
}
