param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $alias
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "Invalid build junction."
}
$study = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$diagnostic = Join-Path $workspace "InstrumentAssistant\vehicle-diagnostics\build"
$assistantApk = Join-Path $study "outputs\apk\debug\embrace-study-debug.apk"
$diagnosticApk = Join-Path $diagnostic "outputs\apk\debug\vehicle-diagnostics-debug.apk"
$assistantHash = (Get-FileHash -LiteralPath $assistantApk).Hash.ToLowerInvariant()
$diagnosticHash = (Get-FileHash -LiteralPath $diagnosticApk).Hash.ToLowerInvariant()
function Check-Tests([string]$Build, [int]$Expected) {
    $count = 0
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $Build "test-results\testDebugUnitTest") -Filter "TEST-*.xml") {
        [xml]$result = Get-Content -LiteralPath $file.FullName -Raw
        if ([int]$result.testsuite.failures -or [int]$result.testsuite.errors -or [int]$result.testsuite.skipped) {
            throw "Failed host tests: $($file.Name)"
        }
        $count += [int]$result.testsuite.tests
    }
    if ($count -ne $Expected) { throw "Expected $Expected host checks, got $count." }
}
Check-Tests $study 225
Check-Tests $diagnostic 56
$hostFacts = Get-Content -LiteralPath (Join-Path $study "study-verification.json") -Raw | ConvertFrom-Json
if ($hostFacts.apk_sha256 -ne $assistantHash -or $hostFacts.android_canvas_test_count -ne 225 -or
        !$hostFacts.safe_previous_session_merge_implemented -or $hostFacts.automatic_report_upload_enabled) {
    throw "Final assistant host evidence mismatch."
}
$checks = @(
    @{ Build = $study; Path = "scene-runtime\emulator-5584\verification.json"; Count = 17; Hash = $assistantHash },
    @{ Build = $study; Path = "reference-link-runtime\emulator-5584\verification.json"; Count = 17; Hash = $assistantHash },
    @{ Build = $study; Path = "parked-theme-runtime\emulator-5584\verification.json"; Count = 15; Hash = $assistantHash },
    @{ Build = $study; Path = "projection-runtime\emulator-5584\verification.json"; Count = 10; Hash = $assistantHash },
    @{ Build = $study; Path = "data-runtime\emulator-5584\verification.json"; Count = 16; Hash = $assistantHash },
    @{ Build = $study; Path = "compatibility-runtime\emulator-5584\verification.json"; Count = 4; Hash = $assistantHash },
    @{ Build = $diagnostic; Path = "diagnostic-runtime-emulator-5584.json"; Count = 8; Hash = $diagnosticHash },
    @{ Build = $diagnostic; Path = "diagnostic-runtime-emulator-5584-saf.json"; Count = 1; Hash = $diagnosticHash }
)
foreach ($check in $checks) {
    $facts = Get-Content -LiteralPath (Join-Path $check.Build $check.Path) -Raw | ConvertFrom-Json
    if ($facts.android_api -ne 28 -or $facts.runtime_checks_passed -ne $check.Count -or
            $facts.apk_sha256 -ne $check.Hash -or $facts.vehicle_connected) {
        throw "Final Android9 runtime evidence mismatch: $($check.Path)"
    }
}
$data = Get-Content -LiteralPath (Join-Path $study "data-runtime\emulator-5584\verification.json") -Raw | ConvertFrom-Json
if (!$data.analysis_checklist_verified -or !$data.reopened_page_safe_merge_verified -or
        !$data.session_archive_verified -or $data.automatic_projection_restore) { throw "Incomplete data verification." }
$java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
$aapt = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\aapt.exe"
function Certificate([string]$Path) {
    $result = & $java -jar $signer verify --verbose --print-certs $Path
    if ($LASTEXITCODE -ne 0 -or ($result -join "`n") -notmatch "Verified using v2 scheme.*true") {
        throw "API28 signature verification failed."
    }
    $cert = @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })
    if ($cert.Count -ne 1) { throw "Expected exactly one signer." }
    return $cert[0]
}
$previousAssistant = Join-Path $workspace "delivery\unified-0.6.9\仪表助手_0.6.9.apk"
$previousDiagnostic = Join-Path $workspace "delivery\joint-check-0.6.6-0.2.3\检查助手_0.2.3.apk"
if ((Certificate $assistantApk) -ne (Certificate $previousAssistant) -or
        (Certificate $diagnosticApk) -ne (Certificate $previousDiagnostic)) { throw "Update signature mismatch." }
