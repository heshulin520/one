param(
    [ValidateRange(5554, 5584)][int]$Port = 5580,
    [switch]$Visible,
    [switch]$Audio,
    [ValidateSet("37.4.2", "37.3.10", "32.1.15")][string]$Engine = "37.3.10",
    [ValidateSet("r02", "r01")][string]$Image = "r02",
    [string]$AvdName = "OSNPreviewArm64",
    # QEMU's "max" CPU model exposes features that made Android 9 ART crash
    # while NetEase initialized Kotlin reflection. Keep the compatibility path
    # on real ARMv8-A CPU models.
    [ValidateSet("cortex-a57", "cortex-a53")][string]$Cpu = "cortex-a57",
    # Four TCG vCPUs repeatedly produced HAL/Hermes SIGSEGV or startup ANRs
    # with NetEase. A single vCPU is slower but passed the content and
    # same-process stability checks on the i7-7700 host.
    [ValidateRange(1, 8)][int]$Cores = 1,
    # swiftshader_indirect can deadlock in DrawFrameTask::postAndWait. The
    # "off" mode still provides a working lavapipe/SwiftShader guest path.
    [ValidateSet("swiftshader_indirect", "host", "off")][string]$Gpu = "off",
    [string]$DataDirectory,
    [string]$SdCard,
    [switch]$DisableUserdataEncryption
)
$ErrorActionPreference = "Stop"
if ($Port % 2) { throw "The emulator console port must be even." }
if ($Port -in @(5582, 5584)) { throw "Ports 5582 and 5584 are reserved for existing test devices." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$sdk = Join-Path $alias ".toolchain\sdk"
$root = switch ($Engine) {
    "32.1.15" { Join-Path $alias ".toolchain\emulator-10696886\emulator" }
    "37.4.2"  { Join-Path $alias ".toolchain\experimental-emulator-37.4.2" }
    default   { Join-Path $sdk "emulator" }
}
$avdRoot = Join-Path $alias ".toolchain\avd"
$avd = Join-Path $avdRoot "$AvdName.avd\config.ini"
$imageDirectory = if ($Image -eq "r01") {
    Join-Path $sdk "system-images\android-28\default-r01\arm64-v8a"
} else {
    Join-Path $sdk "system-images\android-28\default\arm64-v8a"
}
$imageMetadata = Join-Path $imageDirectory "source.properties"
$backend = if ($Visible) { "qemu-system-aarch64.exe" } else { "qemu-system-aarch64-headless.exe" }
$binary = Join-Path $root "qemu\windows-x86_64\$backend"
foreach ($path in @($avd, $imageMetadata, $binary)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing ARM64 emulator component: $path" }
}
if ($DataDirectory) {
    $DataDirectory = [IO.Path]::GetFullPath($DataDirectory)
    New-Item -ItemType Directory -Path $DataDirectory -Force | Out-Null
}
if ($SdCard) {
    $SdCard = [IO.Path]::GetFullPath($SdCard)
    if (!(Test-Path -LiteralPath $SdCard -PathType Leaf)) { throw "Missing SD card image: $SdCard" }
}
$engineMetadata = Join-Path $root "source.properties"
if (!(Test-Path -LiteralPath $engineMetadata -PathType Leaf) -or
    (Get-Content -LiteralPath $engineMetadata -Raw) -notmatch ("Pkg.Revision=" + [regex]::Escape($Engine) + "(\r?\n|$)")) {
    throw "The emulator engine metadata does not match the requested version."
}
if ((Get-Content -LiteralPath $imageMetadata -Raw) -notmatch "AndroidVersion.ApiLevel=28" -or
    (Get-Content -LiteralPath $imageMetadata -Raw) -notmatch "SystemImage.Abi=arm64-v8a") {
    throw "The guest image must be Android 9 / ARM64."
}
if ([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port |
    Where-Object { $_ -in @($Port, ($Port + 1)) }) {
    throw "Port $Port is already in use. Close only the intended emulator before replacing it."
}
# Android 9's SkiaGL path crashes under x86-host ARM64 TCG. Use the OpenGL
# HWUI pipeline, and allow the GLES backend to be tested independently.
$gpu = $Gpu
$cpuArg = $Cpu
$arguments = @("-avd", $AvdName, "-sysdir", $imageDirectory,
    "-port", "$Port", "-no-snapshot",
    "-no-boot-anim", "-gpu", $gpu, "-accel", "off", "-feature", "-Vulkan",
    "-show-kernel", "-verbose",
    "-prop", "ro.hw_timeout_multiplier=10",
    "-prop", "debug.hwui.renderer=opengl",
    "-prop", "dalvik.vm.usejit=false",
    "-prop", "dalvik.vm.usejitprofiles=false")
if ($DataDirectory) { $arguments += @("-datadir", $DataDirectory) }
if ($SdCard) { $arguments += @("-sdcard", $SdCard) }
if ($DisableUserdataEncryption) { $arguments += @("-feature", "-EncryptUserData") }
if (!$Visible) { $arguments += "-no-window" }
if (!$Audio) { $arguments += "-no-audio" }
# The ranchu machine exits immediately with this x86-host ARM64 backend, so use virt.
# The virt path ignores hw.cpu.ncore, so forward the vCPU count explicitly.
$arguments += @("-qemu", "-machine", "type=virt", "-cpu", $cpuArg, "-smp", "$Cores")
$logs = Join-Path $workspace (".toolchain\arm64-runs\" + (Get-Date -Format "yyyyMMdd-HHmmss"))
New-Item -ItemType Directory -Path $logs | Out-Null
$keys = @("ANDROID_HOME", "ANDROID_AVD_HOME", "ANDROID_EMULATOR_LAUNCHER_DIR", "ANDROID_I_WANT_MY_TCG", "PATH")
$original = @{}
foreach ($key in $keys) { $original[$key] = [Environment]::GetEnvironmentVariable($key, "Process") }
try {
    $env:ANDROID_HOME = $sdk
    $env:ANDROID_AVD_HOME = $avdRoot
    $env:ANDROID_EMULATOR_LAUNCHER_DIR = $root
    $env:ANDROID_I_WANT_MY_TCG = "yes"
    $env:PATH = "$root;$root\qemu\windows-x86_64;$root\lib64;$root\lib64\qt\lib;$root\bin64;$env:PATH"
    $window = if ($Visible) { "Normal" } else { "Hidden" }
    $process = Start-Process -FilePath $binary -WorkingDirectory $root -ArgumentList $arguments `
        -WindowStyle $window -RedirectStandardOutput (Join-Path $logs "emulator.out.log") `
        -RedirectStandardError (Join-Path $logs "emulator.err.log") -PassThru
    [ordered]@{
        pid = $process.Id; serial = "emulator-$Port"; avd = $AvdName
        emulator_engine = $Engine
        image_archive_revision = $Image
        image_directory = $imageDirectory
        image_android_api = 28; image_abi = "arm64-v8a"
        data_directory = if ($DataDirectory) { $DataDirectory } else { $null }
        sd_card = if ($SdCard) { $SdCard } else { $null }
        userdata_encryption = if ($DisableUserdataEncryption) { "disabled" } else { "emulator default" }
        machine = "virt"; cpu = $cpuArg; cores = $Cores
        cpu_mode = "experimental single-vCPU TCG software; no hardware acceleration"
        gpu_backend = $gpu; hwui_renderer = "opengl"
        visible = [bool]$Visible; audio_requested = [bool]$Audio
        boot_verified = $false; installation_verified = $false
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $logs "launch.json") -Encoding UTF8
    Write-Output "Started experimental Android 9 ARM64: emulator-$Port, PID $($process.Id)."
    Write-Output "Software emulation may be slow. A started process is not a completed Android boot."
    Write-Output "Logs: $logs"
} finally {
    foreach ($key in $keys) { [Environment]::SetEnvironmentVariable($key, $original[$key], "Process") }
}
