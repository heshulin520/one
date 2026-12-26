param([string]$Serial = "emulator-5584")
$ErrorActionPreference = "Stop"
if ($Serial -ne "emulator-5584") { throw "Use only the owned Android9 compatibility emulator." }

# These runners share one package and activities; concurrent runs invalidate evidence.
$cases = @(
    "test-scene-assistant-emulator.ps1",
    "test-data-connection-emulator.ps1",
    "test-reference-link-emulator.ps1",
    "test-parked-theme-emulator.ps1",
    "test-projection-emulator.ps1",
    "test-car-info-emulator.ps1"
)
foreach ($case in $cases) {
    Write-Output "Running $case on $Serial"
    $script = Join-Path $PSScriptRoot $case
    if ($case -eq "test-scene-assistant-emulator.ps1") {
        & $script -Serial $Serial -Unified
    } else {
        & $script -Serial $Serial
    }
}
Write-Output "Completed all six unified Android9 runtime suites."
