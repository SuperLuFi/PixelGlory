# Extended256 Android port notes

This port uses the owner-confirmed game-tested Python v1.2.0 behavior as its algorithmic reference. No additional in-game calibration is requested by this source patch.

## Implemented

- Mode selector: Durango Classic 60 / Extended256.
- Exact 256 RGB entries in CSV index order (`ExtendedPalette.kt`).
- Extended256 Lab and Classic RGB matching.
- Pillow `ImageEnhance.Color`-style color boost (0..100 UI maps to 0..1 factor increase).
- Extended256 Floyd–Steinberg residual clamp ±64; Classic retains ±35.
- Alpha threshold 32 and transparent index -1.
- Derived five-column/eight-page grid, half-row offsets, 14 split indices, page 7 final 11 positions.
- Group-by-page planner and low-page / bottom-endpoint / high-page route.
- Two half-distance controlled drags per page, 25 px safe inset, optional ease-out enabled by default, default 350 ms hold and 1500 ms settle.
- Three-pass endpoint seek.
- Extended256 safe tap timing: 20 / 45 / 45 ms defaults; configurable in the Extended256 settings section.
- Pause/Continue resync to endpoint and reselect last color.
- Extended-specific estimate including safe-click and controlled-drag timing.
- Shared palette rectangle for both modes.
- Existing Classic queue, Classic tap/swipe helpers and Classic `dupixelDrag()` branch retained.

## Not included yet

- Automatic screenshot/page-color verification. The current Android AccessibilityService configuration deliberately does not read screen contents. This is not silently simulated.
- A locally built APK: this environment has no Gradle executable or Gradle wrapper. Build with Android Studio or Gradle 8.7 + JDK 17.
