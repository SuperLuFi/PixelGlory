# Quantizer Fidelity Patch

Basis: `PixelGlory_Zoom128_FloatingWindow_Fix.zip`.

## Changes

- Extended256 + `MatchingMetric.LAB` now uses CIEDE2000 (Delta E 2000) instead of plain Euclidean distance in CIELAB.
- Extended256 Dither uses edge-aware serpentine Floyd–Steinberg diffusion. Error is weighted toward perceptually similar neighboring cells so it is less likely to cross strong boundaries (for example skin/hair or skin/background).
- The edge map is calculated from the pre-dither sampled colors, so diffusion does not change the edge weights while processing.
- Extended256 dither error clamp is ±48 RGB per channel (the Classic60 clamp remains ±35).
- New-install/default dither amount is 0.35 instead of 0.75. Existing saved user slider values are preserved; users with an existing installation may need to lower the Dither slider manually if it remains at 0.75.
- ExtendedPalette RGB arrays, index ordering, split indices, planner, and Classic60 matching path are unchanged.

## Validation performed

- Kotlin compilation of `Quantizer.kt`, `Palette.kt`, and `ExtendedPalette.kt` against a minimal Android Bitmap stub: passed.
- CIEDE2000 reference pair from the Sharma test set: 2.04245968 (expected approximately 2.0425): passed.
- Synthetic 128x128 quantization smoke test: 16,384 opaque pixels processed, indices remained within 0..255, 88 palette colors used; completed in approximately 958 ms in this sandbox JVM.

## Not validated

- Full Android Gradle build / APK assembly.
- Pixel-for-pixel comparison against the user's original photo and Durango palette screenshot.
- Visual quality on the user's phone/game. The synthetic test validates execution and bounds, not photographic similarity.


## Revisi jarak Floating Image Window

- Jarak dari slider aktif dinaikkan dari 38 dp menjadi 56 dp (sekitar 1,5 cm pada density acuan).
- Posisi tetap di sisi berlawanan secara vertikal, horizontal di tengah, dan dibatasi safe area layar.
- Berlaku untuk slider Color Boost/Saturation dan Dither melalui `wirePreviewSlider`.
