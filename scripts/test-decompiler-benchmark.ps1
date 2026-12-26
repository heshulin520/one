[CmdletBinding()]
param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$toolWorkspace = $workspace
if ($workspace -match "[^\x00-\x7F]") {
    $toolWorkspace = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
    $link = Get-Item -LiteralPath $toolWorkspace
    if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
        throw "The ASCII build junction must resolve to this workspace."
    }
}
$tools = Join-Path $toolWorkspace ".toolchain"
$jdk = Join-Path $tools "jdk-17.0.21+2"
$java = Join-Path $jdk "bin\java.exe"
$javac = Join-Path $jdk "bin\javac.exe"
$jar = Join-Path $jdk "bin\jar.exe"
$jadx = Join-Path $tools "jadx-1.5.7\bin\jadx.bat"
$jadxLibrary = Join-Path $tools "jadx-1.5.7\lib\jadx-1.5.7-all.jar"
$dex2jar = Join-Path $tools "dex2jar-v2.4\dex-tools-v2.4\d2j-dex2jar.bat"
$cfr = Join-Path $tools "downloads\cfr-0.152.jar"
$d8 = Join-Path $tools "sdk\build-tools\34.0.0\lib\d8.jar"
$android = Join-Path $tools "sdk\platforms\android-34\android.jar"
foreach ($path in @($java, $javac, $jar, $jadx, $jadxLibrary, $dex2jar, $cfr, $d8, $android)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing bundled tool: $path" }
}
$fixture = Join-Path $toolWorkspace "scripts\decompiler-fixtures\ControlFlowFixture.java"
$driver = Join-Path $toolWorkspace "scripts\decompiler-fixtures\FixtureCheck.java"
$jadxExperiment = Join-Path $toolWorkspace "scripts\decompiler-fixtures\FixtureJadx.java"
$runName = (Get-Date -Format "yyyyMMdd-HHmmss") + "-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
$out = Join-Path $toolWorkspace "decompiler-evidence\$runName"
New-Item -ItemType Directory -Path $out | Out-Null
$snapshot = Join-Path $out "inputs"
New-Item -ItemType Directory -Path $snapshot | Out-Null
Copy-Item -LiteralPath @($fixture, $driver, $jadxExperiment, $PSCommandPath) -Destination $snapshot
$fixture = Join-Path $snapshot "ControlFlowFixture.java"
$driver = Join-Path $snapshot "FixtureCheck.java"
$jadxExperiment = Join-Path $snapshot "FixtureJadx.java"
$oldJava = $env:JAVA_HOME
$oldPath = $env:Path
$javaOptions = @("-Dfile.encoding=UTF-8", "-Duser.language=en", "-Duser.country=US")
$javacOptions = @("--release", "8", "-encoding", "UTF-8",
    "-J-Dfile.encoding=UTF-8", "-J-Duser.language=en", "-J-Duser.country=US")

function Invoke-BenchmarkTool {
    param([string]$Executable, [string[]]$Arguments, [string]$Log, [switch]$Required)
    [ordered]@{ executable = $Executable; arguments = $Arguments } |
        ConvertTo-Json -Depth 3 | Set-Content -LiteralPath ($Log + ".command.json") -Encoding UTF8
    $text = @(& $Executable @Arguments 2>&1 | ForEach-Object { "$_" })
    $code = $LASTEXITCODE
    Set-Content -LiteralPath $Log -Value ($text -join "`n") -Encoding UTF8
    if ($Required -and $code -ne 0) { throw "Tool failed ($code); see $Log" }
    return [pscustomobject]@{ exit_code = $code; text = $text -join "`n" }
}

function Get-MethodResults {
    param([string]$Text)
    foreach ($match in [regex]::Matches($Text,
        '(?m)^method=(\w+) result=(passed|failed) checks=(\d+) failures=(\d+)\r?$')) {
        [pscustomobject]@{
            method = $match.Groups[1].Value
            result = $match.Groups[2].Value
            checks = [int]$match.Groups[3].Value
            failures = [int]$match.Groups[4].Value
        }
    }
}

