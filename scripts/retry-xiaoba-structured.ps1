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
if (!(Test-Path -LiteralPath (Join-Path $out "summary.json"))) { throw "Initial static index required." }
if (Test-Path -LiteralPath (Join-Path $out "structured")) { throw "Preserve existing structured output; start a new audit." }
$jdk = Join-Path $ascii ".toolchain\jdk-17.0.21+2"
$library = Join-Path $ascii ".toolchain\jadx-1.5.7\lib\jadx-1.5.7-all.jar"
$classes = Join-Path $out "audit-retry-classes"
New-Item -ItemType Directory -Path $classes | Out-Null
& (Join-Path $jdk "bin\javac.exe") --release 17 -encoding UTF-8 -cp $library -d $classes `
    (Join-Path $ascii "scripts\decompiler-audit\JadxStructured.java")
if ($LASTEXITCODE -ne 0) { throw "Static exporter compilation failed." }
$arguments = @("-Xmx1536m", "-Dfile.encoding=UTF-8", "-cp",
    ($classes + [IO.Path]::PathSeparator + $library), "audittools.JadxStructured",
    (Join-Path $analysis "theme-recovery\analysis-normalized.dex"),
    (Join-Path $analysis "static-recovery\restored-classes2.dex"), (Join-Path $out "structured"))
$arguments | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $out "structured-retry.command.json") -Encoding UTF8
& (Join-Path $jdk "bin\java.exe") @arguments 2>&1 |
    Tee-Object -FilePath (Join-Path $out "structured-retry.log") | Out-Host
$code = $LASTEXITCODE
@{ exit_code = $code } | ConvertTo-Json |
    Set-Content -LiteralPath (Join-Path $out "structured-retry.result.json") -Encoding UTF8
if ($code -ne 0) { throw "Structured export failed; partial files preserved." }
$python = "C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
& $python (Join-Path $ascii "scripts\audit-xiaoba.py") --workspace $ascii --out $out --profiles-only
if ($LASTEXITCODE -ne 0) { throw "Quality profiling failed." }
