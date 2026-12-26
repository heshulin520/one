param([string[]]$Tasks = @(":core:test", ":app:assembleDebug"))
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$buildWorkspace = $workspace
if ($workspace -match "[^\x00-\x7F]") {
    # The alias itself must be ASCII; placing it beside a Chinese parent path is not enough.
    $alias = Join-Path ([IO.Path]::GetPathRoot($workspace)) "instrument-assistant-workspace"
    if (Test-Path -LiteralPath $alias) {
        $link = Get-Item -LiteralPath $alias
        if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
            throw "ASCII build alias already exists and belongs to something else: $alias"
        }
    } else {
        New-Item -ItemType Junction -Path $alias -Value $workspace | Out-Null
    }
    $buildWorkspace = $alias
    Write-Host "Using an ASCII junction for Windows Java worker paths: $alias"
}
$toolchain = Join-Path $buildWorkspace ".toolchain"
$env:JAVA_HOME = Join-Path $toolchain "jdk-17.0.21+2"
$env:ANDROID_HOME = Join-Path $toolchain "sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $buildWorkspace ".gradle-home"
$gradle = Join-Path $toolchain "gradle-8.9\bin\gradle.bat"
if (!(Test-Path -LiteralPath $gradle) -or !(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    throw "Run scripts\setup-toolchain.ps1 first."
}
Push-Location (Join-Path $buildWorkspace "InstrumentAssistant")
try {
    $python = "C:/Users/90403/.workbuddy/binaries/python/versions/3.13.12/python.exe"
    if (-not (Test-Path -LiteralPath $python)) { $python = "python" }
    & $gradle --no-daemon --console=plain --project-dir (Join-Path $buildWorkspace "InstrumentAssistant") "-PstudyPython=$python" @Tasks
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed: $LASTEXITCODE" }
} finally {
    Pop-Location
}
