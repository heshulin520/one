#Requires -Version 5.1
<#
.SYNOPSIS
  探测车机 USB ADB 直连，连上后导出分区、内存、网络等只读证据。

.DESCRIPTION
  在"物理连接车机"的那台电脑上运行。脚本只做只读 adb shell 命令，
  不刷机、不改分区、不安装应用。导出的文本发回即可继续分析。

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\usb-adb-probe.ps1
#>
param(
    [string]$Adb = "C:\instrument-assistant-workspace\.toolchain\sdk\platform-tools\adb.exe",
    [int]$WaitSeconds = 30
)

$ErrorActionPreference = "Continue"

function Step([string]$text) {
    Write-Host ""
    Write-Host "== $text ==" -ForegroundColor Cyan
}

if (-not (Test-Path -LiteralPath $Adb)) {
    Write-Host "找不到 adb.exe：$Adb" -ForegroundColor Red
    Write-Host "用 -Adb 参数指定本机 adb 路径后重试。"
    exit 2
}

Step "重启 ADB server"
& $Adb kill-server 2>&1 | Out-Null
& $Adb start-server 2>&1 | ForEach-Object { Write-Host $_ }

Step "等待车机连接（最多 $WaitSeconds 秒）"
$deadline = (Get-Date).AddSeconds($WaitSeconds)
$dev = $null
$lastState = ""
while ((Get-Date) -lt $deadline) {
    $lines = & $Adb devices -l 2>$null
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+(device|unauthorized|recovery|sideload)\b') {
            $serial = $Matches[1]
            $state = $Matches[2]
            $lastState = $state
            if ($state -eq "device") { $dev = $serial; break 2 }
            Write-Host "  发现 $serial，状态 $state"
        }
    }
    Start-Sleep -Seconds 2
}

if (-not $dev) {
    Write-Host ""
    if ($lastState -eq "unauthorized") {
        Write-Host "车机已识别但 USB 调试未授权：在车机屏幕点「允许 USB 调试」。" -ForegroundColor Yellow
    } else {
        Write-Host "没有检测到 ADB 设备。按顺序排查：" -ForegroundColor Yellow
        Write-Host "  1. 车机开发者选项里是否已打开「USB 调试」"
        Write-Host "  2. 插的口是不是 device 模式口。车机 USB 多为 host 口（插 U 盘用），"
        Write-Host "     PC 也是 host，两头 host 连不上；要找工程/刷机用的从口"
        Write-Host "  3. 设备管理器里有没有 Android ADB Interface / QCOM HSUSB / Android Composite ADB Interface"
        Write-Host "  4. 换一根确定支持数据的 USB 线（很多线只能充电）"
        Write-Host "  5. 若始终没有从口，USB 直连此路不通，改走 QNX 内网通道"
    }
    exit 1
}

Write-Host "已连接：$dev" -ForegroundColor Green

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$outDir = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot "..\..\usb-adb-probe"))
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$outFile = Join-Path $outDir "usb-adb-$stamp.txt"
Set-Content -LiteralPath $outFile -Value "USB ADB probe $stamp / serial=$dev" -Encoding UTF8

function Probe([string]$label, [string[]]$adbArgs) {
    Add-Content -LiteralPath $outFile -Value "`n===== $label =====" -Encoding UTF8
    $result = & $Adb -s $dev @adbArgs 2>&1
    foreach ($row in $result) {
        Add-Content -LiteralPath $outFile -Value ([string]$row) -Encoding UTF8
    }
    $count = @($result).Count
    Write-Host ("  {0,-16} {1} 行" -f $label, $count)
}

Step "导出只读证据"
Probe "DEVICES"     @("devices", "-l")
Probe "BUILD_PROPS" @("shell", "getprop")
Probe "MEMINFO"     @("shell", "cat", "/proc/meminfo")
Probe "PARTITIONS"  @("shell", "cat", "/proc/partitions")
Probe "DF"          @("shell", "df", "-k")
Probe "MOUNTS"      @("shell", "cat", "/proc/mounts")
Probe "CMDLINE"     @("shell", "cat", "/proc/cmdline")
Probe "BY_NAME"     @("shell", "ls", "-l", "/dev/block/by-name")
Probe "IP_ADDR"     @("shell", "ip", "addr")
Probe "IP_ROUTE"    @("shell", "ip", "route")
Probe "SELINUX"     @("shell", "getenforce")
Probe "USB_STATE"   @("shell", "cat", "/sys/class/android_usb/android0/state")
Probe "DISPLAY"     @("shell", "dumpsys", "display")

Write-Host ""
Write-Host "完成。报告：$outFile" -ForegroundColor Green
Write-Host "把这个文件发回，就能确认 /proc/meminfo、真实分区表、QNX 内网 IP 和 USB 状态。"
