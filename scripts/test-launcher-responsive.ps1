param(
    [string]$Serial = "emulator-5580",
    [string]$EvidenceDirectory = "design-evidence\launcher-v3\viewport-narrow"
)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$adb = Join-Path $workspace ".toolchain\sdk\platform-tools\adb.exe"
$evidence = [IO.Path]::GetFullPath($EvidenceDirectory)
$width = 1000
$height = 600
function Invoke-ResponsiveAdb {
    param([string[]]$Arguments)
    $output = & $adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $output" }
    return $output
}
function Read-LauncherLayout([string]$Name) {
    for ($attempt = 1; $attempt -le 3; $attempt++) {
        $dump = Invoke-ResponsiveAdb @("shell", "uiautomator", "dump", "/sdcard/xingjing-layout-check.xml")
        if ($dump -notmatch "ERROR") { break }
        "$Name attempt ${attempt}: $dump" | Add-Content -LiteralPath `
            (Join-Path $evidence "uiautomator-retries.txt") -Encoding UTF8
        if ($dump -notmatch "null root node" -or $attempt -eq 3) {
            throw "UI hierarchy did not become idle: $dump"
        }
        Start-Sleep -Seconds 1
    }
    $raw = (Invoke-ResponsiveAdb @("exec-out", "cat", "/sdcard/xingjing-layout-check.xml")) -join "`n"
    $raw | Set-Content -LiteralPath (Join-Path $evidence "$Name.xml") -Encoding UTF8
    return [xml]$raw
}
function Get-ControlBounds([xml]$Layout, [string]$Label) {
    $node = $Layout.SelectNodes("//node") | Where-Object {
        $_.'content-desc' -eq $Label -and $_.clickable -eq "true"
    } | Select-Object -First 1
    if (!$node) { throw "Missing clickable control: $Label" }
    $match = [regex]::Match($node.bounds, "\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
    if (!$match.Success) { throw "Invalid control bounds: $Label" }
    $bounds = @($match.Groups[1..4] | ForEach-Object { [int]$_.Value })
    if ($bounds[0] -lt 0 -or $bounds[1] -lt 0 -or $bounds[2] -gt $width -or
        $bounds[3] -gt $height -or $bounds[2] -le $bounds[0] -or $bounds[3] -le $bounds[1]) {
        throw "Control outside viewport: $Label $($node.bounds)"
    }
    if ($bounds[3] - $bounds[1] -lt 48) {
        throw "Dock control is vertically clipped: $Label $($node.bounds)"
    }
    $caption = $node.SelectSingleNode(".//node[@text='$Label']")
    if ($caption -and $caption.bounds -eq "[0,0][0,0]") {
        throw "Dock label is not visible: $Label"
    }
    return $bounds
}
function Tap-LauncherControl([xml]$Layout, [string]$Label) {
    $bounds = Get-ControlBounds $Layout $Label
    Invoke-ResponsiveAdb @("shell", "input", "tap",
        [string][int](($bounds[0] + $bounds[2]) / 2),
        [string][int](($bounds[1] + $bounds[3]) / 2)) | Out-Null
    Start-Sleep -Seconds 1
}
function Capture-ResponsiveScreen([string]$Name) {
    & (Join-Path $PSScriptRoot "capture-launcher-screen.ps1") -Serial $Serial `
        -OutputPath (Join-Path $evidence "$Name-raw.png")
}
if ($Serial -notmatch "^emulator-\d+$" -or
    ((Invoke-ResponsiveAdb @("shell", "getprop", "ro.kernel.qemu")) -join "").Trim() -ne "1") {
    throw "Responsive checks are restricted to a verified emulator."
}
if (((Invoke-ResponsiveAdb @("shell", "getprop", "ro.build.version.sdk")) -join "").Trim() -ne "28") {
    throw "Responsive launcher evidence targets Android 9 / API 28 only."
}
New-Item -ItemType Directory -Force -Path $evidence | Out-Null
$initial = (Invoke-ResponsiveAdb @("shell", "wm", "size")) -join "`n"
$override = [regex]::Match($initial, "Override size: (\d+x\d+)")
try {
    Invoke-ResponsiveAdb @("shell", "wm", "size", "${width}x${height}")
    Invoke-ResponsiveAdb @("shell", "am", "start", "-W", "-n", "dev.cockpit.launcher/.LauncherActivity")
    Start-Sleep -Seconds 3
    $startLayout = Read-LauncherLayout "start"
    Tap-LauncherControl $startLayout "桌面"
    $homeLayout = Read-LauncherLayout "home"
    Get-ControlBounds $homeLayout "编辑" | Out-Null
    Get-ControlBounds $homeLayout "设置" | Out-Null
    Capture-ResponsiveScreen "home"
    Tap-LauncherControl $homeLayout "应用"
    $appsLayout = Read-LauncherLayout "apps"
    if (!$appsLayout.SelectSingleNode('//node[@content-desc="搜索应用"]')) {
        throw "Search is not displayed in the app drawer."
    }
    Get-ControlBounds $appsLayout "桌面" | Out-Null
    Capture-ResponsiveScreen "apps"
    Tap-LauncherControl $appsLayout "桌面"
    $homeLayout = Read-LauncherLayout "home-return"
    $scroll = $homeLayout.SelectSingleNode('//node[@class="android.widget.ScrollView"]')
    if (!$scroll) { throw "Narrow home has no scroll container." }
    $match = [regex]::Match($scroll.bounds, "\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
    $x = [int](([int]$match.Groups[1].Value + [int]$match.Groups[3].Value) / 2)
    $top = [int]$match.Groups[2].Value + 25
    $bottom = [int]$match.Groups[4].Value - 25
    1..3 | ForEach-Object {
        Invoke-ResponsiveAdb @("shell", "input", "swipe", "$x", "$bottom", "$x", "$top", "400") | Out-Null
        Start-Sleep -Milliseconds 700
    }
    $lowerLayout = Read-LauncherLayout "home-lower"
    Get-ControlBounds $lowerLayout "编辑" | Out-Null
    Get-ControlBounds $lowerLayout "设置" | Out-Null
    if (!$lowerLayout.SelectSingleNode('//node[@text="常用应用"]')) {
        throw "Cannot reach the lower cards."
    }
    Capture-ResponsiveScreen "home-lower"
    [ordered]@{
        viewport = "${width}x${height}"
        density = (Invoke-ResponsiveAdb @("shell", "wm", "density")) -join "; "
        serial = $Serial
        checks = @("idle hierarchy dump", "edit/settings controls and labels fully visible", "apps page and search",
            "return home", "scroll lower cards with persistent Dock")
        screenshot_note = "Raw screencap uses the physical display; normalize letterboxing separately."
        apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $workspace `
            "InstrumentAssistant\car-launcher\build\outputs\apk\debug\car-launcher-debug.apk")).Hash.ToLowerInvariant()
        default_home_changed = $false
        result = "passed"
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $evidence "responsive-runtime.json") -Encoding UTF8
    Write-Output "5 narrow-layout checks passed."
} catch {
    [ordered]@{
        viewport = "${width}x${height}"
        serial = $Serial
        android_api = 28
        result = "failed"
        failure = $_.Exception.Message
        apk_sha256 = (Get-FileHash -LiteralPath (Join-Path $workspace `
            "InstrumentAssistant\car-launcher\build\outputs\apk\debug\car-launcher-debug.apk")).Hash.ToLowerInvariant()
        default_home_changed = $false
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $evidence "responsive-runtime.json") -Encoding UTF8
    try { Capture-ResponsiveScreen "failed" }
    catch { Write-Warning "Failure screenshot unavailable: $_" }
    throw
} finally {
    if ($override.Success) { Invoke-ResponsiveAdb @("shell", "wm", "size", $override.Groups[1].Value) }
    else { Invoke-ResponsiveAdb @("shell", "wm", "size", "reset") }
    Invoke-ResponsiveAdb @("shell", "wm", "size")
}
