param([string]$Serial = "emulator-5582", [switch]$Linkage)
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "This probe must never target a vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-ProbeAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
function Export-ProbeScreenshot {
    param([string]$Name, [string]$Folder)
    # Stream native stdout, avoiding PowerShell's text conversion of PNG bytes.
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $adb
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    foreach ($argument in @("-s", $Serial, "exec-out", "run-as", "dev.instrument.embracestudy",
            "cat", "files/netease-screenshots/$Name")) {
        $start.ArgumentList.Add($argument)
    }
    $process = [Diagnostics.Process]::Start($start)
    $errorOutput = $process.StandardError.ReadToEndAsync()
    $output = [IO.File]::Create((Join-Path $Folder $Name))
    try {
        $process.StandardOutput.BaseStream.CopyTo($output)
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "PNG export failed: $($errorOutput.GetAwaiter().GetResult())" }
    } finally {
        $output.Dispose()
        $process.Dispose()
    }
}
if ((Invoke-ProbeAdb -Arguments @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "The selected target is not an emulator."
}
$packages = Invoke-ProbeAdb -Arguments @("shell", "pm", "list", "packages", "com.netease.cloudmusic.iot")
if (($packages -join "`n").Trim() -ne "package:com.netease.cloudmusic.iot") {
    throw "Install and open the unmodified NetEase APK first."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$hostApk = Join-Path $build "outputs\apk\debug\embrace-study-debug.apk"
$testApk = Join-Path $build "outputs\apk\androidTest\debug\embrace-study-debug-androidTest.apk"
foreach ($apk in @($hostApk, $testApk)) {
    Invoke-ProbeAdb -Arguments @("install", "-r", $apk)
}
$mode = if ($Linkage) { "netease-linkage" } else { "netease" }
$result = Invoke-ProbeAdb -Arguments @("shell", "am", "instrument", "-w", "-e", "mode", $mode,
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if ($Linkage) {
    if (($result -join "`n") -notmatch "7 NetEase linkage checks passed") {
        throw "Real NetEase assistant linkage did not pass."
    }
    $json = Invoke-ProbeAdb -Arguments @("shell", "run-as", "dev.instrument.embracestudy",
        "cat", "files/netease-linkage.json")
    $json | Set-Content -LiteralPath (Join-Path $build "netease-linkage.json") -Encoding UTF8
    $screenshots = Join-Path $build "netease-screenshots"
    New-Item -ItemType Directory -Force -Path $screenshots | Out-Null
    foreach ($name in @("netease-single-cover.png", "netease-single-lyrics.png",
            "netease-instrument-cover.png", "netease-instrument-lyrics.png",
            "netease-cluster-cover.png", "netease-cluster-lyrics.png",
            "netease-dual-cover.png", "netease-dual-lyrics.png")) {
        Export-ProbeScreenshot -Name $name -Folder $screenshots
    }
    Write-Host "Real NetEase linkage passed on $Serial; no vehicle compatibility claimed."
    return
}
if (($result -join "`n") -notmatch "NetEase public browser observation recorded") {
    throw "No complete NetEase observation report was produced."
}
$folder = Join-Path $workspace "apk-analysis\netease-custom-6.2.51"
$json = Invoke-ProbeAdb -Arguments @("shell", "run-as", "dev.instrument.embracestudy",
    "cat", "files/netease-media-probe.json")
$json | Set-Content -LiteralPath (Join-Path $folder "netease-media-probe.json") -Encoding UTF8
# A successful probe command is not a successful music-linkage test.
$report = Get-Content -LiteralPath (Join-Path $folder "netease-media-probe.json") -Raw | ConvertFrom-Json
Write-Host "Browser connection: $($report.connection)"
Write-Host "Playing song observed: $($report.playing_song_observed)"
Write-Host "This is a service observation, not an assistant rendering acceptance pass. Use -Linkage for that test."
