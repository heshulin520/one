<#
.SYNOPSIS
    Pure-pixel judgement of the experiment captures: is there a picture on Display 2?

.DESCRIPTION
    Reads the PNGs that experiment.ps1 pulled and answers one question per stage without
    anyone looking at the cluster: did Display 2's framebuffer contain anything drawn, and
    does it match our UI or a reference frame.

    This deliberately stops at the framebuffer. Display 2 is a virtual display; a painted
    frame there proves our window was composited, and nothing more. The physical cluster is
    a separate question -- the classic_direct stage is the built-in control for exactly that,
    because on the vehicle it has a window yet the cluster keeps its own picture.

    Decode and measurement run in pngtool.py (standard library only) because this host
    blocks Add-Type, so PowerShell cannot touch pixels itself.

.PARAMETER Path
    An exp-* directory, a parent directory holding exp-* folders, a single PNG, or empty
    for the newest exp-* under the workspace root.

.PARAMETER Baseline
    Reference capture of the same resolution (a frame with no picture on it, or stock
    output). Enables "did the frame change at all".

.PARAMETER Fingerprint
    A fingerprint JSON previously written with -SaveFingerprint. Enables "is this our UI".

.PARAMETER SaveFingerprint
    Persist the chosen frame's features as the "our UI" fingerprint for later runs.

.EXAMPLE
    powershell -File scripts\judge-display.ps1

.EXAMPLE
    powershell -File scripts\judge-display.ps1 -Path exp-auto-20261212-193000 -SaveFingerprint

.EXAMPLE
    powershell -File scripts\judge-display.ps1 -Path .\exp-a\display2-3-dim_full.png
#>
param(
    [string]$Path = "",
    [string]$Baseline = "",
    [string]$Fingerprint = "",
    [switch]$SaveFingerprint,
    [double]$BlankStdMax = 1.5,
    [double]$PaintedStdMin = 3.0,
    [double]$EdgeMin = 0.002,
    [double]$BaselineChangedMin = 0.08,
    [double]$BaselineMeanDiffMin = 4.0,
    [int]$Step = 0,
    [string]$Out = "",
    [string]$Python = "",
    [switch]$Quiet
)

$ErrorActionPreference = "Stop"
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }
try { $OutputEncoding = [Text.Encoding]::UTF8 } catch { }

$root = Split-Path $PSScriptRoot -Parent
if (-not $root -or -not (Test-Path $root)) { $root = "C:\instrument-assistant-workspace" }
$pngtool = Join-Path $root "pngtool.py"
$stages = @("dim_light_cold", "dim_light_warm", "dim_full", "classic_direct")

if (-not (Test-Path $pngtool)) { Write-Output "RESULT=FAIL reason=pngtool_missing"; exit 1 }

# Python discovery matters more than it looks: the Store alias on this host resolves first and
# is not a working interpreter, so the first `python` on PATH is a trap. Probe real candidates.
function Resolve-Python([string]$explicit) {
    $cands = New-Object System.Collections.Generic.List[string]
    if ($explicit) { $cands.Add($explicit) }
    $bundled = Join-Path $env:USERPROFILE ".workbuddy\binaries\python\versions"
    if (Test-Path -LiteralPath $bundled) {
        $dirs = @(Get-ChildItem -LiteralPath $bundled -Directory -ErrorAction SilentlyContinue |
            Sort-Object -Property Name -Descending)
        foreach ($d in $dirs) {
            $exe = Join-Path $d.FullName "python.exe"
            if (Test-Path -LiteralPath $exe) { $cands.Add($exe) }
        }
    }
    foreach ($name in @("python3", "python", "py")) {
        $cmd = Get-Command $name -ErrorAction SilentlyContinue
        if ($cmd -and $cmd.Source -notmatch "WindowsApps") { $cands.Add($cmd.Source) }
    }
    foreach ($cand in $cands) {
        if (-not $cand) { continue }
        try {
            $probe = & $cand -c "import sys; print(sys.version_info[0])" 2>&1 | Out-String
            if ($LASTEXITCODE -eq 0 -and $probe.Trim() -match "^3") { return $cand }
        } catch { }
    }
    return ""
}

$py = Resolve-Python $Python
if (-not $py) {
    Write-Output "RESULT=FAIL reason=python_unavailable hint=用 -Python 指定解释器路径"
    exit 1
}

