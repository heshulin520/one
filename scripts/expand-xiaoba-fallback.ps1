[CmdletBinding()]
param([Parameter(Mandatory = $true)][string]$RunName)
$ErrorActionPreference = "Stop"
if ($RunName -notmatch '^\d{8}-\d{6}-[a-f0-9]{8}$') { throw "Invalid dedicated audit run name." }
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$ascii = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $ascii
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "ASCII junction must resolve to this workspace."
}
$analysis = Join-Path $ascii "apk-analysis\xiaoba-v3-0-10-25"
$out = Join-Path $analysis "comprehensive\$RunName"
if (!(Test-Path -LiteralPath (Join-Path $out "structured-quality.json"))) { throw "Structured profiling required." }
$python = "C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
$indexer = Join-Path $ascii "scripts\audit-xiaoba.py"
& $python $indexer --workspace $ascii --out $out --targets-only
if ($LASTEXITCODE -ne 0) { throw "Fallback target expansion failed." }
$jdk = Join-Path $ascii ".toolchain\jdk-17.0.21+2"
$library = Join-Path $ascii ".toolchain\jadx-1.5.7\lib\jadx-1.5.7-all.jar"
$classes = Join-Path $out "audit-expanded-classes"
New-Item -ItemType Directory -Path $classes | Out-Null
& (Join-Path $jdk "bin\javac.exe") --release 17 -encoding UTF-8 -cp $library -d $classes `
    (Join-Path $ascii "scripts\decompiler-audit\JadxFallback.java")
if ($LASTEXITCODE -ne 0) { throw "Static fallback exporter compilation failed." }
$arguments = @("-Xmx1536m", "-Dfile.encoding=UTF-8", "-cp",
    ($classes + [IO.Path]::PathSeparator + $library), "audittools.JadxFallback",
    (Join-Path $analysis "static-recovery\restored-classes.dex"),
    (Join-Path $analysis "static-recovery\restored-classes2.dex"),
    (Join-Path $out "fallback-expanded-classes.txt"), (Join-Path $out "fallback-expanded"))
$arguments | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $out "fallback-expanded.command.json") -Encoding UTF8
& (Join-Path $jdk "bin\java.exe") @arguments 2>&1 |
    Tee-Object -FilePath (Join-Path $out "fallback-expanded.log") | Out-Host
$code = $LASTEXITCODE
@{ exit_code = $code } | ConvertTo-Json |
    Set-Content -LiteralPath (Join-Path $out "fallback-expanded.result.json") -Encoding UTF8
if ($code -ne 0) { throw "Fallback export failed; missing list and partial output preserved." }
& $python $indexer --workspace $ascii --out $out --fallback-only
if ($LASTEXITCODE -ne 0) { throw "Fallback profiling failed." }
