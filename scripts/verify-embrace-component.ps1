param()
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path (Split-Path $workspace -Parent) "instrument-assistant-workspace"
$link = Get-Item -LiteralPath $alias
if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
    throw "Expected the existing ASCII workspace junction."
}
$analysis = Join-Path $alias "apk-analysis\xiaoba-v3-0-10-25"
$component = Join-Path $analysis "theme-recovery\isolated-embrace"
$build = Join-Path $component "build"
$classes = Join-Path $build "classes"
$testClasses = Join-Path $build "test-classes"
$dex = Join-Path $build "dex"
$java = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\java.exe"
$javac = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\javac.exe"
$jar = Join-Path $alias ".toolchain\jdk-17.0.21+2\bin\jar.exe"
$android = Join-Path $alias ".toolchain\sdk\platforms\android-34\android.jar"
$d8Jar = Join-Path $alias ".toolchain\sdk\build-tools\34.0.0\lib\d8.jar"
$python = Join-Path $env:USERPROFILE ".cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe"
foreach ($path in @($classes, $testClasses, $dex)) {
    New-Item -ItemType Directory -Path $path -Force | Out-Null
}
# Every invocation compiles all current inputs; output directories are never recursively deleted.
$source = Join-Path $component "src\dev\instrument\recovered"
$production = @("EmbraceGeometry.java", "CoverPixels.java", "CoverPalette.java", "EmbracePainter.java") |
    ForEach-Object { Join-Path $source $_ }
& $python (Join-Path $alias "scripts\prepare-embrace-center.py") $analysis
if ($LASTEXITCODE -ne 0) { throw "Original center helper extraction failed." }
$production += Join-Path $build "generated\dev\instrument\recovered\EmbraceCenter.java"
& $javac --release 17 -encoding UTF-8 -cp $android -d $classes @production
if ($LASTEXITCODE -ne 0) { throw "Android API compilation failed." }
& $python (Join-Path $alias "scripts\prepare-embrace-reference.py") $analysis
if ($LASTEXITCODE -ne 0) { throw "Detached helper extraction failed." }
$tests = Join-Path $component "tests\dev\instrument\recovered\RecoveryChecks.java"
$reference = Join-Path $build "reference\dev\instrument\recovered\OriginalPixelHelper.java"
& $javac --release 17 -encoding UTF-8 -cp $classes -d $testClasses $tests $reference
if ($LASTEXITCODE -ne 0) { throw "Offline checks did not compile." }
& $java -cp "$classes;$testClasses" dev.instrument.recovered.RecoveryChecks
if ($LASTEXITCODE -ne 0) { throw "Offline checks failed." }
$jarPath = Join-Path $build "embrace-study-component.jar"
& $jar --create --file $jarPath -C $classes .
if ($LASTEXITCODE -ne 0) { throw "Study JAR packaging failed." }
& $java -cp $d8Jar com.android.tools.r8.D8 --min-api 28 --lib $android --output $dex $jarPath
if ($LASTEXITCODE -ne 0) { throw "Android DEX compilation failed." }
$report = [ordered]@{
    component = "EMBRACE drawing branch study"
    android_api = 34
    android_min_api = 28
    java_compilation_passed = $true
    dex_compilation_passed = $true
    offline_check_count = 12
    detached_original_pixel_fixture_count = 24
    android_canvas_executed = $false
    standalone_apk_built = $false
    original_apk_executed = $false
    original_native_loader_used = $false
    full_theme_restored = $false
    center_content_implemented = $true
    center_content_modes = @("cover", "plain_lrc")
    selected_original_center_helper_count = 8
    word_timed_karaoke_implemented = $false
    full_center_parity_verified = $false
    vehicle_connected = $false
    jar_sha256 = (Get-FileHash -LiteralPath $jarPath -Algorithm SHA256).Hash.ToLowerInvariant()
    dex_sha256 = (Get-FileHash -LiteralPath (Join-Path $dex "classes.dex") -Algorithm SHA256).Hash.ToLowerInvariant()
}
$report | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $build "verification.json") -Encoding UTF8
Write-Host "Compiled the isolated study component, not an installable assistant APK."