# ---------------------------------------------------------------- json helpers
# ConvertTo-Json collapses single-element arrays to scalars on PowerShell 5.1, which would
# make one-stage reports unreadable to anything downstream. This writer keeps shape.
function Json-Escape([string]$text) {
    if ($null -eq $text) { return "" }
    $s = $text.Replace('\', '\\').Replace('"', '\"')
    $s = $s.Replace("`r", '\r').Replace("`n", '\n').Replace("`t", '\t')
    return $s
}

function To-JsonText($value, [int]$depth = 0) {
    if ($null -eq $value) { return "null" }
    if ($value -is [bool]) { if ($value) { return "true" } else { return "false" } }
    if ($value -is [int] -or $value -is [long] -or $value -is [double] -or $value -is [single] -or $value -is [decimal]) {
        return [string]::Format([Globalization.CultureInfo]::InvariantCulture, "{0}", $value)
    }
    if ($value -is [string]) { return '"' + (Json-Escape $value) + '"' }
    if ($value -is [System.Collections.IDictionary]) {
        $parts = New-Object System.Collections.Generic.List[string]
        foreach ($key in $value.Keys) {
            $parts.Add('"' + (Json-Escape ([string]$key)) + '":' + (To-JsonText $value[$key] ($depth + 1)))
        }
        return "{" + ($parts -join ",") + "}"
    }
    # ConvertFrom-Json and [pscustomobject] are neither dictionaries nor enumerable, so they
    # would fall through to the string branch and serialize as one quoted blob.
    if ($value -is [System.Management.Automation.PSCustomObject]) {
        $parts = New-Object System.Collections.Generic.List[string]
        foreach ($prop in $value.PSObject.Properties) {
            $parts.Add('"' + (Json-Escape $prop.Name) + '":' + (To-JsonText $prop.Value ($depth + 1)))
        }
        return "{" + ($parts -join ",") + "}"
    }
    if ($value -is [System.Collections.IEnumerable]) {
        $parts = New-Object System.Collections.Generic.List[string]
        foreach ($item in $value) { $parts.Add((To-JsonText $item ($depth + 1))) }
        return "[" + ($parts -join ",") + "]"
    }
    return '"' + (Json-Escape ([string]$value)) + '"'
}

# ---------------------------------------------------------------- paths
function Resolve-ExperimentDir([string]$given, [string]$base) {
    if (-not $given) {
        $newest = Get-ChildItem -Path $base -Directory -Filter "exp-*" -ErrorAction SilentlyContinue |
            Sort-Object -Property LastWriteTime -Descending | Select-Object -First 1
        if ($newest) { return $newest.FullName }
        return ""
    }
    if (Test-Path -LiteralPath $given -PathType Leaf) { return (Split-Path -Parent (Resolve-Path -LiteralPath $given).Path) }
    if (Test-Path -LiteralPath $given -PathType Container) {
        $absolute = (Resolve-Path -LiteralPath $given).Path
        $ownPng = @(Get-ChildItem -Path $absolute -File -Filter "*.png" -ErrorAction SilentlyContinue)
        if ($ownPng.Count -gt 0) { return $absolute }
        $sub = Get-ChildItem -Path $absolute -Directory -Filter "exp-*" -ErrorAction SilentlyContinue |
            Sort-Object -Property LastWriteTime -Descending | Select-Object -First 1
        if ($sub) { return $sub.FullName }
        return $absolute
    }
    return ""
}

$single = $false
if ($Path -and (Test-Path -LiteralPath $Path -PathType Leaf) -and $Path -match '\.png$') { $single = $true }

$dir = Resolve-ExperimentDir $Path $root
if (-not $dir -or -not (Test-Path -LiteralPath $dir)) {
    Write-Output "RESULT=FAIL reason=no_experiment_dir hint=先跑 scripts\experiment.ps1，或用 -Path 指定 exp-* 目录"
    exit 1
}

# ---------------------------------------------------------------- frame discovery
# Host captures (display2-*.png) win over in-app ones (probe-*-display2.png): the app's own
# screencap is usually denied, and a denied probe still leaves a zero-byte file behind.
$frames = @{}
if ($single) {
    $frames["single"] = Get-Item -LiteralPath $Path
} else {
    $candidates = @(Get-ChildItem -Path $dir -Recurse -File -Filter "*.png" -ErrorAction SilentlyContinue |
        Where-Object { $_.Length -gt 1024 })
    foreach ($stage in $stages) {
        $hits = @($candidates | Where-Object { $_.Name -like "*$stage*" } |
            Sort-Object -Property Length -Descending)
        if ($hits.Count -gt 0) {
            $fromHost = @($hits | Where-Object { $_.Name -like "display2-*" })
            if ($fromHost.Count -gt 0) { $frames[$stage] = $fromHost[0] } else { $frames[$stage] = $hits[0] }
        }
    }
}

# ---------------------------------------------------------------- app-side report
$appStages = @{}
$expJsonPath = ""
$reports = @(Get-ChildItem -Path $dir -Recurse -File -Filter "experiment.json" -ErrorAction SilentlyContinue |
    Sort-Object -Property LastWriteTime -Descending)
if ($reports.Count -gt 0) { $expJsonPath = $reports[0].FullName }
$reportMeta = $null
if ($expJsonPath) {
    try {
        $reportMeta = Get-Content -LiteralPath $expJsonPath -Raw -Encoding UTF8 | ConvertFrom-Json
        foreach ($s in @($reportMeta.stages)) {
            if ($null -eq $s) { continue }
            $late = $s.late
            $showing = $null
            if ($late -and $late.window) {
                $showing = [bool]($late.window.presentation_showing -or $late.window.decor_shown -or $late.window.overlay_attached)
            }
            $dimStage = ""
            if ($late -and $late.dim) { $dimStage = [string]$late.dim.stage }
            $appStages[[string]$s.name] = [pscustomobject]@{
                showing = $showing
                dim_stage = $dimStage
                start_returned = $s.start_returned
            }
        }
    } catch {
        $reportMeta = $null
    }
}

# ---------------------------------------------------------------- measurement
function Invoke-JudgeJson([string]$imagePath, [int]$stepOverride) {
    $argv = @($pngtool, "judge", $imagePath)
    if ($stepOverride -gt 0) { $argv += [string]$stepOverride }
    $raw = & $py @argv 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) { return $null }
    try { return ($raw | ConvertFrom-Json) } catch { return $null }
}

