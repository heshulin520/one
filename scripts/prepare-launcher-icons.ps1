$ErrorActionPreference = "Stop"
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
$drawable = Join-Path $root "InstrumentAssistant\car-launcher\src\main\res\drawable"
$assets = Join-Path $root "InstrumentAssistant\car-launcher\src\main\assets"
New-Item -ItemType Directory -Force -Path $drawable, $assets | Out-Null
$icons = @(
    "action/home", "maps/directions_car", "maps/map", "image/music_note",
    "navigation/apps", "action/settings", "device/wallpaper", "image/edit",
    "image/brightness_4", "av/skip_previous", "av/play_arrow", "av/pause",
    "av/skip_next", "action/visibility", "action/visibility_off", "av/volume_up",
    "editor/drag_handle"
)
foreach ($icon in $icons) {
    $name = ($icon -split "/")[1]
    $file = "outline_${name}_24.xml"
    $url = "https://raw.githubusercontent.com/google/material-design-icons/master/android/$icon/materialiconsoutlined/black/res/drawable/$file"
    $target = Join-Path $drawable $file
    if (!(Test-Path -LiteralPath $target)) {
        Write-Output "Downloading $icon"
        Invoke-WebRequest -Uri $url -OutFile $target
    }
    # This launcher uses the framework theme rather than AppCompat.
    $xml = [IO.File]::ReadAllText($target)
    $normalized = $xml.Replace("?attr/colorControlNormal", "?android:attr/colorControlNormal")
    if ($normalized -ne $xml) {
        [IO.File]::WriteAllText($target, $normalized, [Text.UTF8Encoding]::new($false))
    }
}
Invoke-WebRequest -Uri "https://raw.githubusercontent.com/google/material-design-icons/master/LICENSE" `
    -OutFile (Join-Path $assets "MATERIAL-ICONS-LICENSE.txt")
Write-Output "Downloaded $($icons.Count) Google Material outlined vector icons and license."
