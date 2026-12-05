# PixelGlory — Block Zoom Experiment (safe foundation)

## Basis
This patch is based only on `PixelGlory_LOCALIZATION_EN_ID.zip` (the previously generated localized project). No GitHub repository files were used.

## Implemented
- Added an opt-in switch `Mode eksperimen: zoom per blok (128×128)` at the bottom of the Advanced settings section.
- Default is OFF. Persisted as `blockZoomExperimentEnabled`; invalid/missing preference resolves to `false`.
- Added English and Indonesian resources for the switch and explicit safety warning.
- Switch ON/OFF only saves the preference and shows a notice. It does not invoke DrawService, change the selected image, reset a queue, or change the existing 64/128 drawing flow.
- Added isolated pure geometry helper `BlockZoomCalibration.kt`:
  - 4-block plan: 2×2 blocks of 64×64 cells.
  - 9-block fallback: 3×3 blocks; edge blocks are 42/43 cells so all 16,384 cells are covered exactly.
  - Named limits: max 5 calibration attempts; max origin error 3 px; max cell-pitch error 0.20 px.
  - `verify()` returns terminal failure on attempt 5; no unbounded retry loop exists.
  - 9-block recommendation is selected when the target zoom cannot show at least 64 cell-widths.

## Deliberately NOT implemented
This is **not the operational block-zoom drawing feature**. Stage 1 UI workflow (100% screenshot acquisition, game zoom/pan gestures, block screenshot recognition, retry-and-correct loop, corner tap dispatch and visual hit/miss feedback), Stage 2 one-block drawing, and Stage 3 four-block drawing are not wired. No stage buttons are exposed, because presenting buttons that cannot perform verified operations would be unsafe and misleading.

The existing app can take screenshots only on Android 11/API 30+ (`DrawService.captureScreen()` checks this); minSdk is 26. Therefore the experimental capture flow must gate API <30 and explain that Android 11+ is required. Existing screenshot path uses `AccessibilityService.takeScreenshot()` and existing gesture path uses `dispatchGesture()`. Game-specific zoom gesture calibration still needs real-device observations; no exact gesture is assumed here.

## Offline fixture test
Executed Kotlin/JVM synthetic fixture test for `BlockZoomCalibration`:
- 4-block partition covers four 64×64 blocks.
- 9-block partition covers exactly 128×128 cells.
- Accepted a sample within origin/pitch tolerance.
- Rejected out-of-tolerance sample and stopped at attempt 5.
- Checked 4-vs-9 block recommendation boundary.

Result: PASS. Fixture is synthetic geometry, not a real game screenshot and not an image-recognition test.

## Not run
- Android Gradle assembleDebug (no Gradle wrapper/executable + Android SDK available in this environment).
- Android device test.
- Real game zoom/pan gesture reliability.
- Screenshot block recognition against real game screenshots.
- Actual tap accuracy or drawing.

## Safety
The new preference is read nowhere in the legacy DrawService drawing path. When OFF (default), behavior is unchanged. Even when ON, the switch currently only enables the experimental flag; it does not alter drawing behavior. Do not treat this source ZIP as an install-ready APK or a completed block-zoom feature.
