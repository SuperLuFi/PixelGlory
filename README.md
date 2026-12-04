# PixelGlory Android

Android port of PixelGlory using `AccessibilityService` and `dispatchGesture()`.

## Palette modes

- **Durango Classic 60** — legacy 20/30/40/50/60-color workflow.
- **Extended256** — 256-color CSV palette, eight vertical pages, split-cell handling, page route planning, endpoint seeking, controlled page drags and safe tap timing.

Both modes use the same floating control bar and the same user-selected canvas and palette rectangles.

## Extended256 implementation

- Palette source: `ExtendedPalette.kt`, generated in exact index order from `extended_palette_256_final.csv` in the supplied Python v1.2.0 source.
- Geometry: `ExtendedPlanner.kt` derives pitch, origin and drag distance from the selected palette rectangle.
- Split indices: `13, 27, 48, 62, 83, 97, 118, 132, 153, 167, 188, 202, 223, 237`.
- Quantization: Extended256 Lab matching uses CIEDE2000; Dither uses edge-aware serpentine Floyd–Steinberg diffusion to reduce error bleeding across strong image boundaries. Pillow-compatible color boost remains optional; alpha below 32 is transparent.
- Gesture input: continuous chained strokes (API 26+), two half-distance page drags, ease-out, 350 ms default hold, 1500 ms default settle.
- Safe tap: Move settle 20 ms, Click hold 45 ms, After release 45 ms. All three timings are adjustable in the Extended256 settings panel.
- Pause/Continue: seeks the nearest endpoint, restores the active page and reselects the last color before continuing.

Automatic screenshot-based page verification is not included in this Android port yet. The Python implementation's optional screen-pixel check is not silently emulated; Android's accessibility service still does not read screen contents.

## Use

1. Select **Durango Classic 60** or **Extended256** in the app.
2. Choose an image and canvas size.
3. For Extended256, choose Lab or Classic RGB and optionally adjust Color boost and gesture timing.
4. Enable PixelGlory AccessibilityService.
5. Open the game and use the floating bar to mark the canvas and palette areas. The same palette rectangle is used for either mode.
6. Press Play. Pause/Continue uses the mode-specific resync path.

## Compatibility

- `minSdk` is 26 because Extended256 continuous chained gestures use `StrokeDescription.continueStroke()`.
- Existing SharedPreferences remain compatible. Missing Extended256 preferences use defaults.
- Classic planner, Classic quantizer selection, `tap()`, `swipe()`, and `dupixelDrag()` paths are retained separately.

## Validation

The supplied environment did not include Gradle or Kotlin compiler, so an Android build could not be run here. The project should be built with Gradle 8.7 / JDK 17 using `gradle assembleDebug`.
