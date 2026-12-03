# Extended256 Android — dynamic mobile palette calibration

## Scope

This patch changes the Extended256 path and the floating overlay. The Classic 60 queue, palette mapping, taps, and swipe implementation are intentionally kept on their existing branch. Shared physical-screen clamping now uses the real display size so landscape coordinates are not clipped by app-window metrics.

## Extended256 palette model

- Palette geometry is now calibrated from explicit `originX`, `originY`, `pitchX`, and `pitchY`; the old rectangle-derived `ExtendedCalibration.derive(rect)` estimate is no longer used by Extended256 drawing.
- Calibration enforces `pitchY ≈ 1.174 × pitchX`.
- Indices 0..244 map to five columns and seven rows per PC page, with global row `page*7 + localRow`.
- Indices 245..255 occupy global rows 49..51 in columns with counts 3,2,2,2,2.
- Columns 1 and 3 (zero-based) receive the half-row vertical offset.
- Dynamic work pages use `page = row / N`; scroll offset is `min(page*N, 49)` rows.
- `N` is calculated from the selected visible work rectangle and must be at least 2.
- Every color tap is validated against the work rectangle with an 8 px inner margin. Page drags are validated against the work rectangle and 25 px edge margin. Any out-of-area action throws and cancels the run before the gesture is sent.
- Page navigation is top-to-bottom only. Page movement uses two controlled drags per page; each drag is split into one-stroke `dispatchGesture` calls.
- Reset-to-top swipe count is calculated from the 52-row list extent and usable work-area height.
- Pause/resume re-seeks to the top, replays the dynamic page navigation, and reselects the last color.
- The Extended256 estimate uses dynamic page count and can omit canvas pixel work in test mode.

## Overlay

- Full mode: Play/Pause, Stop, Canvas, Palette frame, Palette work area, Fold.
- Folded mode: Play/Pause and Unfold. Fold state is persisted.
- The bar remains draggable. Play is rejected when the bar overlaps the canvas or palette work rectangle.
- Palette frame guide displays the 256 indexed hex positions, eight PC page boundaries, and index labels. It can be dragged; arrow controls nudge origin by 1 px; +/- controls change pitch by 1 px while retaining the 1.174 ratio.
- Palette work area selection shows live `N` complete rows.
- The first use of the frame control asks the user to mark the palette bounds; tap it again to align the transparent frame guide.

## Test mode

- The Extended256-only `Mode tes: pilih warna saja` switch keeps scrolling and color selection but skips canvas pixel taps.
- Classic 60 ignores this setting.

## Calibration invalidation

- Changing the base palette rectangle clears the frame calibration and work rectangle.
- Calibration stores physical display width and height. A mismatch at Play requires recalibration.
- Old sessions without explicit frame pitch are rejected and must be calibrated again.
- No automatic screenshot or screen-content detection was added.

## Build and validation

- Source-level implementation only.
- This environment does not have Gradle 8.7 or a Gradle wrapper, so `gradle assembleDebug` could not be run here.
- No device/runtime test has been performed. In particular, verify the frame alignment against the game palette, N calculation, reset-to-top distance, dynamic scrolling, Pause/Continue resync, and test mode on the target Android device.

## Follow-up bug fixes (2026-12-03)

- Palette frame calibration now converts between local overlay coordinates and physical screen coordinates using `getLocationOnScreen`; frame overlay uses no-limits and display-cutout layout flags.
- Page shifts now use the actual scroll-row delta `min(page * N, 49)` for normal navigation and resume resynchronization.
- Complete-row counting requires the tap footprint margin (0.25 × pitchY) to fit for all staggered columns. For top=297, bottom=855, originY=348 and pitchY=109.5, expected N=4.
- Added/re-enabled the palette-area selector button for both Classic and Extended256.
- Palette frame hexagons use flat-top geometry and radius 0.63 × pitchX; size controls step by 0.1 px.
- Long-press Play (700 ms) hides the floating bar.
- Corrected drag-overlap candidate positioning to apply the incremental movement only once.
- Fold and unfold glyphs are visually distinct.

Build status: `gradle assembleDebug` was attempted in the current environment but could not run because the `gradle` executable is not installed. No device/game testing has been performed for this patch.

## Follow-up patch: page-shift chunking and screen-space frame origin

- `controlledPageShift` now splits a requested row delta into consecutive chunks of at most `rowsPerPage` rows. Each chunk still performs exactly two controlled drags; the sum of chunk row counts equals the requested delta. The same method is used by normal page navigation and resume resynchronization.
- Long-pressing Play now calls `stopAndClose()`.
- `PaletteFrameView` keeps `originX`/`originY` in screen coordinates. `onDraw` converts them to view-local coordinates using the current `getLocationOnScreen()` result, and Save writes the screen coordinates directly. No one-time conversion occurs in `onAttachedToWindow`.
- Build status: `gradle assembleDebug` was attempted in this environment but could not run because the `gradle` executable is not installed. No device test was performed.
