param([string]$Serial = "emulator-5580")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "This harness must never run against a real vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-Adb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-Adb -Arguments @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") { throw "Not an emulator" }
Invoke-Adb -Arguments @("install", "-r", (Join-Path $workspace "InstrumentAssistant\app\build\outputs\apk\debug\app-debug.apk"))
Invoke-Adb -Arguments @("install", "-r", (Join-Path $workspace "InstrumentAssistant\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk"))
try {
    Invoke-Adb -Arguments @("shell", "cmd", "notification", "allow_listener", "dev.instrument.assistant/dev.instrument.assistant.media.MediaAccessService")
    $result = Invoke-Adb -Arguments @("shell", "am", "instrument", "-w", "dev.instrument.assistant.test/dev.instrument.assistant.PreviewSmokeRunner")
    $result
    if (($result -join "`n") -notmatch "9 runtime checks passed") { throw "Runtime checks did not all pass" }
} finally {
    Invoke-Adb -Arguments @("shell", "cmd", "notification", "disallow_listener", "dev.instrument.assistant/dev.instrument.assistant.media.MediaAccessService")
}
