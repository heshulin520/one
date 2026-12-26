param(
    [ValidateSet("All", "Jdk", "Gradle", "Platform", "BuildTools", "Adb", "CmdlineTools", "Emulator", "Image28")]
    [string]$Component = "All"
)
$ErrorActionPreference = "Stop"
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot "..\.toolchain"))
$downloads = Join-Path $root "downloads"
New-Item -ItemType Directory -Path $downloads -Force | Out-Null
$items = @(
    @{ Name = "Jdk"; File = "jdk17.zip"; Url = "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip"; Algorithm = "SHA256"; Hash = "eafba0944f777abdc74d5aad16049c9b5a1275b6ce99e2939ba9f7f3e6f08c87"; Parent = ""; Directory = "jdk-17.0.21+2" },
    @{ Name = "Gradle"; File = "gradle-8.9-bin.zip"; Url = "https://services.gradle.org/distributions/gradle-8.9-bin.zip"; Algorithm = "SHA256"; Hash = "d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab"; Parent = ""; Directory = "gradle-8.9" },
    @{ Name = "Platform"; File = "platform-34-base.zip"; Url = "https://dl.google.com/android/repository/platform-34-ext7_r03.zip"; Algorithm = "SHA1"; Hash = "1f2e9478d6a7601425ceaa553311dc43191f103d"; Parent = "sdk\platforms"; Directory = "android-34" },
    @{ Name = "BuildTools"; File = "build-tools-34.zip"; Url = "https://dl.google.com/android/repository/build-tools_r34-windows.zip"; Algorithm = "SHA1"; Hash = "62cfde1b6fcc3ad12a4d2ba1b537e752768bfd47"; Parent = "sdk\build-tools"; Directory = "34.0.0" },
    @{ Name = "Adb"; File = "platform-tools.zip"; Url = "https://dl.google.com/android/repository/platform-tools_r37.0.3-win.zip"; Algorithm = "SHA1"; Hash = "7fea85bc18d0480bc81d3603952d666f49496e5a"; Parent = "sdk"; Directory = "platform-tools" },
    @{ Name = "CmdlineTools"; File = "commandlinetools.zip"; Url = "https://dl.google.com/android/repository/commandlinetools-win-16111833_latest.zip"; Algorithm = "SHA1"; Hash = "57d04f2d75eb8e8fffc5000a987e5de4b5a63e9d"; Parent = "sdk\cmdline-tools"; Directory = "latest" },
    @{ Name = "Emulator"; File = "emulator-stable.zip"; Url = "https://dl.google.com/android/repository/emulator-windows_x64-16970787.zip"; Algorithm = "SHA1"; Hash = "7599293267e61ce67423f87848ff8219da09258b"; Parent = "sdk"; Directory = "emulator" },
    @{ Name = "Image28"; File = "image28.zip"; Url = "https://dl.google.com/android/repository/sys-img/android/x86_64-28_r04.zip"; Algorithm = "SHA1"; Hash = "d47a85c8f4e9fd57df97814ad8884eeb0f3a0ef0"; Parent = "sdk\system-images\android-28\default"; Directory = "x86_64" }
)
foreach ($item in $items) {
    if ($Component -ne "All" -and $Component -ne $item.Name) { continue }
    if ($Component -eq "All" -and $item.Name -in @("Emulator", "Image28")) { continue }
    $parent = if ($item.Parent) { Join-Path $root $item.Parent } else { $root }
    $target = [IO.Path]::GetFullPath((Join-Path $parent $item.Directory))
    if (!$target.StartsWith($root + "\", [StringComparison]::OrdinalIgnoreCase)) { throw "Target escaped toolchain directory" }
    if (Test-Path -LiteralPath $target) {
        Write-Host "$($item.Name) already installed: $target"
        continue
    }
    $archive = Join-Path $downloads $item.File
    if (!(Test-Path -LiteralPath $archive)) {
        Write-Host "Downloading $($item.Name)"
        # Best-effort revocation handles unavailable Windows CRL endpoints; TLS verification stays enabled.
        & curl.exe --ssl-revoke-best-effort --fail --location --retry 3 --output $archive $item.Url
        if ($LASTEXITCODE -ne 0) { throw "Download failed: $($item.Name)" }
    }
    if ((Get-FileHash -LiteralPath $archive -Algorithm $item.Algorithm).Hash -ne $item.Hash) {
        throw "Checksum mismatch: $archive. Keep it for inspection; do not extract."
    }
    $staging = Join-Path $downloads ("extract-" + $item.Name + "-" + [Guid]::NewGuid().ToString("N"))
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::ExtractToDirectory($archive, $staging)
    $directories = @(Get-ChildItem -LiteralPath $staging -Directory)
    if ($directories.Count -ne 1) { throw "Unexpected archive structure: $staging" }
    $source = [IO.Path]::GetFullPath($directories[0].FullName)
    if (!$source.StartsWith($root + "\", [StringComparison]::OrdinalIgnoreCase)) { throw "Source escaped toolchain directory" }
    New-Item -ItemType Directory -Path $parent -Force | Out-Null
    Move-Item -LiteralPath $source -Destination $target
    Write-Host "Installed $($item.Name): $target"
}
Write-Host "Official tool licenses remain in their distributions. This script does not run sdkmanager license acceptance."
