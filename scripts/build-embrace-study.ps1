param([switch]$SkipCanvasTests)
$ErrorActionPreference = "Stop"
# AndroidX is required by Robolectric's test-only dependencies, not the study APK.
$tasks = @("-Pandroid.useAndroidX=true", ":test-player:assembleDebug", ":test-player:lintDebug",
    ":test-player:testDebugUnitTest", ":embrace-study:assembleDebug",
    ":embrace-study:assembleDebugAndroidTest", ":embrace-study:lintDebug")
if (!$SkipCanvasTests) { $tasks += ":embrace-study:testDebugUnitTest" }
$originalPath = $env:Path
try {
    # AGP uses PATH in a test JVM argument; literal quotes break its argument file.
    # Normalize only this process and its children, never the user's saved PATH.
    $env:Path = ($originalPath -split ";" | ForEach-Object { $_.Trim('"') }) -join ";"
    & (Join-Path $PSScriptRoot "build.ps1") -Tasks $tasks
    & (Join-Path $PSScriptRoot "verify-embrace-host.ps1") -CanvasTestsIncluded:(!$SkipCanvasTests)
} finally {
    $env:Path = $originalPath
}