$legacy = & $java -jar $signer verify --verbose --min-sdk-version 23 --max-sdk-version 23 $diagnosticApk
if ($LASTEXITCODE -ne 0 -or ($legacy -join "`n") -notmatch "Verified using v1 scheme.*true") {
    throw "Diagnostic V1 compatibility signature invalid."
}
foreach ($entry in @(
    @{ File = "embrace-study\build\outputs\apk\debug\embrace-study-debug.apk"; Package = "dev.instrument.embracestudy"; Code = 21; Version = "0.6.11-fit"; Target = 34 },
    @{ File = "vehicle-diagnostics\build\outputs\apk\debug\vehicle-diagnostics-debug.apk"; Package = "dev.instrument.diagnostics"; Code = 7; Version = "0.2.4-evidence"; Target = 28 }
)) {
    $apk = Join-Path $alias "InstrumentAssistant\$($entry.File)"
    $metadata = & $aapt dump badging $apk
    $needle = "name='$($entry.Package)' versionCode='$($entry.Code)' versionName='$($entry.Version)'"
    if ($LASTEXITCODE -ne 0 -or !($metadata[0].Contains($needle)) -or
            "sdkVersion:'28'" -notin $metadata -or "targetSdkVersion:'$($entry.Target)'" -notin $metadata) {
        throw "Package version or target mismatch."
    }
}
$permissions = & $aapt dump permissions (Join-Path $alias "InstrumentAssistant\vehicle-diagnostics\build\outputs\apk\debug\vehicle-diagnostics-debug.apk")
if ($LASTEXITCODE -ne 0 -or @($permissions | Where-Object { $_ -match "uses-permission" }).Count) {
    throw "Diagnostic must request zero permissions."
}
$lint = @{}
foreach ($entry in @{ assistant = $study; diagnostic = $diagnostic }.GetEnumerator()) {
    $text = Get-Content -LiteralPath (Join-Path $entry.Value "reports\lint-results-debug.txt") -Raw
    if ($text -match "0 errors, (\d+) warnings") { $lint[$entry.Key] = [int]$Matches[1] }
    elseif ($text -match "No issues found") { $lint[$entry.Key] = 0 }
    else { throw "Lint verification missing or has errors." }
}
$destination = Join-Path $workspace "delivery\joint-check-0.6.11-0.2.4"
if (!(Test-Path -LiteralPath (Join-Path $destination "测试说明.md"))) { throw "Missing concentrated test guide." }
function Copy-New([string]$Source, [string]$Target) {
    if (Test-Path -LiteralPath $Target) { throw "Preserving existing artifact: $Target" }
    Copy-Item -LiteralPath $Source -Destination $Target
    if ((Get-FileHash -LiteralPath $Source).Hash -ne (Get-FileHash -LiteralPath $Target).Hash) { throw "Copy mismatch." }
}
Copy-New $assistantApk (Join-Path $destination "仪表助手_0.6.11.apk")
Copy-New $diagnosticApk (Join-Path $destination "检查助手_0.2.4.apk")
$verification = Join-Path $destination "verification"
New-Item -ItemType Directory -Path $verification | Out-Null
Copy-New (Join-Path $study "study-verification.json") (Join-Path $verification "assistant-host.json")
foreach ($check in $checks) {
    Copy-New (Join-Path $check.Build $check.Path) (Join-Path $verification ($check.Path -replace '[\\/]','-'))
}
foreach ($build in @($study, $diagnostic)) {
    Copy-New (Join-Path $build "reports\lint-results-debug.txt") (Join-Path $verification "$(Split-Path (Split-Path $build -Parent) -Leaf)-lint.txt")
}
$screenshots = Join-Path $destination "模拟截图"
New-Item -ItemType Directory -Path $screenshots | Out-Null
foreach ($name in @("theme-fit-orange.png", "theme-fit-blue.png", "theme-fit-lyrics.png", "theme-fit-missing.png")) {
    Copy-New (Join-Path $study "parked-theme-runtime\emulator-5584\$name") (Join-Path $screenshots $name)
}
Copy-New (Join-Path $study "study-screenshots\parked-fit-artwork.png") (Join-Path $screenshots "素材虚化.png")
$facts = [ordered]@{
    assistant_version = "0.6.11-fit"; assistant_version_code = 21
    diagnostic_version = "0.2.4-evidence"; diagnostic_version_code = 7
    assistant_apk_sha256 = $assistantHash; diagnostic_apk_sha256 = $diagnosticHash
    assistant_host_tests = 225; diagnostic_host_tests = 56
    assistant_api28_runtime_checks = 79; diagnostic_api28_runtime_checks = 9
    fitted_content_scale = 0.78; fitted_content_top_px_at_1920x720 = 108
    soft_artwork_blur_and_color_switch_tested = $true
    exact_case_insensitive_active_support_implemented = $true
    lint_errors = 0; lint_warnings = $lint
    signatures_match_previous = $true; android_api_tested = @(28)
    analysis_checklist_implemented = $true; safe_previous_session_merge_implemented = $true
    bounded_session_archives_implemented = $true; automatic_report_upload = $false
    car_signal_dim_public_metadata_only = $true; car_signal_live_fallback_implemented = $false
    dim_mode_writes_attempted = $false; light_sdk_initialized = $false
    physical_instrument_alignment_verified = $false; oem_warning_coexistence_verified = $false
    real_vehicle_speed_rpm_verified = $false; real_traffic_light_source_verified = $false
}
$facts | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $destination "verification.json") -Encoding UTF8
$archive = Join-Path $workspace "delivery\联合测试_仪表0.6.11_检查0.2.4.zip"
if (Test-Path -LiteralPath $archive) { throw "Preserving existing archive." }
Compress-Archive -LiteralPath $destination -DestinationPath $archive
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($archive)
try {
    foreach ($entry in $zip.Entries | Where-Object { $_.Name }) {
        if ($entry.Length -eq 0) { throw "Empty ZIP artifact: $($entry.FullName)" }
        if ($entry.Name -like "*.json") {
            $reader = [IO.StreamReader]::new($entry.Open())
            try { $null = $reader.ReadToEnd() | ConvertFrom-Json }
            finally { $reader.Dispose() }
        }
    }
    foreach ($entry in $zip.Entries | Where-Object { $_.Name -like "*.apk" }) {
        $stream = $entry.Open()
        $sha = [Security.Cryptography.SHA256]::Create()
        try { $hash = [Convert]::ToHexString($sha.ComputeHash($stream)).ToLowerInvariant() }
        finally { $stream.Dispose(); $sha.Dispose() }
        $expected = if ($entry.Name -eq "仪表助手_0.6.11.apk") { $assistantHash } else { $diagnosticHash }
        if ($entry.Length -eq 0 -or $hash -ne $expected) { throw "ZIP APK readback mismatch." }
    }
} finally { $zip.Dispose() }
Write-Output "Verified Android9 concentrated check package: $archive"
