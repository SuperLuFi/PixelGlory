# PixelGlory — Detection Messages & Speed Safety Warning

## Basis
- Repository: `SuperLuFi/PixelGlory`
- Branch: `main`
- Base commit: `7090221cd47de5a6354348c03f1758afb7b6406d` (`New Theme Fix`)
- The attached `PixelGlory_ONRESUME_DUPLICATE_FIX.zip` matches the latest repository snapshot in the inspected app source files. In particular, `MainActivity.kt` has one `onResume()` override, and the detector/Session/Estimate sources match the repository blob hashes. No conflicting `onResume()` remains in the repo snapshot.
- GitHub Actions run #36 for this base commit completed successfully. Its `gradle assembleDebug --no-daemon` step passed and the debug APK artifact was uploaded. The earlier run #35 failed.

## Changes

### Detection errors
- `detectScreen()` checks whether the screenshot is the 200% zoom view before selecting the detector path. This allows zoom-specific failures to be reported before palette/canvas fallback errors mask them.
- Added resource-backed, plain-language messages for resolution mismatch, portrait screenshot, missing/cropped palette, missing scrollbars, cropped/narrow canvas, incomplete top/bottom canvas, zoom not at 200%, and uncertain grid detection.
- Detector exceptions are mapped to those string resources. Technical debug details remain available in the palette diagnostic panel.
- Added explicit canvas bounds checks for clipped 100% and 200% screenshot canvases. Existing scoring thresholds and detection thresholds are unchanged.

### Speed warning
- Added a warning below the speed slider. It is visible when the user selects a shorter inter-tap delay than the Normal default (80 ms), or reduces click-hold / after-release below their defaults (45 ms each).
- This is a warning only. It does not clamp speed or change drawing behavior.
- Warning is refreshed when settings change and when the Activity resumes, including after changing speed from the floating controls.
- `Estimate.totalSeconds()` and estimate calculations are untouched; they continue to use the actual selected `Session.speedSeconds` and existing tap timing inputs.

## Safety / untouched areas
- No edits to `Quantizer.kt`, `Planner.kt`, `ExtendedPlanner.kt`, `DrawService.kt`, `ExtendedPalette.kt`, or the FAST/ACCURATE rendering implementation.
- No changes to 64×64 / 128×128 drawing queue generation or the two-stage 128×128 drawing path.
- `Session` only gained named constants documenting the existing default speed and tap timings.

## Validation performed
- Parsed all 26 XML files (resources plus manifest): valid XML.
- Checked Kotlin `R.*` references and XML string/id references: no missing app resources. Android framework `android.R.layout.simple_spinner_item` and `simple_spinner_dropdown_item` are intentionally external.
- Compiled `CanvasDetector.kt`, `ZoomDetector.kt`, and `PaletteDetector.kt` with `kotlinc` plus minimal Android graphics / detector dependency stubs: passed (only unused-stub-parameter warnings).
- Ran `kotlinc` syntax/duplicate diagnostic scan on `MainActivity.kt` and `Session.kt`: no `Expecting`, `Conflicting overloads`, `Redeclaration`, or platform declaration clash diagnostics. Full compilation is not possible with this isolated command because Android, AndroidX, Material, and app dependencies are not on its classpath (unresolved-reference errors are expected).
- Checked speed-warning truth cases: default 80/45/45 ms = hidden; faster preset 50 ms = shown; 30 ms click-hold or after-release = shown; slower 120 ms with default tap timings = hidden.
- Confirmed estimate implementation unchanged.
- ZIP integrity test passed.

## Not performed / limits
- `gradle assembleDebug` was not run locally: this environment has no Gradle executable or Gradle wrapper, and outbound GitHub cloning is unavailable.
- The successful GitHub Actions build is for the base commit before this detection/speed patch, not for this modified ZIP. A new GitHub Actions run is still required to certify this patch builds.
- No physical-device test was performed. Narrow-screen and cropped screenshot scenarios were reviewed statically, not replayed on a device.
