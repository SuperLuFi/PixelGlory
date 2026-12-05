# PixelGlory — Block Zoom Autonomy implementation status

## Source basis
- Working source: `PixelGlory_BLOCK_ZOOM_EXPERIMENT.zip` (the previously generated ZIP).
- No GitHub checkout or remote source was mixed into this working tree.

## Changes made in this pass
1. Added `BlockZoomEngine.kt` with dynamic viewport tiling (snake traversal and overlap), scrollbar-thumb fraction/offset mapping, block geometry verification, cell-center mapping, bounded zoom attempts, bounded block-calibration attempts, repair-pass limit, explicit stages, and fail-closed stop state.
2. Added `ZoomStrategy` abstraction so a game-specific slider detector can be replaced without changing the orchestration API.
3. Added `BlockZoomDiagnostics.kt` for timestamped stage/measurement logs and bounded screenshot retention (maximum 12 JPEGs, 1.5 MB each).
4. Added one-time AMOLED default migration in `Session.load`: enable AMOLED once for existing/fresh installs, then respect later user changes.

## Important implementation boundary
This is **not yet the complete autonomous 128x128 feature**. The new pure engine and diagnostics are not wired into `MainActivity` / `DrawService`. The current app still uses its legacy 128x128 two-stage 200% flow. In particular, this pass does not yet:
- detect the in-game zoom slider from screenshots or move its thumb;
- dynamically detect and drag the yellow horizontal/vertical scrollbar thumbs;
- accept the 100% full-canvas screenshot as the new 128x128 setup path;
- connect block planning to `DrawService` taps and existing palette queue;
- run screenshot-based per-cell verification and repair;
- add the requested Lab 128 controls, progress resume synchronization, or Share Debug Report UI;
- remove the old experiment switch or make block zoom the default 128 path.

These omissions are deliberate rather than pretending that a geometry scaffold is a working drawing automation. The current slider/scrollbar appearance and coordinates are game-specific and must be observed in real screenshots before dispatching gestures. The new engine rejects unverified geometry; it does not issue touches itself.

## Validation performed
See `BLOCK_ZOOM_VALIDATION.md` for the exact checks run and limitations. Android compilation and real-device gestures were not available in this environment.

## Next integration sequence
1. Collect representative game screenshots: 100% full canvas, zoom slider visible, slider after a small adjustment, and horizontal/vertical scrollbar at both extremes.
2. Implement and fixture-test the game-specific `ZoomStrategy` and scrollbar detector against those screenshots.
3. Wire the stage machine into `DrawService`, preserving the legacy 16/32/64 and old 128 code path as fallback.
4. Add Lab 128 UI and bilingual strings, then connect pause/resume and report sharing.
5. Build with Android Gradle Plugin, run JVM tests, then perform field testing in order: slider test → navigate block → four-corner tap test → one-block draw → full 128 drawing.
