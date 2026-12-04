# PixelGlory — Quantizer Runtime Fix

Basis: `PixelGlory_Quantizer_PhotoFidelity_FloatingGap56.zip`.

## Fixes

1. **128x128 conversion is now independent of game-screen calibration.** Selecting 128 immediately updates `Session.size` and requantizes the image. A 200% zoom screenshot is still required before starting an actual drawing run; `startDrawing()` keeps that safety check and now explains the requirement.
2. **Slider-driven floating image refresh.** The floating image tracks the active Saturation/Color Boost or Dither slider. The latest quantized bitmap is pushed to the floating window after each completed quantization, and the window is repositioned against the active slider. It fades after touch release.
3. **Edge-aware dither no longer renormalizes the remaining neighbor weights.** The original Floyd–Steinberg fractions are preserved after edge attenuation. This avoids forcing all quantization error into one or two same-side neighbors at strong edges.

## Verification

- `Quantizer.kt` compiled with `kotlinc` against a minimal Android Bitmap stub.
- CIEDE2000 Sharma reference pair: 2.04245968 (expected about 2.0425).
- 128x128 smoke test: 16,384 pixels processed.
- Control-difference test on a synthetic gradient: changing Dither 0 -> 1 changed 2,501/4,096 indices; changing Saturation 0 -> 100 changed 3,515/4,096 indices; 128 mode produced 16,384 indices.
- Full Android Gradle build and on-device UI/floating-window test were not run in this environment.
