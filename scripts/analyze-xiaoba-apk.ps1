param([switch]$SkipJadx)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$ascii = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$apk = Join-Path $workspace "xiaoba-launcher-v3.0-10-25.apk"
$toolApk = Join-Path $ascii "xiaoba-launcher-v3.0-10-25.apk"
$out = Join-Path $workspace "apk-analysis\xiaoba-v3-0-10-25"
$tools = Join-Path $ascii ".toolchain\sdk\build-tools\34.0.0"
$jadx = Join-Path $ascii ".toolchain\jadx-1.5.7\bin\jadx.bat"
if (!(Test-Path -LiteralPath $apk -PathType Leaf)) { throw "APK not found." }
if (!(Test-Path -LiteralPath $toolApk -PathType Leaf)) { throw "ASCII workspace junction not found." }
New-Item -ItemType Directory -Path $out -Force | Out-Null
Get-FileHash -LiteralPath $apk -Algorithm SHA256 | Format-List |
    Out-File -LiteralPath (Join-Path $out "apk-sha256.txt") -Encoding utf8
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $archive.Entries | Select-Object FullName,Length,CompressedLength |
        Export-Csv -LiteralPath (Join-Path $out "inventory.csv") -NoTypeInformation -Encoding UTF8
    # Only this named auxiliary DEX is extracted. No package scripts or binaries run.
    $entry = $archive.GetEntry("assets/xiaoba_system_link.dex")
    if ($entry) {
        if ($entry.Length -gt 1048576) { throw "Unexpected auxiliary DEX size." }
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,
            (Join-Path $out "xiaoba_system_link.dex"), $true)
    }
} finally { $archive.Dispose() }
& (Join-Path $tools "aapt.exe") dump badging $toolApk |
    Out-File -LiteralPath (Join-Path $out "package-badging.txt") -Encoding utf8
if ($LASTEXITCODE -ne 0) { throw "aapt badging failed." }
& (Join-Path $tools "aapt.exe") dump xmltree $toolApk AndroidManifest.xml |
    Out-File -LiteralPath (Join-Path $out "manifest-tree.txt") -Encoding utf8
if ($LASTEXITCODE -ne 0) { throw "aapt manifest failed." }
$previousJava = $env:JAVA_HOME
try {
    $env:JAVA_HOME = Join-Path $ascii ".toolchain\jdk-17.0.21+2"
    & (Join-Path $tools "apksigner.bat") verify --verbose --print-certs $toolApk |
        Out-File -LiteralPath (Join-Path $out "signature.txt") -Encoding utf8
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed." }
    if (!$SkipJadx) {
        # Use the existing ASCII junction for Windows Java path compatibility.
        & $jadx --config none -j 2 -d (Join-Path $ascii "apk-analysis\xiaoba-v3-0-10-25\jadx") `
            (Join-Path $ascii "xiaoba-launcher-v3.0-10-25.apk")
        if ($LASTEXITCODE -ne 0) { throw "JADX returned errors; inspect partial output." }
    }
} finally { $env:JAVA_HOME = $previousJava }
Write-Host "Static APK inspection complete. Target app was not installed or executed."