function Test-DecompiledFixture {
    param([string]$Name, [string]$Directory, [object]$Decompile, [object]$Conversion,
        [string]$InputKind = "dex")
    $source = Join-Path $Directory "sources\decompilefixtures\ControlFlowFixture.java"
    $classes = Join-Path $Directory "recompiled"
    New-Item -ItemType Directory -Path $classes | Out-Null
    $record = [ordered]@{
        profile = $Name
        input_kind = $InputKind
        decompiler_exit_code = $Decompile.exit_code
        conversion_exit_code = if ($Conversion) { $Conversion.exit_code } else { $null }
        source_present = Test-Path -LiteralPath $source -PathType Leaf
        unsupported_method_stubs = 0
        compile_exit_code = $null
        behavior_exit_code = $null
        behavior_matches_baseline = $false
        method_results = @()
        methods_verified = 0
        result = "failed"
    }
    if ($record.source_present) {
        $sourceText = Get-Content -LiteralPath $source -Raw
        $record.unsupported_method_stubs = [regex]::Matches($sourceText,
            'throw new UnsupportedOperationException\("Method not decompiled:').Count
        $compile = Invoke-BenchmarkTool -Executable $javac -Arguments ($javacOptions +
            @("-d", $classes, $source, $driver)) -Log (Join-Path $Directory "compile.log")
        $record.compile_exit_code = $compile.exit_code
        if ($compile.exit_code -eq 0) {
            # Only our synthetic fixture and unchanged test driver are executed.
            $behavior = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
                @("-cp", $classes, "decompilefixtures.FixtureCheck")) -Log (Join-Path $Directory "behavior.log")
            $record.behavior_exit_code = $behavior.exit_code
            $record.behavior_matches_baseline = $behavior.exit_code -eq 0 -and
                $behavior.text.Trim() -eq $baseline.text.Trim()
            $record.method_results = @(Get-MethodResults -Text $behavior.text)
            $record.methods_verified = @($record.method_results | Where-Object { $_.result -eq "passed" }).Count
        }
        $record.source_sha256 = (Get-FileHash -LiteralPath $source).Hash.ToLowerInvariant()
    }
    if ($record.decompiler_exit_code -eq 0 -and (!$Conversion -or $Conversion.exit_code -eq 0) -and
        $record.unsupported_method_stubs -eq 0 -and $record.behavior_matches_baseline) {
        $record.result = "passed"
    }
    Write-Output "$Name : $($record.result), $($record.methods_verified)/12 methods verified on tested inputs" | Out-Host
    return [pscustomobject]$record
}