function Invoke-DiffJson([string]$imageA, [string]$imageB, [int]$stepOverride) {
    $argv = @($pngtool, "diff", $imageA, $imageB)
    if ($stepOverride -gt 0) { $argv += [string]$stepOverride }
    $raw = & $py @argv 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) { return $null }
    try { return ($raw | ConvertFrom-Json) } catch { return $null }
}

function Get-FrameState($stats) {
    if ($null -eq $stats) { return "decode_failed" }
    $win = $stats.window
    if ($null -eq $win) { return "decode_failed" }
    # Luma deviation is the reliable signal, not colour count: our own UI is drawn from a
    # handful of flat colours, so a painted frame can quantise down to ~5 bins while an empty
    # framebuffer is exactly one bin with zero deviation (screencap PNG is lossless).
    if ($win.luma_std -le $BlankStdMax -and $win.colors -le 3) { return "blank" }
    if ($win.luma_std -ge $PaintedStdMin) { return "painted" }
    if ($win.colors -ge 12 -and $win.edge_ratio -ge $EdgeMin) { return "painted" }
    return "flat"
}

function Get-CrossValue([string]$state, $appShowing) {
    if ($null -eq $appShowing) { return "no_app_report" }
    $painted = ($state -eq "painted")
    if ($appShowing -and $painted) { return "rendered_on_display2" }
    if ($appShowing -and -not $painted) { return "window_without_pixels" }
    if (-not $appShowing -and $painted) { return "pixels_without_window" }
    return "absent"
}

function Compare-Fingerprint($stats, $print, [string]$state) {
    if ($null -eq $print -or $null -eq $stats) { return "unknown" }
    # A blank frame is never "ours", and absolute tolerances would happily match one: mean 0
    # sits within 14 of a dark UI's mean 13, and std 0 within 10 of its std 6. Gate on state
    # first, then compare with proportional tolerances.
    if ($state -eq "blank" -or $state -eq "missing" -or $state -eq "decode_failed") { return "no" }
    if ($state -ne "painted") { return "unknown" }
    $meanRef = [Math]::Max(1.0, [double]$print.window.mean_luma)
    $stdRef = [Math]::Max(1.0, [double]$print.window.luma_std)
    $edgeRef = [Math]::Max(0.0005, [double]$print.window.edge_ratio)
    $meanTol = [Math]::Max(5.0, 0.28 * $meanRef)
    $stdTol = [Math]::Max(3.0, 0.30 * $stdRef)
    $edgeTol = [Math]::Max(0.0015, 0.45 * $edgeRef)
    $stdHit = ([Math]::Abs($stats.window.luma_std - $print.window.luma_std) -le $stdTol)
    $meanHit = ([Math]::Abs($stats.window.mean_luma - $print.window.mean_luma) -le $meanTol)
    $edgeHit = ([Math]::Abs($stats.window.edge_ratio - $print.window.edge_ratio) -le $edgeTol)
    $hits = 0
    if ($stdHit) { $hits++ }
    if ($meanHit) { $hits++ }
    if ($edgeHit) { $hits++ }
    # Deviation is the shape signal: without it a flat wash of matching brightness passes.
    if ($stdHit -and $hits -ge 2) { return "yes" }
    if ($hits -eq 0) { return "no" }
    return "unknown"
}

