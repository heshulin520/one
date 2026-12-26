param([switch]$Verify)
$ErrorActionPreference = "Stop"
$tasks = @("-Pandroid.useAndroidX=true", ":car-launcher:assembleDebug")
if ($Verify) {
    $tasks += @(":core:test", ":car-launcher:testDebugUnitTest",
        ":car-launcher:assembleDebugAndroidTest", ":car-launcher:lintDebug")
}
$originalPath = $env:Path
try {
    # Quoted PATH entries break AGP's test JVM argument file on this host.
    $env:Path = ($originalPath -split ";" | ForEach-Object { $_.Trim('"') }) -join ";"
    & (Join-Path $PSScriptRoot "build.ps1") -Tasks $tasks
    if ($LASTEXITCODE -ne 0) { throw "Car launcher build failed." }
} finally {
    $env:Path = $originalPath
}
