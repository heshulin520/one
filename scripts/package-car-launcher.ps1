param(
    [switch]$ValidateOnly,
    [ValidateSet("0.2.0", "0.3.0")][string]$Version = "0.3.0",
    [switch]$AllowPartialVisual
)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$module = Join-Path $workspace "InstrumentAssistant\car-launcher"
$build = Join-Path $module "build"
$profile = if ($Version -eq "0.3.0") {
    @{ Code = 3; Units = 38; Runtime = 52; Design = "launcher-v3"; Wide = "viewport-720" }
} else {
    @{ Code = 2; Units = 21; Runtime = 43; Design = "launcher-v2"; Wide = "" }
}
$design = Join-Path $workspace "design-evidence\$($profile.Design)"
$apk = Join-Path $build "outputs\apk\debug\car-launcher-debug.apk"
$hash = (Get-FileHash -LiteralPath $apk).Hash.ToLowerInvariant()
$metadata = Get-Content -LiteralPath (Join-Path $build "outputs\apk\debug\output-metadata.json") -Raw |
    ConvertFrom-Json
if ($metadata.applicationId -ne "dev.cockpit.launcher" -or
    $metadata.elements.Count -ne 1 -or $metadata.elements[0].versionName -ne $Version -or
    $metadata.elements[0].versionCode -ne $profile.Code) {
    throw "Unexpected launcher APK metadata."
}

function Test-UnitReports([string]$Directory) {
    $files = @(Get-ChildItem -LiteralPath $Directory -Filter "TEST-*.xml" -File)
    if (!$files.Count) { throw "Missing unit test reports: $Directory" }
    $count = 0
    foreach ($file in $files) {
        [xml]$report = Get-Content -LiteralPath $file.FullName -Raw
        $suite = $report.testsuite
        if (!$suite -or [int]$suite.errors -or [int]$suite.failures -or [int]$suite.skipped) {
            throw "Unit tests did not all pass: $($file.FullName)"
        }
        $count += [int]$suite.tests
    }
    return $count
}
$unitTests = Test-UnitReports (Join-Path $build "test-results\testDebugUnitTest")
$coreTests = Test-UnitReports (Join-Path $workspace "InstrumentAssistant\core\build\test-results\test")
if ($unitTests -ne $profile.Units -or $coreTests -ne 18) { throw "Unexpected host test counts." }
[xml]$lint = Get-Content -LiteralPath (Join-Path $build "reports\lint-results-debug.xml") -Raw
if (!$lint.issues -or @($lint.issues.issue | Where-Object { $_.severity -in @("Error", "Fatal") }).Count) {
    throw "Missing or failed launcher Lint report."
}
$warnings = @($lint.issues.issue | Where-Object { $_.severity -eq "Warning" }).Count
$qa = Get-Content -LiteralPath (Join-Path $module "design-qa.md") -Raw
$qaMatch = [regex]::Match($qa, "(?m)^final result: (passed|blocked)\s*$")
if (!$qaMatch.Success -or $qa -notmatch [regex]::Escape("行境 $Version")) {
    throw "Missing or wrong-version visual QA report."
}
$visualStatus = $qaMatch.Groups[1].Value
if ($visualStatus -ne "passed" -and !$AllowPartialVisual) {
    throw "Visual fidelity is incomplete. Only -AllowPartialVisual may package this test preview."
}

