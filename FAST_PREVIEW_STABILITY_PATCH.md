# PixelGlory — FAST shortlist and floating preview stability patch

## Scope
Applied to `PixelGlory_RenderMode_FAST_ACCURATE.zip`. The separately supplied `PixelGlory_Quantizer_RuntimeFix.zip` was used only as the ACCURATE output reference and was not modified.

Only these production files were changed:
- `app/src/main/java/com/pixelglory/auto/Quantizer.kt`
- `app/src/main/java/com/pixelglory/auto/MainActivity.kt`

No palette data/order, planner, Classic60 algorithm, drawing logic, or ACCURATE matching algorithm was intentionally changed.

## Changes

### 1. FAST LAB top-K
- Replaced the per-color `map` / `Pair` / `sortedWith` / `take` pipeline with a one-pass insertion top-32.
- The 32 indices and 32 squared-distance slots are allocated once per `quantize()` call and reused for all cache misses, including DITHER.
- Ranking is squared Euclidean Lab distance; equal distances prefer the smaller palette index.
- CIEDE2000 runs only for the selected 32 candidates; equal CIEDE2000 distances prefer the smaller index.
- ACCURATE and non-LAB branches retain their full-scan logic.

### 2. Floating preview visibility
- `setBusy(true)` only calls `showFloatPreview()` when a slider is actively held and `activePreviewAnchor` is non-null.
- Removed the fallback anchor to `sliderColorBoost`.
- With no active slider touch, only the result-box spinner is shown and `imgPixel` is dimmed.
- If the finger is released during an active render, `fadeOutFloatPreview()` defers hiding while `busy`; `setBusy(false)` schedules the existing 700 ms hold then fade.
- Render-token ownership in `requantize()` is unchanged, so an obsolete cancelled job cannot clear the current job's busy state.

### 3. Rounded floating frame
- Restored the 14 dp outline and `clipToOutline` on the wrapping `FrameLayout`, so both image and spinner are clipped together.

### Cleanup
- Replaced the identical ACCURATE/else delay branches with one `delay(150)`.

## Tests actually run

### Kotlin compile
- Compiled `Quantizer.kt`, `Palette.kt`, and `ExtendedPalette.kt` with `kotlinc` plus a minimal `android.graphics.Bitmap` stub.
- Result: **passed**. Only unused-parameter warnings came from the test stub.

### ACCURATE parity against supplied RuntimeFix reference
- Compared complete `indices` arrays for the same deterministic 256×256 synthetic source.
- 64×64 and 128×128; SHARP, SMOOTH, and DITHER at 0, 0.35, and 1.0.
- 10 configurations; **0 differing indices in every configuration**.

### FAST parity against the pre-patch FAST implementation
- Compared complete `indices` arrays for deterministic grayscale, dark, and skin/range synthetic inputs.
- 64×64 and 128×128; SHARP, SMOOTH, and DITHER at 0.35.
- 18 configurations; **0 differing indices in every configuration**. Candidate count remains 32.

### Relative JVM benchmark
- 128×128 Extended256 + LAB + DITHER 0.35; same deterministic 256×256 input; JVM stub environment, not Android hardware.
- Warm-up before measurement. Averages below are from repeated runs; JVM timings are indicative only.

| Variant | Average |
|---|---:|
| Supplied RuntimeFix reference (full scan, no cache) | 1139.2 ms (5 runs) |
| Previous FAST (32 shortlist using allocation + sort) | 358.0 ms (7 runs) |
| New FAST (reused top-K buffers) | 202.0 ms (3-run follow-up benchmark) |
| ACCURATE + RGB cache | 668.0 ms (3 runs) |

The run counts differ because the benchmark was split into separate invocations; compare as a rough relative JVM result, not a controlled device benchmark. The new FAST reduced observed time versus previous FAST in this run (about 43.6%).

### XML
- Parsed all **24** resource XML files with Python `xml.etree.ElementTree`.
- Result: **passed**.

## Static code review (not device-tested)
- Rapid slider changes: `job?.cancel()` and incremented `renderToken` remain; only the current token calls `setBusy(false)`. Expected not to let an old job hide a newer spinner.
- Startup / image restore / spinner or size changes without slider touch: `setBusy(true)` no longer invents an anchor, so it cannot create a floating window through that path.
- Finger released while rendering: `endPreviewHold()` clears hold but fade is blocked while `busy`; current job completion calls `setBusy(false)` and schedules the 700 ms delay/fade.
- New image / reset / size or mode change mid-render: token increments and cancellation remain in their existing paths; stale completion is guarded by token equality. This is code inspection, not runtime UI verification.

## Not run / limitations
- `gradle assembleDebug`: not run (Gradle/Android build toolchain unavailable in this environment).
- Android device tests: not run.
- Floating window, spinner timing, touch handling, clipping, and cancellation scenarios: static review only.
- No claim that this ZIP is an installable APK or that Android build succeeds.
