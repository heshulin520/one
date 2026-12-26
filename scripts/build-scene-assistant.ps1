param()
$ErrorActionPreference = "Stop"
$originalPath = $env:Path
try {
    $env:Path = ($originalPath -split ";" | ForEach-Object { $_.Trim('"') }) -join ";"
    & (Join-Path $PSScriptRoot "build.ps1") -Tasks @("-Pandroid.useAndroidX=true",
        ":scene-assistant:assembleDebug", ":scene-assistant:assembleDebugAndroidTest",
        ":scene-assistant:testDebugUnitTest", ":scene-assistant:lintDebug")
} finally { $env:Path = $originalPath }