$wideEvidence = @(
    @{ Directory = $(if ($profile.Wide) { Join-Path $design $profile.Wide } else { $build });
       Viewport = "Physical size: 1920x720"; Name = "1920x720" },
    @{ Directory = (Join-Path $design "viewport-1080"); Viewport = "Physical size: 1920x720; Override size: 1920x1080"; Name = "1920x1080" }
)
foreach ($evidence in $wideEvidence) {
    $report = Get-Content -LiteralPath (Join-Path $evidence.Directory "launcher-runtime.json") -Raw |
        ConvertFrom-Json
    if ($report.apk_sha256 -ne $hash -or $report.runtime_checks_passed -ne $profile.Runtime -or
        $report.version_name -ne $Version -or $report.application_id -ne $metadata.applicationId -or
        $report.viewport -ne $evidence.Viewport -or $report.density -ne "Physical density: 160" -or
        $report.serial -notmatch "^emulator-\d+$") {
        throw "Missing or stale final runtime checks: $($evidence.Name)"
    }
    if ($Version -eq "0.3.0" -and
        ($report.android_api -ne 28 -or $report.local_wallpaper_decode_and_restore_verified -ne $true -or
         $report.android9_immersive_recovery_verified -ne $true)) {
        throw "Missing Android 9 wallpaper regression checks."
    }
    foreach ($flag in @("vehicle_connected", "osn_compatibility_verified", "original_apk_installed",
        "default_home_changed", "real_saf_picker_verified")) {
        if ($report.$flag -isnot [bool] -or $report.$flag) { throw "Unexpected verification scope: $flag" }
    }
}
$narrowDirectory = Join-Path $design "viewport-narrow"
$narrow = Get-Content -LiteralPath (Join-Path $narrowDirectory "responsive-runtime.json") -Raw |
    ConvertFrom-Json
if ($narrow.apk_sha256 -ne $hash -or $narrow.result -ne "passed" -or $narrow.checks.Count -ne 5 -or
    $narrow.viewport -ne "1000x600" -or $narrow.serial -notmatch "^emulator-\d+$" -or
    $narrow.density -ne "Physical density: 160" -or $narrow.default_home_changed -ne $false) {
    throw "Missing or stale narrow-layout checks."
}
# Require both raw captures and their normalization records before distributing screenshots.
foreach ($folder in @((Join-Path $design "viewport-1080"), $narrowDirectory)) {
    $normalization = @(Get-Content -LiteralPath (Join-Path $folder "normalized-screenshots\normalization.json") -Raw |
        ConvertFrom-Json)
    if (!$normalization.Count) { throw "Missing screenshot normalization: $folder" }
    foreach ($record in $normalization) {
        if (!(Test-Path -LiteralPath $record.source -PathType Leaf) -or
            !(Test-Path -LiteralPath $record.output -PathType Leaf)) {
            throw "Missing raw or normalized screenshot."
        }
    }
}
foreach ($suffix in @("-release", "-1080-release")) {
    foreach ($name in @("home", "apps", "controls", "map-music")) {
        if (!(Test-Path -LiteralPath (Join-Path $design "compare-$name$suffix.png") -PathType Leaf)) {
            throw "Missing final visual comparison: $name$suffix"
        }
    }
}
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
function Get-VerifiedSignature([string]$Path) {
    $result = @(& $java -jar $signer verify --verbose --print-certs $Path 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed: $Path" }
    return $result
}
$signature = Get-VerifiedSignature $apk
$previousApk = Join-Path $workspace "delivery\car-launcher-0.1.0\xingjing-car-launcher-0.1.0-debug.apk"
$previousSignature = Get-VerifiedSignature $previousApk
$certificate = @($signature | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })
$previousCertificate = @($previousSignature | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })
if ($certificate.Count -ne 1 -or $previousCertificate.Count -ne 1 -or
    $certificate[0] -ne $previousCertificate[0]) { throw "Launcher update signing certificate changed." }
Write-Output "Verified $unitTests launcher + $coreTests core unit tests, $($profile.Runtime) + $($profile.Runtime) runtime and 5 narrow-layout checks."
Write-Output "Visual QA: $visualStatus; full reference fidelity is not verified."
Write-Output "APK SHA-256: $hash"
if ($ValidateOnly) { return }

