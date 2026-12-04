# PixelGlory — Render Mode FAST / ACCURATE

## Basis and scope
- Working project: `PixelGlory_PreviewRestore.zip`.
- Reference project: `PixelGlory_Quantizer_RuntimeFix.zip` (read-only; not modified).
- Changes are limited to `Quantizer.kt`, `Session.kt`, `MainActivity.kt`, `activity_main.xml`, `strings.xml`, and this note.
- Palette RGB arrays/order, planner, Classic60 selection behavior, and drawing service/planner logic were not changed.

## Implementation
- Added `RenderMode.FAST` (default) and `RenderMode.ACCURATE`.
- FAST + Pro256 + LAB: rank all 256 palette entries by squared Euclidean distance in Lab, take the nearest 32 (stable palette-index tie break), then select among those 32 with CIEDE2000.
- ACCURATE + Pro256 + LAB: calculate CIEDE2000 against all 256 palette entries, without shortlist.
- Added a per-`quantize()` RGB-to-index `HashMap`; both ordinary and Dither paths use it. Cache key is the exact rounded 24-bit RGB used by matching. This is memoization only.
- `isCancelled` remains supported and is passed through both paths.
- `Session.renderMode` is saved/loaded under `renderMode`; unknown/missing values fall back to FAST.
- Added the render quality selector and helper text near sampling method.
- Added loading indicators in the pixel-result frame and floating image frame. Render tokens prevent cancelled older jobs from hiding the spinner or replacing a newer result.
- Floating image remains visible with spinner when Accurate rendering is still active after the slider finger is released.

## Tests actually run
1. Compiled `Quantizer.kt`, `Palette.kt`, and `ExtendedPalette.kt` with `kotlinc` using a minimal JVM `android.graphics.Bitmap` stub. This is not an Android/Gradle build.
2. Compared ACCURATE output indices against the reference source on deterministic synthetic RGB input:
   - SHARP, SMOOTH, DITHER at strengths 0.0, 0.35, 1.0
   - sizes 64 and 128
   - For SHARP/SMOOTH, dither parameter is irrelevant; DITHER ran all three strengths.
   - Result: 0 differing indices in every tested combination (64: 4,096 pixels; 128: 16,384 pixels).
3. FAST vs reference on three deterministic synthetic image families (not user photos):
   - grayscale gradient: 0/4,096 (0.00%) at 64; 0/16,384 (0.00%) at 128.
   - synthetic skin/hair two-region image: 11/4,096 (0.27%) at 64; 10/16,384 (0.06%) at 128.
   - grayscale dark-range pattern: 0/4,096 (0.00%) at 64; 0/16,384 (0.00%) at 128.
4. One host-JVM timing sample set (two runs averaged) at 128x128, smooth synthetic skin/hair input:
   - Reference: ~1068 ms
   - FAST: ~102 ms
   - ACCURATE + cache: ~141 ms
   These are relative host-JVM results with a stub Bitmap, not Android device performance guarantees.
5. Parsed `activity_main.xml` and `strings.xml` with Python XML parser: well-formed.
6. ZIP integrity checked after packaging.

## Not run / not verified
- `gradle assembleDebug` or Android Studio build.
- Android runtime / device UI test.
- Actual spinner timing, rapid slider cancellation, image replacement/reset during render, and persistence across app restarts on a device.
- Pixel-for-pixel comparison on actual user photographs (gray/dark, skin/hair, pure grayscale). Synthetic families above are only proxies and are not substitutes for those photos.
- Android device benchmark for 128x128 Extended256 + LAB.

## Interpretation
- ACCURATE matched the reference exactly in the deterministic JVM comparison set. This is strong evidence for the path but not a proof across every possible input/device.
- FAST's measured differences are small on the synthetic inputs tested; actual photos are still needed to assess visually important gray/dark cases.
