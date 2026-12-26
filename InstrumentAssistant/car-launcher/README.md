# Car Launcher

Independent Android HOME application, package `dev.cockpit.launcher`, Android 9+.

Version 0.3.0 adds a bounded worker-generated wallpaper blur cache and
screen-aligned glass backgrounds to the configurable cards and persistent Dock.
It also handles Android 9 immersive recovery and visible navigation-bar insets.
App categories/search, standard MediaSession controls, local LRC, day/night
themes, and local wallpaper remain native Android features.

The original APK inventory and official website screenshots inform the feature
backlog and composition. No decompiled code, original artwork, protected payload, licensing service or
vehicle API is included. This module depends only on the existing original `core`.

Build and validate from the workspace:

```powershell
.\scripts\build-car-launcher.ps1 -Verify
.\scripts\test-car-launcher.ps1 -Serial emulator-5580
.\scripts\test-launcher-responsive.ps1 -Serial emulator-5580
.\scripts\package-car-launcher.ps1 -ValidateOnly
```

Detailed feature mapping, usage and limitations: `../../CAR-LAUNCHER.md`.
Reference-fidelity QA and outstanding gaps: `design-qa.md`. The delivery package includes
the APK, parked-test instructions, raw/normalized screenshots and verification
reports. Packaging requires matching APK hashes and preserves existing releases.
Incomplete visual fidelity blocks normal packaging; `-AllowPartialVisual`
only creates an explicitly labeled test preview after all runtime checks pass.
The prototype is not a certified vehicle launcher or a complete feature clone.
Vehicle values remain unknown and controls disabled. The navigation page opens
an external app; it is not an embedded map. Bundled photography and Material
icon licenses/attribution are in `src/main/assets/ARTWORK-LICENSE.txt`.
