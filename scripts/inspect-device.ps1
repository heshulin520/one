param([Parameter(Mandatory = $true)][string]$Serial)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
if (!(Test-Path -LiteralPath $adb)) { throw "Install the Adb toolchain component first." }
function Invoke-Adb {
    param([string[]]$Arguments)
    & $adb -s $Serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB failed. Use an authorized, parked test device." }
}
Write-Host "Read-only checks. No USB configuration, services, themes, or firmware will be changed."
Invoke-Adb -Arguments @("get-state")
foreach ($property in @("ro.product.manufacturer", "ro.product.model", "ro.build.version.release", "ro.build.version.sdk", "ro.build.display.id")) {
    Write-Host "$property :"
    Invoke-Adb -Arguments @("shell", "getprop", $property)
}
Invoke-Adb -Arguments @("shell", "wm", "size")
Invoke-Adb -Arguments @("shell", "dumpsys", "display")
Write-Host "Display IDs alone do not prove instrument access. Review output before sharing; it may contain device identifiers."
