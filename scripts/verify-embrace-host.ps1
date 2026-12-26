param([switch]$CanvasTestsIncluded)
$ErrorActionPreference = "Stop"
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$alias = Join-Path ([IO.Path]::GetPathRoot($workspace)) "instrument-assistant-workspace"
if ([IO.Path]::GetFullPath($alias) -ne $workspace) {
    # On a Chinese-named workspace the ASCII junction is mandatory for aapt/Java paths.
    # When the workspace itself already is that ASCII root, no junction is required.
    $link = Get-Item -LiteralPath $alias -ErrorAction Stop
    if ($link.LinkType -ne "Junction" -or [IO.Path]::GetFullPath([string]$link.Target) -ne $workspace) {
        throw "Expected the existing ASCII workspace junction."
    }
}
$build = Join-Path $workspace "InstrumentAssistant\embrace-study\build"
$apk = Join-Path $build "outputs\apk\debug\embrace-study-debug.apk"
$toolchain = Join-Path $workspace ".toolchain"
$java = Join-Path $toolchain "jdk-17.0.21+2\bin\java.exe"
$signer = Join-Path $toolchain "sdk\build-tools\34.0.0\lib\apksigner.jar"
$aapt = Join-Path $toolchain "sdk\build-tools\34.0.0\aapt.exe"
& $java -jar $signer verify --verbose $apk
if ($LASTEXITCODE -ne 0) { throw "Study APK signature verification failed." }
$nativeApk = Join-Path $alias "InstrumentAssistant\embrace-study\build\outputs\apk\debug\embrace-study-debug.apk"
$permissions = & $aapt dump permissions $nativeApk
if ($LASTEXITCODE -ne 0) { throw "Study APK manifest inspection failed." }
$requested = @($permissions | Where-Object { $_ -match "uses-permission" })
$allowedPermissions = @("android.permission.SYSTEM_ALERT_WINDOW", "android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_SPECIAL_USE", "android.permission.SET_WALLPAPER", "android.permission.WRITE_SETTINGS", "android.permission.RECORD_AUDIO", "android.permission.MODIFY_AUDIO_SETTINGS", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.READ_MEDIA_AUDIO", "com.luna.player.permission.MEDIA_BROWSE", "android.permission.INTERNET")
if ($requested.Count -ne 11 -or @($requested | Where-Object {
        $name = ($_ -split "name='")[1] -split "'"
        $name[0] -notin $allowedPermissions
    }).Count -ne 0) {
    throw "Only overlay, foreground keep-alive, wallpaper write, upright-screen settings guard, output-mix audio visualizer, 汽水音乐 read-only browser permission and the read-only weather lookup (INTERNET, one HTTPS GET to wttr.in for the corner weather stamp) are allowed. The local test-player binding is permanently removed; songs come only from QQ音乐 / 网易云音乐 / 椒盐音乐 / 汽水音乐. Charging/EVCC stays removed for the gasoline vehicle."
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $entries = @($zip.Entries | ForEach-Object { $_.FullName })
    if ($entries | Where-Object { $_ -match "^lib/|\.so$|\.xbl$|\.jar$" }) {
        throw "Unexpected native/protected/archive payload in offline study APK."
    }
    foreach ($required in @("assets/demo-cover.jpg", "assets/ARTWORK-LICENSE.txt")) {
        if ($required -notin $entries) { throw "Missing licensed demo asset: $required" }
    }
    foreach ($entry in $zip.Entries | Where-Object { $_.FullName -match "^classes\d*\.dex$" }) {
        if ($entry.Length -gt 4MB) { throw "Unexpected study DEX size." }
        $stream = $entry.Open()
        $buffer = [IO.MemoryStream]::new()
        try {
            $stream.CopyTo($buffer)
            $strings = [Text.Encoding]::UTF8.GetString($buffer.ToArray())
            if ($strings.Contains("Lcom/xiaoba/") -or $strings.Contains("JniBridge")) {
                throw "Original business/loader reference found in study DEX."
            }
        } finally {
            $stream.Dispose()
            $buffer.Dispose()
        }
    }
} finally {
    $zip.Dispose()
}
$testCount = 0
$screenshots = @()
if ($CanvasTestsIncluded) {
    foreach ($class in @("StudyCanvasTest", "MediaStudyTest", "DualScreenTest", "ChineseUiTest", "TrafficLightTest", "NavigationCapsuleTest", "NetEaseStudyTest", "FuelConsumptionTest", "CarCompatibilityTest", "ParkedProjectionTest", "DataConnectionTest", "ProjectionPlacementTest", "VehicleSubscriptionTest", "JointEvidenceTest", "ParkedThemeTest", "NavigationProtocolTest", "VehicleReferenceTest", "NavigationWireTest", "NavigationBridgeTest", "ParkedReferenceSessionTest", "SceneRuleEngineTest", "SceneActivityTest", "UnifiedEntryTest", "ReferenceOptimizationTest", "ConnectionRecoveryTest", "VehicleRecoveryTest", "SessionAssessmentTest", "CarSignalProbeTest", "DeepVehicleProbeTest", "DimBinderProbeTest", "OneOsBindProbeTest", "OneOsHudModeBridgeTest", "RelaxedPolicyTest", "ParkedFitTest", "NavigationGuidanceTest", "NavigationHudRenderTest", "NavigationHudTest", "ReferenceTrafficArtTest", "MusicSpectrumTest", "AdjacentCoversTest", "CoverLightRayTest", "AssistantWallpaperTest", "VideoWallpaperTest", "WallpaperDrawableTest", "MediaHubTest", "MediaAutoTest", "VehicleWallpaperTest", "LightProbeTest", "ParkedEdgeGaugeTest", "LyricsToggleResilienceTest", "MediaPlayerCatalogTest", "SaltLyricCompatibilityTest", "LocalLyricsTest", "MetalGlassDrawableTest", "PilotLinkTest", "AlmanacTest", "WeatherBridgeTest", "StatusStampRenderTest")) {
        [xml]$tests = Get-Content -LiteralPath (Join-Path $build "test-results\testDebugUnitTest\TEST-dev.instrument.embracestudy.$class.xml")
        if ([int]$tests.testsuite.failures -ne 0 -or [int]$tests.testsuite.errors -ne 0 -or
                [int]$tests.testsuite.skipped -ne 0) {
            throw "All native Canvas/Activity/media tests must pass."
        }
        $testCount += [int]$tests.testsuite.tests
    }
    if ($testCount -ne 477) { throw "Expected 477 unified study regression checks." }
    foreach ($name in @("embrace-cover.png", "embrace-lyrics.png", "embrace-inset.png", "embrace-portrait.png", "parked-theme.png", "parked-fit-blue.png", "parked-fit-orange.png", "parked-fit-lyrics.png", "navigation-guide-theme.png", "cluster-junction-multi-directions.png", "music-spectrum-playing.png", "music-adjacent-covers.png", "music-cover-light-ray.png")) {
        $image = Join-Path $build "study-screenshots\$name"
        $screenshots += [ordered]@{
            file = $name
            sha256 = (Get-FileHash -LiteralPath $image -Algorithm SHA256).Hash.ToLowerInvariant()
        }
    }
}
$report = [ordered]@{
    application_id = "dev.instrument.embracestudy"
    standalone_study_apk_built = $true
    apk_sha256 = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    signature_verified = $true
    requested_permissions = $allowedPermissions
    native_payload_present = $false
    original_business_or_loader_reference_found = $false
    android_canvas_test_count = $testCount
    android_canvas_environment = $(if ($CanvasTestsIncluded) { "Robolectric 4.14.1 Native Graphics / API 28 / Windows JVM" } else { $null })
    android_canvas_executed_in_test_harness = [bool]$CanvasTestsIncluded
    emulator_or_device_apk_installed = $false
    original_apk_executed = $false
    vehicle_connected = $false
    vehicle_output_implemented = $false
    emulator_private_virtual_display_implemented = $true
    physical_display_selection_implemented = $true
    physical_display_selection_scope = "Explicit parked 15-second position card or 960/1440/1920 theme; origin layout is not verified vehicle alignment"
    full_width_origin_option_implemented = $true
    bounded_session_connection_recovery_implemented = $true
    connection_stage_trace_implemented = $true
    automatic_projection_restore = $false
    safe_previous_session_merge_implemented = $true
    analysis_completeness_checklist_implemented = $true
    bounded_session_archives_implemented = $true
    car_signal_dim_metadata_only = $true
    automatic_report_upload_enabled = $false
    integer_gear_and_ignition_events_implemented = $true
    public_virtual_fuel_subscription_implemented = $true
    stops_on_observed_motion_or_known_nonpark_gear = $true
    parked_theme_output_implemented = $true
    authorized_overlay_2038_option_implemented = $true
    hidden_oem_window_types_used = $false
    warning_coexistence_verified = $false
    standard_presentation_probe_implemented = $true
    pixel_projection_calibration_implemented = $true
    parked_public_sensor_subscription_implemented = $true
    joint_session_backup_implemented = $true
    oem_overlay_window_type_used = $false
    projection_probe_default_display_allowed = $false
    projection_probe_vehicle_numbers_displayed = $false
    full_theme_parity_verified = $false
    ui_language = "zh"
    traffic_countdown_preview_implemented = $true
    live_traffic_source_connected = $false
    navigation_capsule_preview_implemented = $true
    live_navigation_route_source_connected = $false
    fuel_consumption_display_implemented = $true
    live_fuel_source_connected = $false
    fuel_samples_persisted = $false
    own_application_compatibility_page_implemented = $true
    live_runtime_display_and_permission_inventory_implemented = $true
    parked_public_vehicle_sensor_probe_implemented = $true
    parked_navigation_broadcast_observation_implemented = $true
    navigation_sender_authenticated = $false
    vehicle_signal_units_or_freshness_verified = $false
    probe_readings_used_for_instrument = $false
    parked_reference_callbacks_to_theme_implemented = $true
    parked_reference_units_calibrated = $false
    exported_navigation_json_subscription_implemented = $true
    passive_30407_turn_and_segment_distance_implemented = $true
    merged_turn_light_card_implemented = $true
    saved_card_position_adjustment_implemented = $true
    navigation_guidance_physical_display_verified = $false
    navigation_guidance_local_expiry_ms = 5000
    junction_hud_hold_ms = 30000
    navigation_json_request_commands_sent = $false
    untrusted_broadcasts_used_for_theme = $false
    diagnostic_permissions_reused_as_assistant_permissions = $false
    display_roles_verified = $false
    fixed_inset_layout = $true
    playback_bar_all_center_modes = $true
    netease_public_browser_bridge_implemented = $true
    netease_transport_controls_sent = $false
    multi_player_media_bridge_implemented = $true
    multi_player_media_packages = @("QQ音乐 / 椒盐音乐 / 网易云（标准 MediaSession）")
    media_transport_controls_sent = $false
    media_access_requires_user_grant = $true
    media_session_read_scope = "title/artist/cover/lyrics/position only; no notification text, no account data"
    media_auto_detect = $true
    media_manual_connect_required = $false
    media_reconnect_triggers = @("notification access granted", "listener service bound", "screen resumed")
    media_retry_backoff_ms = @(4000, 15000, 45000, 120000)
    light_protocol_probe = "80189/80194 key-name shape only; no values, coordinates or road names"
    light_protocol_probe_records_values = $false
    light_external_sdk_integrated = $false
    light_probe_auto_verdict = $true
    light_probe_verdict_sends_requests = $false
    headunit_wallpaper_public_api_only = $true
    headunit_wallpaper_oem_transactions_invoked = 0
    headunit_wallpaper_scope = "system desktop background only; assistant backdrop unchanged"
    screenshots = $screenshots
}
$report | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $build "study-verification.json") -Encoding UTF8
Write-Host "Verified the offline study APK. Canvas harness results are not emulator or vehicle compatibility."