$print = $null
$printSource = "none"
if ($Fingerprint -and (Test-Path -LiteralPath $Fingerprint)) {
    try {
        $print = Get-Content -LiteralPath $Fingerprint -Raw -Encoding UTF8 | ConvertFrom-Json
        $printSource = $Fingerprint
    } catch { $print = $null }
}

$baselinePath = ""
if ($Baseline -and (Test-Path -LiteralPath $Baseline)) { $baselinePath = (Resolve-Path -LiteralPath $Baseline).Path }

# ---------------------------------------------------------------- per-frame judgement
$order = @($stages)
if ($single) { $order = @("single") }

$results = New-Object System.Collections.Generic.List[object]
foreach ($name in $order) {
    $file = $frames[$name]
    $entry = @{
        stage = $name
        file = ""
        source = "none"
        size = ""
        frame_state = "missing"
        window_mean_luma = $null
        window_luma_std = $null
        window_edge_ratio = $null
        window_colors = $null
        topshare = $null
        changed_from_baseline = $null
        looks_like_ours = "unknown"
        app_window_showing = $null
        app_dim_stage = ""
        cross = "no_capture"
    }
    if ($file) {
        $entry.file = $file.Name
        if ($file.Name -like "display2-*") { $entry.source = "host" } else { $entry.source = "app_probe" }
        $stats = Invoke-JudgeJson $file.FullName $Step
        if ($stats) {
            $entry.size = ("{0}x{1}" -f $stats.width, $stats.height)
            $entry.frame_state = Get-FrameState $stats
            $entry.window_mean_luma = $stats.window.mean_luma
            $entry.window_luma_std = $stats.window.luma_std
            $entry.window_edge_ratio = $stats.window.edge_ratio
            $entry.window_colors = $stats.window.colors
            $entry.looks_like_ours = Compare-Fingerprint $stats $print $entry.frame_state
            if ($baselinePath) {
                $delta = Invoke-DiffJson $file.FullName $baselinePath $Step
                if ($delta -and $delta.comparable) {
                    # A strict per-pixel cut misses dark UI entirely: black to #080C14 is only a
                    # 12-point luma step, so a whole redrawn dark screen would look "unchanged".
                    $moved = ([double]$delta.mean_abs_luma_diff -ge $BaselineMeanDiffMin)
                    if (-not $moved) { $moved = ([double]$delta.changed_ratio -ge $BaselineChangedMin) }
                    $entry.changed_from_baseline = $moved
                }
            }
        }
    }
    $app = $null
    if ($appStages.ContainsKey($name)) { $app = $appStages[$name] }
    if ($app) {
        $entry.app_window_showing = $app.showing
        $entry.app_dim_stage = $app.dim_stage
    }
    $entry.cross = Get-CrossValue $entry.frame_state $entry.app_window_showing
    $results.Add([pscustomobject]$entry)
}

# ---------------------------------------------------------------- verdict
$byName = @{}
foreach ($r in $results) { $byName[$r.stage] = $r }

function State-Of([string]$name) {
    if ($byName.ContainsKey($name)) { return $byName[$name].frame_state }
    return "missing"
}
function Cross-Of([string]$name) {
    if ($byName.ContainsKey($name)) { return $byName[$name].cross }
    return "no_capture"
}

$coldState = State-Of "dim_light_cold"
$warmState = State-Of "dim_light_warm"
$fullState = State-Of "dim_full"
$classicState = State-Of "classic_direct"

$coldCross = Cross-Of "dim_light_cold"
$warmCross = Cross-Of "dim_light_warm"
$fullCross = Cross-Of "dim_full"
$classicCross = Cross-Of "classic_direct"

