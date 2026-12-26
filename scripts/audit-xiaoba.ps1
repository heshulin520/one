[CmdletBinding()]
param([switch]$SkipDecompile)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$ascii = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $ascii
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "ASCII junction must resolve to this workspace."
}
$python = "C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
$analysis = Join-Path $ascii "apk-analysis\xiaoba-v3-0-10-25"
$name = (Get-Date -Format "yyyyMMdd-HHmmss") + "-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
$out = Join-Path $analysis "comprehensive\$name"
New-Item -ItemType Directory -Path $out | Out-Null
$oldJava = $env:JAVA_HOME
$oldPath = $env:Path
function Invoke-AuditTool {
    param([string]$Exe, [string[]]$Arguments, [string]$Log, [switch]$AllowErrors, [switch]$Quiet)
    [ordered]@{ executable = $Exe; arguments = $Arguments } |
        ConvertTo-Json -Depth 3 | Set-Content -LiteralPath ($Log + ".command.json") -Encoding UTF8
    if ($Quiet) {
        & $Exe @Arguments 2>&1 | Tee-Object -FilePath $Log | Out-Null
    } else {
        & $Exe @Arguments 2>&1 | Tee-Object -FilePath $Log | Out-Host
    }
    $code = $LASTEXITCODE
    [ordered]@{ exit_code = $code } | ConvertTo-Json |
        Set-Content -LiteralPath ($Log + ".result.json") -Encoding UTF8
    if (!$AllowErrors -and $code -ne 0) { throw "Tool failed: $Log (exit=$code)" }
}
try {
    $env:JAVA_HOME = Join-Path $ascii ".toolchain\jdk-17.0.21+2"
    $env:Path = ($oldPath -split ";" | ForEach-Object { $_.Trim('"') }) -join ";"
    $indexer = Join-Path $ascii "scripts\audit-xiaoba.py"
    Invoke-AuditTool $python @($indexer, "--workspace", $ascii, "--out", $out) (Join-Path $out "index.log")
    if (!$SkipDecompile) {
        $normalized = Join-Path $analysis "theme-recovery\analysis-normalized.dex"
        $normalization = Get-Content -LiteralPath ($normalized -replace '\.dex$', '.normalization.json') -Raw |
            ConvertFrom-Json
        if ($normalization.input_sha256 -ne "1448a1e6fc7e975f402fb88696530635cfb2af202b5a074dfe771405c3b01fe9" -or
                (Get-FileHash -LiteralPath $normalized).Hash -ne $normalization.output_sha256) {
            throw "Existing normalized analysis copy failed provenance verification."
        }
        $dex1 = Join-Path $analysis "static-recovery\restored-classes.dex"
        $dex2 = Join-Path $analysis "static-recovery\restored-classes2.dex"
        $java = Join-Path $env:JAVA_HOME "bin\java.exe"
        $javac = Join-Path $env:JAVA_HOME "bin\javac.exe"
        $library = Join-Path $ascii ".toolchain\jadx-1.5.7\lib\jadx-1.5.7-all.jar"
        $classes = Join-Path $out "audit-classes"
        New-Item -ItemType Directory -Path $classes | Out-Null
        Invoke-AuditTool $javac @("--release", "17", "-encoding", "UTF-8", "-cp", $library,
            "-d", $classes, (Join-Path $ascii "scripts\decompiler-audit\JadxFallback.java"),
            (Join-Path $ascii "scripts\decompiler-audit\JadxStructured.java")) (Join-Path $out "compile.log")
        Invoke-AuditTool $java @("-Xmx1536m", "-Dfile.encoding=UTF-8", "-cp",
            ($classes + [IO.Path]::PathSeparator + $library), "audittools.JadxStructured",
            $normalized, $dex2, (Join-Path $out "structured")) (Join-Path $out "structured.log") -Quiet
        Invoke-AuditTool $python @($indexer, "--workspace", $ascii, "--out", $out, "--profiles-only") (Join-Path $out "structured-profiles.log")
        Invoke-AuditTool $python @($indexer, "--workspace", $ascii, "--out", $out, "--targets-only") (Join-Path $out "targets.log")
        Invoke-AuditTool $java @("-Xmx1536m", "-Dfile.encoding=UTF-8", "-cp",
            ($classes + [IO.Path]::PathSeparator + $library), "audittools.JadxFallback",
            $dex1, $dex2, (Join-Path $out "fallback-expanded-classes.txt"),
            (Join-Path $out "fallback")) (Join-Path $out "fallback.log")
        Invoke-AuditTool $python @($indexer, "--workspace", $ascii, "--out", $out, "--fallback-only") (Join-Path $out "profiles.log")
    }
    Invoke-AuditTool $python @($indexer, "--workspace", $ascii, "--out", $out, "--supplement-only") (Join-Path $out "supplement.log")
    Write-Host "Static audit complete: $out"
} finally {
    $env:JAVA_HOME = $oldJava
    $env:Path = $oldPath
}
