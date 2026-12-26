param([switch]$Force)
$ErrorActionPreference = "Stop"

$source = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot "..\signing\debug.keystore"))
$androidHome = Join-Path $HOME ".android"
$destination = Join-Path $androidHome "debug.keystore"
$expected = "B63BE06C0D1DC924B14F20E9FC6400382A09EA258EC58825A7875C42F7B53490"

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