$coldRegression = $null
if ($coldState -ne "missing" -and $warmState -ne "missing") {
    $coldRegression = (($warmState -eq "painted") -and ($coldState -ne "painted"))
}

$allBlank = $true
$anyCapture = $false
foreach ($r in $results) {
    if ($r.frame_state -ne "missing") { $anyCapture = $true }
    if ($r.frame_state -ne "blank" -and $r.frame_state -ne "missing") { $allBlank = $false }
}

$verdictLines = New-Object System.Collections.Generic.List[string]
if (-not $anyCapture) {
    $verdictLines.Add("没有找到任何 Display 2 截图：先跑 scripts\experiment.ps1（宿主侧 screencap -d 2 才是可靠来源）。")
} elseif ($allBlank) {
    $verdictLines.Add("四组截图在窗口区全是黑/空。若 app 侧 window_showing 也为 false，是通道没起来；若 app 侧是 true，则更像 screencap -d 2 抓不到该虚拟屏，需用 probe-*-layers.txt 的图层存在性交叉，不能直接判通道失败。")
} else {
    if ($coldState -eq "painted" -and $warmState -eq "painted") {
        $verdictLines.Add("轻量 DIM 冷/热都在 Display 2 画出了画面，冷启动在像素层没有回归。")
    } elseif ($warmState -eq "painted" -and $coldState -ne "painted") {
        $verdictLines.Add("冷启动回归确认：热的有画面、冷启动没有。问题在首次 DIM 连接，不在通道本身。")
    } elseif ($coldState -eq "painted" -and $warmState -ne "painted") {
        $verdictLines.Add("冷启动有、热的没有：更像第二次起的 DIM 开关没复位，属于收尾问题（0.6.49 只还 presentation 开关）。")
    } elseif ($warmState -eq "flat" -or $coldState -eq "flat") {
        $verdictLines.Add("画面有亮度但几乎没有结构，可能是纯色遮罩或半透明底：需要看图确认，阈值不足以定性。")
    }
    if ($coldCross -eq "window_without_pixels" -or $warmCross -eq "window_without_pixels") {
        $verdictLines.Add("窗口在、Display 2 却没像素：DIM 只建了窗口没提交画面，问题在显示侧不在激活侧。")
    }
    if ($fullState -eq "painted") { $verdictLines.Add("完整 DIM 同样有画面，可作为轻量失败的退路。") }
}

if ($classicState -eq "painted") {
    $verdictLines.Add("经典直投在 Display 2 上也有画面 —— 结合实车物理仪表仍是原厂，这直接证明 Display 2 帧缓冲 ≠ 物理仪表：像素判定只能到这一步。")
} elseif ($classicState -eq "blank" -and ($coldState -eq "painted" -or $warmState -eq "painted")) {
    $verdictLines.Add("经典直投空屏、DIM 有画面：说明画面确实是 DIM 激活链带出来的，不是窗口自带的。")
}

$usedPrint = $printSource
$okOurs = @($results | Where-Object { $_.looks_like_ours -eq "yes" })
if ($okOurs.Count -gt 0 -and $printSource -ne "none") {
    $verdictLines.Add(("有 {0} 组与已存指纹一致，可直接认为是我们自己的 UI。" -f $okOurs.Count))
} elseif ($printSource -eq "none" -and $anyCapture -and -not $allBlank) {
    $verdictLines.Add("还没有指纹/基准图，本次只能判「有没有画面」，判不了「是不是我们的画面」：加 -SaveFingerprint 存一次即可闭环。")
}

# ---------------------------------------------------------------- summary payload
$summary = @{
    dim_light_cold = $coldCross
    dim_light_warm = $warmCross
    dim_full = $fullCross
    classic_direct = $classicCross
    cold_start_regression_on_pixels = $coldRegression
    display2_separate_from_physical_cluster = ($classicState -eq "painted")
    frames_measured = @($results | Where-Object { $_.frame_state -ne "missing" }).Count
    fingerprint_source = $usedPrint
    baseline = $baselinePath
    verdict_zh = $verdictLines.ToArray()
    physical_cluster_verified = $false
}

$report = @{
    schema_version = 1
    report_kind = "display2_frame_judgement"
    generated_at = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
    source_dir = $dir
    app_report = $expJsonPath
    app_version = $(if ($reportMeta) { [string]$reportMeta.version_name } else { "" })
    thresholds = @{
        blank_std_max = $BlankStdMax
        painted_std_min = $PaintedStdMin
        edge_min = $EdgeMin
        baseline_changed_min = $BaselineChangedMin
        baseline_mean_diff_min = $BaselineMeanDiffMin
        step = $Step
        calibration = "synthetic_only"
    }
    frames = $results.ToArray()
    summary = $summary
    physical_cluster_verified = $false
}

