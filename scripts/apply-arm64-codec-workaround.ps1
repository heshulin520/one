param(
    [ValidateRange(5554, 5584)][int]$Port = 5560
)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$adb = Join-Path $alias ".toolchain\sdk\platform-tools\adb.exe"
$serial = "emulator-$Port"
foreach ($path in @($adb)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing ADB: $path" }
}

# Root is available on these userdebug images and is required for mount.
& $adb -s $serial root 2>&1 | Out-Null
Start-Sleep -Seconds 5
& $adb -s $serial wait-for-device | Out-Null

$abi = (& $adb -s $serial shell getprop ro.product.cpu.abi).Trim()
$sdk = (& $adb -s $serial shell getprop ro.build.version.sdk).Trim()
if ($abi -ne "arm64-v8a" -or $sdk -ne "28") {
    throw "Expected Android 9 arm64-v8a, found api=$sdk abi=$abi"
}

# Data is mounted later than the early boot services. Keep retrying until
# /data/local/tmp exists instead of reporting a false success too early.
$deadline = (Get-Date).AddMinutes(5)
do {
    $tmpReady = ((& $adb -s $serial shell "[ -d /data/local/tmp ] && echo ready") -join "").Trim()
    if ($tmpReady -ne "ready") {
        Start-Sleep -Seconds 5
    }
} while ($tmpReady -ne "ready" -and (Get-Date) -lt $deadline)
if ($tmpReady -ne "ready") {
    throw "Timed out waiting for /data/local/tmp on $serial"
}

# The TCG interpreter mis-executes the libc++ static tables in this library and
# every process that dlopens it dies with SIGSEGV. An invalid ELF makes the
# dlopen fail cleanly instead of crashing the process.
& $adb -s $serial shell "setenforce 0; echo -n '' > /data/local/tmp/empty.so; chcon u:object_r:system_file:s0 /data/local/tmp/empty.so; mount -o bind /data/local/tmp/empty.so /system/lib64/libstagefright_codec2_vndk.so; mount -o bind /data/local/tmp/empty.so /vendor/lib64/libstagefright_codec2_vndk.so; setprop pm.dexopt.install verify; echo applied" | Out-Null

$state = & $adb -s $serial shell "grep -c empty.so /proc/self/mountinfo; getenforce"
$mountCount = [int](($state | Select-Object -First 1) -as [string]).Trim()
if ($mountCount -lt 2) {
    throw "Codec2 workaround did not apply both bind mounts on $serial (found $mountCount)"
}

Write-Output "codec2 workaround applied on $serial"
Write-Output ($state -join " ")
