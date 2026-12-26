param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $alias
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "Invalid ASCII workspace junction."
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$apk = Join-Path $build "outputs\apk\debug\embrace-study-debug.apk"
$hash = (Get-FileHash -LiteralPath $apk).Hash.ToLowerInvariant()
$hostFacts = Get-Content -LiteralPath (Join-Path $build "study-verification.json") -Raw | ConvertFrom-Json
if ($hostFacts.apk_sha256 -ne $hash -or $hostFacts.android_canvas_test_count -ne 251 -or
        !$hostFacts.passive_30407_turn_and_segment_distance_implemented) { throw "Host evidence mismatch." }
$tests = 0
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $build "test-results\testDebugUnitTest") -Filter "TEST-*.xml") {
    [xml]$result = Get-Content -LiteralPath $file.FullName -Raw
    if ([int]$result.testsuite.failures -or [int]$result.testsuite.errors -or [int]$result.testsuite.skipped) {
        throw "Failed host checks: $($file.Name)"
    }
    $tests += [int]$result.testsuite.tests
}
if ($tests -ne 251) { throw "Unexpected host count: $tests" }
$runtime = @(
    @{ Path = "scene-runtime\emulator-5584\verification.json"; Count = 17 },
    @{ Path = "reference-link-runtime\emulator-5584\verification.json"; Count = 17 },
    @{ Path = "parked-theme-runtime\emulator-5584\verification.json"; Count = 15 },
    @{ Path = "projection-runtime\emulator-5584\verification.json"; Count = 10 },
    @{ Path = "data-runtime\emulator-5584\verification.json"; Count = 16 },
    @{ Path = "compatibility-runtime\emulator-5584\verification.json"; Count = 4 },
    @{ Path = "navigation-guide-runtime\emulator-5584\verification.json"; Count = 18 }
)
$runtimeCount = 0
foreach ($check in $runtime) {
    $fact = Get-Content -LiteralPath (Join-Path $build $check.Path) -Raw | ConvertFrom-Json
    if ($fact.apk_sha256 -ne $hash -or $fact.android_api -ne 28 -or
            $fact.runtime_checks_passed -ne $check.Count -or $fact.vehicle_connected) {
        throw "Runtime evidence mismatch: $($check.Path)"
    }
    $runtimeCount += $check.Count
}
$java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\apksigner.jar"
function Certificate([string]$File) {
    $result = & $java -jar $signer verify --verbose --print-certs $File
    if ($LASTEXITCODE -ne 0 -or ($result -join "`n") -notmatch "Verified using v2 scheme.*true") {
        throw "API28 signature verification failed."
    }
    $cert = @($result | Where-Object { $_ -match "^Signer #1 certificate SHA-256 digest:" })
    if ($cert.Count -ne 1) { throw "Expected one signer." }
    return $cert[0]
}
if ((Certificate $apk) -ne (Certificate (Join-Path $workspace "delivery\joint-check-0.6.11-0.2.4\仪表助手_0.6.11.apk"))) {
    throw "Update signature mismatch."
}
$aapt = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\aapt.exe"
$badging = & $aapt dump badging (Join-Path $alias "InstrumentAssistant\embrace-study\build\outputs\apk\debug\embrace-study-debug.apk")
if ($LASTEXITCODE -ne 0 -or !$badging[0].Contains("versionCode='22' versionName='0.6.12-guide'") -or
        "sdkVersion:'28'" -notin $badging) { throw "APK version mismatch." }
$lint = Get-Content -LiteralPath (Join-Path $build "reports\lint-results-debug.txt") -Raw
if ($lint -notmatch "0 errors, (\d+) warnings") { throw "Lint evidence missing or has errors." }
$warnings = [int]$Matches[1]
$destination = Join-Path $workspace "delivery\navigation-guide-0.6.12"
$zipFile = Join-Path $workspace "delivery\仪表助手_0.6.12.zip"
function Copy-New([string]$Source, [string]$Name) {
    $target = Join-Path $destination $Name
    if (Test-Path -LiteralPath $target) { throw "Preserving existing artifact: $target" }
    Copy-Item -LiteralPath $Source -Destination $target
}
foreach ($name in @("测试说明.md", "调用核对.md")) {
    if (!(Test-Path -LiteralPath (Join-Path $destination $name))) { throw "Missing guide: $name" }
}
if (Test-Path -LiteralPath $zipFile) { throw "Preserving existing ZIP." }
Copy-New $apk "仪表助手_0.6.12.apk"
Copy-New (Join-Path $build "navigation-guide-runtime\emulator-5584\导航左转.png") "模拟左转.png"
Copy-New (Join-Path $build "navigation-guide-runtime\emulator-5584\导航右转歌词.png") "模拟右转歌词.png"
$facts = [ordered]@{
    application_id = "dev.instrument.embracestudy"
    version = "0.6.12-guide"
    version_code = 22
    apk_sha256 = $hash
    host_checks_passed = $tests
    android_api = 28
    android9_runtime_checks_passed = $runtimeCount
    lint_errors = 0
    lint_warnings = $warnings
    update_signature_matches_0_6_11 = $true
    home_projection_entry_implemented = $true
    auto_select_display_or_project = $false
    passive_navigation_30407_implemented = $true
    merged_turn_light_card_implemented = $true
    saved_adjustable_card_position_implemented = $true
    guide_expires_ms = 5000
    vehicle_connected_in_tests = $false
    physical_guide_or_warning_coexistence_verified = $false
    red_light_stable_real_world_feed_verified = $false
    diagnostic_0_2_4_changed = $false
    screenshots_are_synthetic = $true
    navigation_requests_sent = $false
}
$facts | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $destination "验证.json") -Encoding UTF8
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($destination, $zipFile)
$zip = [IO.Compression.ZipFile]::OpenRead($zipFile)
try {
    if ($zip.Entries.Count -ne 6) { throw "Unexpected ZIP entry count." }
    foreach ($entry in $zip.Entries) {
        if ($entry.Length -eq 0) { throw "Empty ZIP entry: $($entry.FullName)" }
        $stream = $entry.Open()
        try {
            if ($entry.FullName.EndsWith(".apk")) {
                $sha = [Security.Cryptography.SHA256]::Create()
                try {
                    $actual = [Convert]::ToHexString($sha.ComputeHash($stream)).ToLowerInvariant()
                    if ($actual -ne $hash) { throw "ZIP APK hash mismatch." }
                } finally { $sha.Dispose() }
            } elseif ($entry.FullName.EndsWith(".json")) {
                $reader = [IO.StreamReader]::new($stream)
                try { $null = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
            }
        } finally { $stream.Dispose() }
    }
} finally { $zip.Dispose() }
Write-Output "Verified delivery: $destination"
Write-Output "ZIP: $zipFile"
Write-Output "APK SHA256: $hash"