$outPath = $Out
if (-not $outPath) {
    if ($single) { $outPath = Join-Path (Split-Path -Parent $dir) "judge.json" } else { $outPath = Join-Path $dir "judge.json" }
}
$utf8 = New-Object System.Text.UTF8Encoding($false)
[IO.File]::WriteAllText($outPath, (To-JsonText $report), $utf8)

# ---------------------------------------------------------------- fingerprint out
if ($SaveFingerprint) {
    $chosen = $null
    foreach ($pref in @("dim_full", "dim_light_warm", "dim_light_cold", "single")) {
        if ($byName.ContainsKey($pref) -and $byName[$pref].frame_state -eq "painted" -and $byName[$pref].file) {
            $chosen = $frames[$pref]
            break
        }
    }
    if ($chosen) {
        $fpStats = Invoke-JudgeJson $chosen.FullName $Step
        if ($fpStats) {
            $fpPath = ""
            if ($Fingerprint) { $fpPath = $Fingerprint } else { $fpPath = Join-Path $root "fingerprints\display2-ours.json" }
            $fpDir = Split-Path -Parent $fpPath
            if (-not (Test-Path -LiteralPath $fpDir)) { New-Item -ItemType Directory -Path $fpDir -Force | Out-Null }
            $fpBody = @{
                schema_version = 1
                saved_at = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
                source_image = $chosen.FullName
                source_size = ("{0}x{1}" -f $fpStats.width, $fpStats.height)
                window = $fpStats.window
                whole = $fpStats.whole
                top_colors = $fpStats.top_colors
            }
            [IO.File]::WriteAllText($fpPath, (To-JsonText $fpBody), $utf8)
            if (-not $Quiet) { Write-Output "FINGERPRINT=$fpPath" }
        }
    } else {
        if (-not $Quiet) { Write-Output "FINGERPRINT=none reason=no_painted_frame" }
    }
}

# ---------------------------------------------------------------- console
if (-not $Quiet) {
    Write-Output ("DIR=" + $dir)
    if ($expJsonPath) {
        $ver = ""
        if ($reportMeta) { $ver = [string]$reportMeta.version_name }
        Write-Output ("APP_REPORT=" + (Split-Path -Leaf $expJsonPath) + " version=" + $ver)
    } else {
        Write-Output "APP_REPORT=missing"
    }
    Write-Output ("THRESHOLD blank_std<={0} painted_std>={1} edge>={2} calibration=synthetic_only" -f $BlankStdMax, $PaintedStdMin, $EdgeMin)
    Write-Output " "
    Write-Output ("{0,-16} {1,-14} {2,-26} {3,7} {4,7} {5,7} {6,7} {7,-6} {8}" -f `
        "STAGE", "STATE", "CROSS", "MEAN", "STD", "EDGE", "COLORS", "WINDOW", "OURS")
    foreach ($r in $results) {
        $meanText = if ($null -ne $r.window_mean_luma) { ("{0:F2}" -f $r.window_mean_luma) } else { "-" }
        $stdText = if ($null -ne $r.window_luma_std) { ("{0:F2}" -f $r.window_luma_std) } else { "-" }
        $edgeText = if ($null -ne $r.window_edge_ratio) { ("{0:F4}" -f $r.window_edge_ratio) } else { "-" }
        $colorText = if ($null -ne $r.window_colors) { [string]$r.window_colors } else { "-" }
        $winText = if ($null -ne $r.app_window_showing) { if ($r.app_window_showing) { "true" } else { "false" } } else { "-" }
        Write-Output ("{0,-16} {1,-14} {2,-26} {3,7} {4,7} {5,7} {6,7} {7,-6} {8}" -f `
            $r.stage, $r.frame_state, $r.cross, $meanText, $stdText, $edgeText, $colorText, $winText, $r.looks_like_ours)
    }
    Write-Output " "
    foreach ($line in $verdictLines) { Write-Output ("VERDICT " + $line) }
    Write-Output ("PHYSICAL_CLUSTER_VERIFIED=false note=Display2 帧缓冲不等于物理仪表，最后仍需一次目视")
    Write-Output ("JUDGE=" + $outPath)
}

Write-Output "RESULT=JUDGED"
