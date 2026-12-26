param([switch]$Software, [switch]$Visible, [switch]$Audio)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
if (!(Test-Path -LiteralPath $alias)) { throw "Run build.ps1 to create the Windows ASCII path alias first." }
$env:ANDROID_HOME = Join-Path $alias ".toolchain\sdk"
$env:ANDROID_AVD_HOME = Join-Path $alias ".toolchain\avd"
$acceleration = "auto"
if ($Software) {
    $env:ANDROID_I_WANT_MY_TCG = "yes"
    $acceleration = "off"
}
$emulator = Join-Path $env:ANDROID_HOME "emulator\emulator.exe"
if (!(Test-Path -LiteralPath $emulator) -or !(Test-Path -LiteralPath (Join-Path $env:ANDROID_AVD_HOME "OSNPreview.ini"))) {
    throw "The local OSNPreview AVD and optional Emulator/Image28 components are required."
}
$mode = if ($Visible) { "visible" } else { "headless" }
Write-Host "Starting $mode Android 9 at 1920x720, serial emulator-5580. Keep this terminal running."
Write-Host "This script never installs a driver or Windows virtualization feature. Software mode is optional and unverified."
if (!$Software) {
    $check = & $emulator -accel-check 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "Emulator acceleration is unavailable: $check. Enable an approved Windows hypervisor and reboot before retrying."
    }
}
$arguments = @(
    "-avd", "OSNPreview", "-port", "5580",
    "-no-snapshot", "-no-boot-anim", "-gpu", "software", "-accel", $acceleration,
    "-feature", "-Vulkan", "-show-kernel"
)
if (!$Visible) { $arguments += "-no-window" }
if (!$Audio) { $arguments += "-no-audio" }
& $emulator @arguments
if ($LASTEXITCODE -ne 0) { throw "Emulator exited with code $LASTEXITCODE. Do not install a hypervisor driver automatically." }
