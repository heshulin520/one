param([switch]$Force)
$ErrorActionPreference = "Stop"

$source = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot "..\signing\debug.keystore"))
$androidHome = Join-Path $HOME ".android"
$destination = Join-Path $androidHome "debug.keystore"
# Matches the certificate of all delivered APKs (SHA-256 b6b57444...).
$expected = "F75B5773397977E4162D2E07149EA850320D60F4F7A7E571F3BDF403784FE6FF"

if (!(Test-Path -LiteralPath $source)) {
    throw "Missing packaged debug keystore: $source"
}
if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $expected) {
    throw "Packaged debug keystore hash mismatch."
}
if (!(Test-Path -LiteralPath $androidHome)) {
    New-Item -ItemType Directory -Path $androidHome | Out-Null
}

if (Test-Path -LiteralPath $destination) {
    $current = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash
    if ($current -eq $expected) {
        Write-Output "Debug keystore already matches: $destination"
        return
    }
    if (!$Force) {
        throw "A different debug keystore exists. Re-run with -Force to back it up and replace it."
    }
    $backup = "$destination.backup-" + (Get-Date -Format "yyyyMMdd-HHmmss")
    Copy-Item -LiteralPath $destination -Destination $backup
    Write-Output "Backed up existing debug keystore: $backup"
}

Copy-Item -LiteralPath $source -Destination $destination
if ((Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -ne $expected) {
    throw "Installed debug keystore hash mismatch."
}
Write-Output "Installed update-compatible debug keystore: $destination"
