param(
    [int]$Port = 5560,
    [string]$AudioLibrary
)

$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
$serial = "emulator-$Port"
if (!$AudioLibrary) {
    $AudioLibrary = Join-Path $workspace (
        ".toolchain\arm64-image-check\android.hardware.audio@4.0-impl.entry-ns.so")
}

foreach ($path in @($adb, $AudioLibrary)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) {
        throw "Missing required file: $path"
    }
}

& $adb -s $serial root | Out-Null
Start-Sleep -Seconds 2
& $adb -s $serial wait-for-device

# Push beside the persistent source path. The shell decides whether the bind
# mount is already correct before replacing either the source file or target.
& $adb -s $serial push $AudioLibrary `
    /data/local/tmp/audio-impl-entry-ns.next.so | Out-Null

& $adb -s $serial shell @'
set -e
setenforce 0
stop hardware-google-media-c2-hal-1-0 2>/dev/null || true
stop vendor.audio-hal-2-0 2>/dev/null || true

echo -n '' > /data/local/tmp/empty.so
chmod 644 /data/local/tmp/empty.so
chcon u:object_r:system_file:s0 /data/local/tmp/empty.so

bind_if_needed() {
  mount_point="$1"
  source="$2"
  current="$(awk -v point="$mount_point" '$5 == point { print $10; exit }' /proc/self/mountinfo)"
  if [ "$current" = "$source" ]; then
    return 0
  fi
  if [ -n "$current" ]; then
    umount -l "$mount_point" 2>/dev/null || true
  fi
  mount -o bind "$source" "$mount_point"
}

bind_if_needed /system/lib64/libstagefright_codec2_vndk.so /data/local/tmp/empty.so
bind_if_needed /vendor/lib64/libstagefright_codec2_vndk.so /data/local/tmp/empty.so

audio_target=/vendor/lib64/hw/android.hardware.audio@4.0-impl.so
audio_source=/data/local/tmp/audio-impl-entry-ns.so
audio_next=/data/local/tmp/audio-impl-entry-ns.next.so
current_audio="$(awk -v point="$audio_target" '$5 == point { print $10; exit }' /proc/self/mountinfo)"
if [ "$current_audio" = "$audio_source" ] && [ -f "$audio_source" ]; then
  rm -f "$audio_next"
else
  if [ -n "$current_audio" ]; then
    umount -l "$audio_target" 2>/dev/null || true
  fi
  mv -f "$audio_next" "$audio_source"
  chmod 644 "$audio_source"
  chcon u:object_r:vendor_file:s0 "$audio_source"
  mount -o bind "$audio_source" "$audio_target"
fi

start vendor.audio-hal-2-0 2>/dev/null || true
setprop debug.hwui.renderer opengl
setprop pm.dexopt.install verify

echo "boot_completed=$(getprop sys.boot_completed)"
echo "abi=$(getprop ro.product.cpu.abi)"
echo "hwui=$(getprop debug.hwui.renderer)"
echo "codec_bindings=$(grep -c empty.so /proc/self/mountinfo)"
echo "audio_binding=$(grep -c audio-impl-entry-ns.so /proc/self/mountinfo)"
'@
