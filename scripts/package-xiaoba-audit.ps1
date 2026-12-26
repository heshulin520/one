[CmdletBinding()]
param([Parameter(Mandatory = $true)][string]$RunName)
$ErrorActionPreference = "Stop"
if ($RunName -notmatch '^\d{8}-\d{6}-[a-f0-9]{8}$') { throw "Invalid dedicated audit run name." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$out = Join-Path $workspace "apk-analysis\xiaoba-v3-0-10-25\comprehensive\$RunName"
$summary = Get-Content -LiteralPath (Join-Path $out "summary.json") -Raw | ConvertFrom-Json
if ($summary.target_executed -or $summary.full_feature_parity_verified) { throw "Unexpected audit claims." }
if (@($summary.source_quality | Where-Object { $_.profile -eq "structured" -and $_.files -gt 0 }).Count -ne 1) {
    throw "A real structured export and quality profile are required."
}
$missing = Join-Path $out "$($summary.fallback_output_directory)\missing-classes.txt"
if (@(Get-Content -LiteralPath $missing | Where-Object { $_.Trim() }).Count -ne 0) {
    throw "Requested fallback classes are missing."
}
$expected = [ordered]@{
    "xiaoba-launcher-v3.0-10-25.apk" = "098D0E34DF96BC0E8EEF5ED402698811CBCC4DCE60F860C54E3D323E10B9FFAB"
    "delivery\unified-0.6.7\仪表助手_0.6.7.apk" = "42FAEDC5055C2D7179292BDEDFF9D753AAC215E51876E40048AFC012DC528EA2"
}
$inputs = foreach ($entry in $expected.GetEnumerator()) {
    $actual = (Get-FileHash -LiteralPath (Join-Path $workspace $entry.Key)).Hash
    if ($actual -ne $entry.Value) { throw "Existing APK changed: $($entry.Key)" }
    [ordered]@{ path = $entry.Key; sha256 = $actual; unchanged = $true }
}
$python = "C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
$testLines = & $python (Join-Path $PSScriptRoot "test_xiaoba_audit.py") 2>&1
$code = $LASTEXITCODE
$testText = ($testLines | ForEach-Object { [string]$_ }) -join "`n"
$testText | Set-Content -LiteralPath (Join-Path $out "tool-tests.log") -Encoding UTF8
if ($code -ne 0 -or $testText -notmatch 'Ran (\d+) tests') { throw "Audit tool tests failed." }
$testCount = [int]$Matches[1]
$tools = foreach ($name in @("audit-xiaoba.py", "audit-xiaoba.ps1", "query-xiaoba-audit.py",
        "retry-xiaoba-structured.ps1", "expand-xiaoba-fallback.ps1", "package-xiaoba-audit.ps1",
        "test_xiaoba_audit.py", "verify-xiaoba-audit.py",
        "decompiler-audit\JadxFallback.java", "decompiler-audit\JadxStructured.java")) {
    $path = Join-Path $PSScriptRoot $name
    if ($path.EndsWith(".ps1")) {
        $tokens = $null
        $errors = $null
        [void][Management.Automation.Language.Parser]::ParseFile($path, [ref]$tokens, [ref]$errors)
        if ($errors.Count) { throw "PowerShell syntax check failed: $name" }
    }
    [ordered]@{ path = "scripts\$name"; sha256 = (Get-FileHash -LiteralPath $path).Hash }
}
$statistics = Get-Content -LiteralPath (Join-Path $out "structured\statistics.json") -Raw | ConvertFrom-Json
$verification = [ordered]@{
    run = $RunName
    tool_tests_passed = $true
    synthetic_tool_tests = $testCount
    powershell_syntax_checked = $true
    input_apks = @($inputs)
    tool_sources = @($tools)
    structured_method_errors = $statistics.errors
    structured_warnings = $statistics.warnings
    missing_fallback_classes = 0
    target_application_executed = $false
    vehicle_connected = $false
    apk_rebuilt = $false
    semantic_equivalence_verified = $false
}
$verification | ConvertTo-Json -Depth 8 |
    Set-Content -LiteralPath (Join-Path $out "verification.json") -Encoding UTF8
$files = [ordered]@{
    "summary.json" = "结果.json"
    "verification.json" = "验证.json"
    "features.json" = "功能.json"
    "features.csv" = "功能.csv"
    "interfaces.json" = "接口.json"
    "interfaces.csv" = "接口.csv"
    "manifest.json" = "清单.json"
    "settings.json" = "配置.json"
    "profiles.json" = "覆盖.json"
    "baseline-quality.json" = "旧源码.json"
    "structured-quality.json" = "新源码.json"
    "fallback-quality.json" = "指令稿.json"
    "dex-index.json" = "调用索引.json"
    "asset-dex-index.json" = "附属索引.json"
    "asset-source-quality.json" = "附属源码.json"
    "source-anchor-references.json" = "入口索引.json"
    "apk-inventory.json" = "包结构.json"
    "vehicle-metadata.json" = "实车对照.json"
    "tool-tests.log" = "工具测试.txt"
    "structured\statistics.json" = "反编译诊断.json"
}
$structuredResult = if (Test-Path -LiteralPath (Join-Path $out "structured-retry.result.json")) {
    "structured-retry.result.json"
} else { "structured.log.result.json" }
$fallbackResult = if (Test-Path -LiteralPath (Join-Path $out "fallback-expanded.result.json")) {
    "fallback-expanded.result.json"
} else { "fallback.log.result.json" }
$files[$structuredResult] = "结构结果.json"
$files[$fallbackResult] = "指令结果.json"
if ($structuredResult -eq "structured-retry.result.json") {
    $files["structured.log.result.json"] = "首次尝试.json"
}
foreach ($file in $files.Keys) {
    if (!(Test-Path -LiteralPath (Join-Path $out $file))) { throw "Missing audit output: $file" }
}
$deliveryRoot = Join-Path $workspace "delivery"
$name = "小八核对_" + $RunName.Substring(4, 4)
$delivery = [IO.Path]::GetFullPath((Join-Path $deliveryRoot $name))
$archive = [IO.Path]::GetFullPath((Join-Path $deliveryRoot ($name + ".zip")))
if (![string]::Equals((Split-Path $delivery -Parent), $deliveryRoot, [StringComparison]::OrdinalIgnoreCase)) {
    throw "Delivery must remain inside the intended workspace directory."
}
if ((Test-Path -LiteralPath $delivery) -or (Test-Path -LiteralPath $archive)) {
    throw "Preserve existing deliveries; choose a new dated package."
}
New-Item -ItemType Directory -Path $delivery | Out-Null
Copy-Item -LiteralPath (Join-Path $workspace "小八全面核对.md") -Destination (Join-Path $delivery "逐项核对.md")
foreach ($entry in $files.GetEnumerator()) {
    Copy-Item -LiteralPath (Join-Path $out $entry.Key) -Destination (Join-Path $delivery $entry.Value)
}
$manifest = foreach ($file in Get-ChildItem -LiteralPath $delivery -File) {
    [ordered]@{ name = $file.Name; bytes = $file.Length; sha256 = (Get-FileHash -LiteralPath $file.FullName).Hash }
}
@($manifest) | ConvertTo-Json -Depth 4 |
    Set-Content -LiteralPath (Join-Path $delivery "文件校验.json") -Encoding UTF8
Compress-Archive -LiteralPath $delivery -DestinationPath $archive -CompressionLevel Optimal
$packageCheck = & $python (Join-Path $PSScriptRoot "verify-xiaoba-audit.py") $archive
if ($LASTEXITCODE -ne 0) { throw "ZIP validation failed; preserve it for diagnosis." }
$packageCheck | Set-Content -LiteralPath (Join-Path $out "package-verification.json") -Encoding UTF8
Write-Host "Audit package: $archive"
Write-Host "Synthetic tool tests passed: $testCount"
