# Canvas/Grid Detector Stage 2

Scope: canvas/grid detection only. Palette detection and drawing/tap logic are intentionally unchanged.

## Algorithm
- Finds connected yellow UI components using R>230, G=170..215, B<80.
- Selects a long horizontal component below the canvas and a long vertical component to its right (aspect ratio >8:1); short tabs/buttons such as size selectors and Complete are excluded by geometry.
- Searches for the strongest luminance transition 10..35 px (scaled from 2576 px screenshot width) adjacent to each bar to estimate left/top/right/bottom canvas edges.
- Rejects canvas candidates whose width/height differ by 2% or more.
- Builds row/column mean-luminance profiles, subtracts a 21 px local moving average, and evaluates the four permitted grid periods (16/32/64/128) with a frequency score over +/-2% period tolerance.
- Rejects ambiguous grid-size winners rather than guessing.
- Refines each edge to the nearest local grid-line peak within 2 px.
- Preview shows the canvas rectangle, four corners, detected grid lines, N, pitches, bar positions and per-N scores. Failure dialogs include the available bar/edge positions and score diagnostics; if yellow bars are absent, the user is directed to manual canvas marking.

## Validation status
- `CanvasDetector.kt` passed an isolated Kotlin syntax/type compilation using minimal Android `Bitmap`/`RectF` stubs.
- Full Android Gradle build was not run: this project archive has no Gradle Wrapper and this environment has no installed Gradle/Android SDK.
- Not tested on a physical device or against the user's original 2576x1159 64x64 and 128x128 screenshots. Thresholds therefore still need validation against those originals.
