param(
    [string]$Serial = "emulator-5580",
    [Parameter(Mandatory = $true)][string]$OutputPath
)
$ErrorActionPreference = "Stop"
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $root ".toolchain\sdk\platform-tools\adb.exe"
if ($Serial -notmatch "^emulator-\d+$" -or
    ((& $adb -s $Serial shell getprop ro.kernel.qemu) -join "").Trim() -ne "1") {
    throw "Screenshot capture is restricted to a verified emulator."
}
$output = [IO.Path]::GetFullPath($OutputPath)
New-Item -ItemType Directory -Force -Path ([IO.Path]::GetDirectoryName($output)) | Out-Null
$start = [Diagnostics.ProcessStartInfo]::new()
$start.FileName = $adb
$start.UseShellExecute = $false
$start.CreateNoWindow = $true
$start.RedirectStandardOutput = $true
$start.RedirectStandardError = $true
foreach ($argument in @("-s", $Serial, "exec-out", "screencap", "-p")) { $start.ArgumentList.Add($argument) }
$process = [Diagnostics.Process]::Start($start)
$file = [IO.File]::Create($output)
try {
    $process.StandardOutput.BaseStream.CopyTo($file)
    $errorText = $process.StandardError.ReadToEnd()
    $process.WaitForExit()
    if ($process.ExitCode -ne 0) { throw "Screenshot capture failed: $errorText" }
} finally {
    $file.Dispose()
    $process.Dispose()
}
Write-Output $output