$destination = Join-Path $workspace "delivery\car-launcher-$Version"
$handoff = Join-Path $workspace "交付"
$apkName = "车机桌面_$Version.apk"
$archive = Join-Path $handoff "车机桌面_$Version.zip"
foreach ($target in @($destination, (Join-Path $handoff $apkName), $archive)) {
    if (Test-Path -LiteralPath $target) { throw "Preserving existing delivery: $target" }
}
function Copy-Artifact([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Preserving existing artifact: $Target" }
    New-Item -ItemType Directory -Force -Path ([IO.Path]::GetDirectoryName($Target)) | Out-Null
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) {
        throw "Artifact copy verification failed: $Target"
    }
}
Copy-Artifact $apk (Join-Path $destination $apkName)
Copy-Artifact (Join-Path $module "测试说明.md") (Join-Path $destination "测试说明.md")
Copy-Artifact (Join-Path $workspace "CAR-LAUNCHER.md") (Join-Path $destination "功能说明.md")
Copy-Artifact (Join-Path $module "design-qa.md") (Join-Path $destination "design-qa.md")
foreach ($name in @("ARTWORK-LICENSE.txt", "MATERIAL-ICONS-LICENSE.txt")) {
    Copy-Artifact (Join-Path $module "src\main\assets\$name") (Join-Path $destination "licenses\$name")
}
foreach ($evidence in $wideEvidence) {
    Copy-Artifact (Join-Path $evidence.Directory "launcher-runtime.json") `
        (Join-Path $destination "verification\$($evidence.Name)\launcher-runtime.json")
    foreach ($image in Get-ChildItem -LiteralPath (Join-Path $evidence.Directory "runtime-screenshots") -Filter "*.png" -File) {
        Copy-Artifact $image.FullName (Join-Path $destination "screenshots\$($evidence.Name)\raw\$($image.Name)")
    }
}
Copy-Artifact (Join-Path $narrowDirectory "responsive-runtime.json") `
    (Join-Path $destination "verification\1000x600\responsive-runtime.json")
foreach ($image in Get-ChildItem -LiteralPath $narrowDirectory -Filter "*-raw.png" -File) {
    Copy-Artifact $image.FullName (Join-Path $destination "screenshots\1000x600\raw\$($image.Name)")
}
foreach ($entry in @(
    @{ Source = (Join-Path $design "viewport-1080"); Name = "1920x1080" },
    @{ Source = $narrowDirectory; Name = "1000x600" }
)) {
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $entry.Source "normalized-screenshots") -File) {
        Copy-Artifact $file.FullName (Join-Path $destination "screenshots\$($entry.Name)\normalized\$($file.Name)")
    }
}
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $build "test-results\testDebugUnitTest") -Filter "TEST-*.xml" -File) {
    Copy-Artifact $file.FullName (Join-Path $destination "verification\unit\launcher\$($file.Name)")
}
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $workspace "InstrumentAssistant\core\build\test-results\test") -Filter "TEST-*.xml" -File) {
    Copy-Artifact $file.FullName (Join-Path $destination "verification\unit\core\$($file.Name)")
}
Copy-Artifact (Join-Path $build "reports\lint-results-debug.xml") (Join-Path $destination "verification\lint-results-debug.xml")
$signature | Set-Content -LiteralPath (Join-Path $destination "verification\signature.txt") -Encoding UTF8
[ordered]@{
    application_id = $metadata.applicationId
    version_name = $Version; version_code = $profile.Code; apk_sha256 = $hash
    launcher_unit_tests = $unitTests; core_unit_tests = $coreTests
    runtime_1920x720_checks = $profile.Runtime; runtime_1920x1080_checks = $profile.Runtime
    responsive_1000x600_checks = 5
    lint_errors = 0; lint_warnings = $warnings; visual_qa = $visualStatus
    test_preview = ($visualStatus -ne "passed"); full_reference_fidelity_verified = $false
    debug_signed = $true; update_signature_matches_0_1_0 = $true; android_api_tested = @(28)
    vehicle_connected = $false; osn_compatibility_verified = $false
    real_saf_picker_verified = $false; embedded_map_implemented = $false
    local_wallpaper_decode_and_restore_verified = ($Version -eq "0.3.0")
    android9_immersive_recovery_verified = ($Version -eq "0.3.0")
    vehicle_controls_implemented = $false; instrument_output_implemented = $false
    normalized_screenshots_are_resampled = $true
} | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
Copy-Artifact (Join-Path $destination $apkName) (Join-Path $handoff $apkName)
Compress-Archive -LiteralPath $destination -DestinationPath $archive -CompressionLevel Optimal
Write-Output "APK: $(Join-Path $handoff $apkName)"
Write-Output "Package: $archive"
