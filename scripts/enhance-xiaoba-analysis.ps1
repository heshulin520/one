[CmdletBinding()]
param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$ascii = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $ascii
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "ASCII junction must resolve to this workspace."
}
$name = (Get-Date -Format "yyyyMMdd-HHmmss") + "-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
$out = Join-Path $ascii "apk-analysis\xiaoba-v3-0-10-25\enhanced\$name"
$python = "C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
$jdk = Join-Path $ascii ".toolchain\jdk-17.0.21+2"
$library = Join-Path $ascii ".toolchain\jadx-1.5.7\lib\jadx-1.5.7-all.jar"
$analysis = Join-Path $ascii "apk-analysis\xiaoba-v3-0-10-25"
$indexer = Join-Path $ascii "scripts\enhance-xiaoba-analysis.py"
& $python $indexer --workspace $ascii --out $out
if ($LASTEXITCODE -ne 0) { throw "Focused index failed; evidence retained at $out" }
$classes = Join-Path $out "tool-classes"
New-Item -ItemType Directory -Path $classes | Out-Null
& (Join-Path $jdk "bin\javac.exe") --release 17 -encoding UTF-8 -cp $library -d $classes `
    (Join-Path $ascii "scripts\decompiler-audit\JadxFocused.java")
if ($LASTEXITCODE -ne 0) { throw "Tool compilation failed" }
foreach ($mode in @("disassemble", "simple", "diagnostic")) {
    $arguments = @("-Xmx1536m", "-Dfile.encoding=UTF-8", "-cp",
        ($classes + [IO.Path]::PathSeparator + $library), "audittools.JadxFocused",
        (Join-Path $analysis "static-recovery\restored-classes.dex"),
        (Join-Path $analysis "theme-recovery\analysis-normalized.dex"),
        (Join-Path $out "classes.txt"), $mode, (Join-Path $out $mode))
    [ordered]@{ executable = (Join-Path $jdk "bin\java.exe"); arguments = $arguments } |
        ConvertTo-Json -Depth 3 | Set-Content -LiteralPath (Join-Path $out "$mode.command.json") -Encoding UTF8
    & (Join-Path $jdk "bin\java.exe") @arguments 2>&1 |
        Tee-Object -FilePath (Join-Path $out "$mode.log") | Out-Null
    $code = $LASTEXITCODE
    [ordered]@{ exit_code = $code } | ConvertTo-Json |
        Set-Content -LiteralPath (Join-Path $out "$mode.result.json") -Encoding UTF8
    if ($code -ne 0) { throw "Diagnostic mode $mode failed; evidence retained" }
}
& $python $indexer --workspace $ascii --out $out --compare-only
if ($LASTEXITCODE -ne 0) { throw "Independent verification failed" }
Write-Host "Focused static analysis complete: $out"
