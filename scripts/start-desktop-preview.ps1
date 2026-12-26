param(
    [ValidateRange(1024, 65535)][int]$Port = 4173,
    [string]$NodePath
)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
if (!$NodePath) {
    $command = Get-Command node -ErrorAction SilentlyContinue
    if ($command) {
        $NodePath = $command.Source
    } else {
        $NodePath = Join-Path $env:USERPROFILE ".cache\codex-runtimes\codex-primary-runtime\dependencies\node\bin\node.exe"
    }
}
if (!(Test-Path -LiteralPath $NodePath -PathType Leaf)) {
    throw "Node.js was not found. Pass -NodePath with an existing Node.js 20+ executable."
}
$previousPort = $env:PREVIEW_PORT
try {
    $env:PREVIEW_PORT = "$Port"
    Write-Host "Desktop simulation only. Open http://127.0.0.1:$Port in your browser."
    Write-Host "No Android runtime, ADB or vehicle output. Keep this terminal running; Ctrl+C stops it."
    & $NodePath (Join-Path $workspace "desktop-preview\server.mjs")
    if ($LASTEXITCODE -ne 0) { throw "Preview server exited with code $LASTEXITCODE." }
} finally {
    $env:PREVIEW_PORT = $previousPort
}