try {
    $env:JAVA_HOME = $jdk
    $env:Path = ($oldPath -split ";" | ForEach-Object { $_.Trim('"') }) -join ";"
    $original = Join-Path $out "original"
    New-Item -ItemType Directory -Path $original | Out-Null
    Invoke-BenchmarkTool -Executable $javac -Arguments ($javacOptions +
        @("-g:none", "-d", $original, $fixture)) -Log (Join-Path $out "original-compile.log") -Required | Out-Null
    $fixtureJar = Join-Path $out "fixture.jar"
    Invoke-BenchmarkTool -Executable $jar -Arguments @("cf", $fixtureJar, "-C", $original, ".") `
        -Log (Join-Path $out "jar.log") -Required | Out-Null
    $driverClasses = Join-Path $out "driver-classes"
    New-Item -ItemType Directory -Path $driverClasses | Out-Null
    Invoke-BenchmarkTool -Executable $javac -Arguments ($javacOptions +
        @("-cp", $original, "-d", $driverClasses, $driver)) -Log (Join-Path $out "driver-compile.log") -Required | Out-Null
    $baseline = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
        @("-cp", ($original + [IO.Path]::PathSeparator + $driverClasses),
        "decompilefixtures.FixtureCheck")) -Log (Join-Path $out "baseline.log") -Required
    $count = [regex]::Match($baseline.text, "(?m)^(\d+) synthetic behavior checks passed\r?$").Groups[1].Value
    if (!$count) { throw "Unexpected baseline result." }
    $baselineMethods = @(Get-MethodResults -Text $baseline.text)
    if ($baselineMethods.Count -ne 12 -or @($baselineMethods | Where-Object { $_.result -ne "passed" }).Count) {
        throw "Baseline must verify all twelve synthetic methods."
    }
    $results = @()
    $directory = Join-Path $out "cfr-classfile-control"
    New-Item -ItemType Directory -Path $directory | Out-Null
    $decompile = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
        @("-jar", $cfr, $fixtureJar, "--outputdir", (Join-Path $directory "sources"), "--silent", "true")) `
        -Log (Join-Path $directory "decompile.log")
    $results += Test-DecompiledFixture -Name "cfr-classfile-control" -Directory $directory `
        -Decompile $decompile -InputKind "classfile-control"
    $dexDirectory = Join-Path $out "dex"
    New-Item -ItemType Directory -Path $dexDirectory | Out-Null
    Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
        @("-cp", $d8, "com.android.tools.r8.D8", "--min-api", "28", "--lib", $android,
        "--output", $dexDirectory, $fixtureJar)) `
        -Log (Join-Path $out "d8.log") -Required | Out-Null
    $dex = Join-Path $dexDirectory "classes.dex"
    foreach ($profile in @(
        @{ Name = "jadx-auto"; Options = @("--decompilation-mode", "auto", "--cfg", "--raw-cfg") },
        @{ Name = "jadx-restructure"; Options = @("--decompilation-mode", "restructure",
            "--no-inline-methods", "--no-inline-anonymous", "--no-finally") }
    )) {
        $directory = Join-Path $out $profile.Name
        New-Item -ItemType Directory -Path $directory | Out-Null
        $decompile = Invoke-BenchmarkTool -Executable $jadx -Arguments (@("--config", "none", "-j",
            "2", "--no-res", "-d", $directory) + $profile.Options + @($dex)) `
            -Log (Join-Path $directory "decompile.log")
        $results += Test-DecompiledFixture -Name $profile.Name -Directory $directory -Decompile $decompile
    }
    $directory = Join-Path $out "jadx-preserve-casts-experiment"
    $experimentClasses = Join-Path $directory "experiment-classes"
    New-Item -ItemType Directory -Path $experimentClasses | Out-Null
    Invoke-BenchmarkTool -Executable $javac -Arguments @("--release", "17", "-encoding", "UTF-8",
        "-J-Duser.language=en", "-J-Duser.country=US", "-cp", $jadxLibrary,
        "-d", $experimentClasses, $jadxExperiment) -Log (Join-Path $directory "experiment-compile.log") -Required | Out-Null
    $decompile = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
        @("-cp", ($experimentClasses + [IO.Path]::PathSeparator + $jadxLibrary),
        "decompilefixtures.FixtureJadx", $dex, $directory)) -Log (Join-Path $directory "decompile.log")
    $results += Test-DecompiledFixture -Name "jadx-preserve-casts-experiment" -Directory $directory `
        -Decompile $decompile
    $rejectedDirectory = Join-Path $directory "rejected-input"
    $rejectedInput = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
        @("-cp", ($experimentClasses + [IO.Path]::PathSeparator + $jadxLibrary),
        "decompilefixtures.FixtureJadx", $fixture, $rejectedDirectory)) -Log (Join-Path $directory "input-guard.log")
    $inputGuard = [ordered]@{
        rejected_unreviewed_input = $rejectedInput.exit_code -ne 0 -and
            $rejectedInput.text.Contains("only accepts the reviewed self-authored fixture") -and
            !(Test-Path -LiteralPath $rejectedDirectory)
        exit_code = $rejectedInput.exit_code
    }
    $directory = Join-Path $out "dex2jar-cfr"
    New-Item -ItemType Directory -Path $directory | Out-Null
    $converted = Join-Path $directory "fixture.jar"
    $conversion = Invoke-BenchmarkTool -Executable $dex2jar -Arguments @("-o", $converted, $dex) `
        -Log (Join-Path $directory "dex2jar.log")
    $conversionControl = $null
    if ($conversion.exit_code -eq 0) {
        # Keep the original fixture off this classpath so it cannot mask conversion errors.
        $convertedBehavior = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
            @("-cp", ($converted + [IO.Path]::PathSeparator + $driverClasses),
            "decompilefixtures.FixtureCheck")) -Log (Join-Path $directory "converted-bytecode-behavior.log")
        $conversionControl = [ordered]@{
            behavior_exit_code = $convertedBehavior.exit_code
            behavior_matches_baseline = $convertedBehavior.exit_code -eq 0 -and
                $convertedBehavior.text.Trim() -eq $baseline.text.Trim()
            method_results = @(Get-MethodResults -Text $convertedBehavior.text)
        }
        $decompile = Invoke-BenchmarkTool -Executable $java -Arguments ($javaOptions +
            @("-jar", $cfr, $converted, "--outputdir", (Join-Path $directory "sources"), "--silent", "true")) `
            -Log (Join-Path $directory "decompile.log")
        $results += Test-DecompiledFixture -Name "dex2jar-cfr" -Directory $directory `
            -Decompile $decompile -Conversion $conversion
    } else {
        $results += [pscustomobject]@{ profile = "dex2jar-cfr"; input_kind = "dex"; result = "failed";
            conversion_exit_code = $conversion.exit_code; behavior_matches_baseline = $false }
    }
    [ordered]@{
        scope = "Self-authored synthetic fixtures only; no third-party APK or licensing code."
        fixture_sha256 = (Get-FileHash -LiteralPath $fixture).Hash.ToLowerInvariant()
        driver_sha256 = (Get-FileHash -LiteralPath $driver).Hash.ToLowerInvariant()
        experiment_sha256 = (Get-FileHash -LiteralPath $jadxExperiment).Hash.ToLowerInvariant()
        runner_sha256 = (Get-FileHash -LiteralPath (Join-Path $snapshot "test-decompiler-benchmark.ps1")).Hash.ToLowerInvariant()
        dex_sha256 = (Get-FileHash -LiteralPath $dex).Hash.ToLowerInvariant()
        tool_hashes = @(foreach ($path in @($java, $javac, $cfr, $d8,
            $jadxLibrary)) {
            [ordered]@{ file = [IO.Path]::GetFileName($path);
                sha256 = (Get-FileHash -LiteralPath $path).Hash.ToLowerInvariant() }
        })
        input_debug_info = $false
        min_dex_api = 28
        behavior_checks_per_profile = [int]$count
        baseline_methods = $baselineMethods
        experiment_input_guard = $inputGuard
        dex2jar_bytecode_control = $conversionControl
        profiles = $results
        passed_profiles = @($results | Where-Object { $_.result -eq "passed" }).Count
        passed_dex_profiles = @($results | Where-Object { $_.input_kind -eq "dex" -and $_.result -eq "passed" }).Count
        coverage_note = "Passing finite inputs is not a proof of full semantic equivalence or Android UI fidelity."
    } | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $out "benchmark.json") -Encoding UTF8
    Write-Output "$count expected behavior checks for each runnable profile."
    Write-Output ("Report: " + (Join-Path $workspace "decompiler-evidence\$runName\benchmark.json"))
    if (!$inputGuard.rejected_unreviewed_input) {
        throw "The fixture-only experiment input guard failed; see $out"
    }
    if (@($results | Where-Object { $_.result -ne "passed" }).Count) {
        throw "Some profiles failed; evidence is preserved in $out"
    }
} finally {
    $env:JAVA_HOME = $oldJava
    $env:Path = $oldPath
}
