param([string]$Serial = "emulator-5580")
$ErrorActionPreference = "Stop"
if ($Serial -notmatch "^emulator-\d+$") { throw "This study harness must never target a vehicle." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
function Invoke-StudyAdb {
    param([string[]]$Arguments)
    $result = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $result" }
    return $result
}
if ((Invoke-StudyAdb -Arguments @("shell", "getprop", "ro.kernel.qemu")).Trim() -ne "1") {
    throw "The selected target is not an emulator."
}
$apkRoot = Join-Path $workspace "InstrumentAssistant\embrace-study\build\outputs\apk"
Invoke-StudyAdb -Arguments @("install", "-r", (Join-Path $apkRoot "debug\embrace-study-debug.apk"))
Invoke-StudyAdb -Arguments @("install", "-r", (Join-Path $apkRoot "androidTest\debug\embrace-study-debug-androidTest.apk"))
$result = Invoke-StudyAdb -Arguments @("shell", "am", "instrument", "-w",
    "dev.instrument.embracestudy.test/dev.instrument.embracestudy.StudySmokeRunner")
$result
if (($result -join "`n") -notmatch "4 study runtime checks passed") { throw "Study runtime tests did not pass." }
$screenshots = Join-Path $workspace "InstrumentAssistant\embrace-study\build\emulator-screenshots"
New-Item -ItemType Directory -Path $screenshots -Force | Out-Null
Invoke-StudyAdb -Arguments @("pull",
    "/sdcard/Android/data/dev.instrument.embracestudy/files/study-screenshots/.", $screenshots)
