param()
$ErrorActionPreference = "Stop"
$originalPath = $env:Path
try {
    $env:Path = ($originalPath -split ";" | ForEach-Object { $_.Trim('"') }) -join ";"
    & (Join-Path $PSScriptRoot "build.ps1") -Tasks @("-Pandroid.useAndroidX=true",
        ":vehicle-diagnostics:assembleDebug", ":vehicle-diagnostics:assembleDebugAndroidTest",
        ":vehicle-diagnostics:lintDebug", ":vehicle-diagnostics:testDebugUnitTest")
    $workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
    $alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
    $apk = Join-Path $alias "InstrumentAssistant\vehicle-diagnostics\build\outputs\apk\debug\vehicle-diagnostics-debug.apk"
    $java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
    $signer = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
    $aapt = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\aapt.exe"
    $verification = & $java -jar $signer verify --verbose $apk
    $verification
    if ($LASTEXITCODE -ne 0) { throw "Diagnostic APK signature verification failed." }
    if (($verification -join "`n") -notmatch 'Verified using v2 scheme \(APK Signature Scheme v2\): true') {
        throw "The Android 9 compatibility APK requires a valid V2 signature."
    }
    # Default verification skips V1 for minSdk28; explicitly validate its legacy path.
    $legacyVerification = & $java -jar $signer verify --verbose --min-sdk-version 23 --max-sdk-version 23 $apk
    $legacyVerification
    if ($LASTEXITCODE -ne 0 -or ($legacyVerification -join "`n") -notmatch 'Verified using v1 scheme \(JAR signing\): true') {
        throw "The compatibility APK also requires a valid legacy V1 signature."
    }
    $badging = & $aapt dump badging $apk
    if ($LASTEXITCODE -ne 0 -or $badging -notcontains "sdkVersion:'28'" -or
            $badging -notcontains "targetSdkVersion:'28'") {
        throw "The diagnostic package must declare Android 9 minimum and target API 28."
    }
    $permissions = & $aapt dump permissions $apk
    if ($LASTEXITCODE -ne 0) { throw "Diagnostic manifest inspection failed." }
    if (@($permissions | Where-Object { $_ -match "uses-permission" }).Count -ne 0) {
        throw "The diagnostic APK must not request any permissions."
    }
    $testCount = 0
    foreach ($class in @("DiagnosticTest", "VehicleInventoryTest", "DiagnosticFilesTest", "ReportExportTest", "EvidenceInventoryTest")) {
        [xml]$tests = Get-Content -LiteralPath (Join-Path $alias "InstrumentAssistant\vehicle-diagnostics\build\test-results\testDebugUnitTest\TEST-dev.instrument.diagnostics.$class.xml")
        if ([int]$tests.testsuite.failures -ne 0 -or [int]$tests.testsuite.errors -ne 0 -or
                [int]$tests.testsuite.skipped -ne 0) { throw "Every diagnostic host check must pass." }
        $testCount += [int]$tests.testsuite.tests
    }
    if ($testCount -ne 56) { throw "Expected 56 diagnostic host checks." }
    Write-Host "Android 9 diagnostic APK verified: V1+V2 signatures; zero requested permissions; 56 host checks passed."
} finally {
    $env:Path = $originalPath
}
