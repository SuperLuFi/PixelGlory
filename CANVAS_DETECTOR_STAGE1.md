# Canvas Detector Stage 1

This stage adds an isolated, screenshot-only inner-grid boundary preview for Extended256.

## What changed
- Added `CanvasDetector.kt` to estimate the dark square grid region from horizontal and vertical dark-pixel density runs.
- Added a separate `Deteksi batas grid canvas (preview)` button and screenshot picker.
- Added a preview overlay showing the candidate rectangle and its four corner points.
- Detection runs off the UI thread.

## Deliberate limitations
- This is a geometry-candidate prototype, not a production-validated detector.
- It does not yet infer 16/32/64/128 from grid pitch or active yellow size tab.
- It does not save canvas calibration, change drawing coordinates, or enable auto-drawing.
- It does not alter palette detection or drawing behavior.
- The current threshold/central search region is tuned as an initial heuristic for the supplied landscape game screenshots and needs validation against original, unscaled screenshots at all four grid sizes.

## Validation status
- Source-level integration only.
- `gradle assembleDebug` was not run: Gradle is not installed in the execution environment and this archive does not include a Gradle wrapper.
- No Android device test was performed.
