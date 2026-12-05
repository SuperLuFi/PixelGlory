# PixelGlory — English / Indonesian localization patch

## Basis

This project was extracted from the previously generated `PixelGlory_DETECTION_SPEED_PATCH.zip` and used as the sole source baseline for this change. No GitHub repository content was used to replace or reconcile project files.

## Changes

- Added a single-app language setting in the existing bottom Theme card: Follow system, Indonesia, English.
- Added `Session.appLanguage`, persisted under SharedPreferences key `appLanguage`; invalid/missing values fall back to `system`.
- Applied the saved language from `PixelGloryApp` using `AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(...))`. AppCompat 1.7.0 is already a project dependency and supports the project's minSdk 26. Empty locale tags restore system language.
- Language changes use AppCompat's locale configuration recreation. No service stop/reset is called. Existing `pg_scroll_y`, `pg_advanced_open`, and `Session.lastImageUri` restore the screen state and selected image.
- Moved user-facing Activity labels, dialogs, Toasts, helper text, setting arrays, detection messages, DrawService status/toasts/timer labels, and floating-button accessibility descriptions to resources.
- Added English defaults in `values/strings.xml` and Indonesian translations in `values-in/strings.xml`.
- Added localized duration plural resources. `Estimate.format` now accepts the active resource Locale so the floating timer uses the app language's numeric formatting.
- No quantization, planner, FAST/ACCURATE, 64/128 drawing pipeline, or DrawService gesture/drawing logic was changed. DrawService edits are user-visible text/resource lookups only.

## Resource inventory

| Resource file | English | Indonesian |
|---|---:|---:|
| `values/strings.xml` | 167 strings | — |
| `values-in/strings.xml` | — | 167 strings |
| `values/strings.xml` | 7 string arrays | — |
| `values-in/strings.xml` | — | 7 string arrays |
| `values/plurals.xml` | 3 plural groups | — |
| `values-in/plurals.xml` | — | 3 plural groups |

The 7 arrays cover palette mode, matching metric, levels, sampling, render mode, crop mode, and speed levels. Plural categories differ by locale where appropriate (`one`/`other` in English; `other` in Indonesian), but each plural resource name exists in both locales.

Code usage audit found 74 unique `R.string` references in `MainActivity`, 43 in `DrawService`, and 6 in `CircleIconButton`. The main layout contains 48 `@string` references. Some keys are shared between these files.

## Remaining literal text / grep review

`activity_main.xml` has no remaining prose literals in `android:text`, `android:hint`, or `android:contentDescription`. Remaining literals are only em-dash placeholders and fixed numeric canvas-size button labels (`16`, `32`, `64`, `128`).

Remaining Kotlin string literals are implementation identifiers or diagnostics, not ordinary UI labels:

- `MainActivity`: persisted enum values (`system`, `light`, `dark`, `id`, `en`), saved-state keys (`pg_scroll_y`, `pg_advanced_open`), MIME type (`image/*`), and Indonesian detector-message prefixes used only to map detector exceptions to localized resource messages.
- `DrawService`: internal work-item opcodes (`COLOR`, `PIXEL`, `DRAG`, `VIEW`), log tags/messages, and numeric/protocol details used by diagnostics. User-facing status, timer labels, Toasts, and surfaced operational errors use resources.
- `CanvasDetector`, `ZoomDetector`, and `PaletteDetector`: diagnostic/debug report strings and exception classifiers used internally by the existing detection flow. The user-facing detection dialog title/help is selected from localized resources; raw technical debug details remain diagnostic output for troubleshooting.
- `Estimate` and numeric code: format patterns / numeric values, not UI copy.

No orphan string or string-array resource was found by the reference scan.

## Validation actually run

- Parsed all 28 resource XML files: 0 malformed XML files.
- Checked English/Indonesian string and string-array resource-name parity: all names match.
- Checked duplicate resource declarations in `values` and `values-in`: none.
- Checked Kotlin `R.string`, `R.array`, `R.plurals` and XML `@string` references: no missing references.
- Checked string/array resources for orphan keys: none.
- Checked the layout: one `spLanguage` control; no remaining prose literals.
- Ran `kotlinc` across the Kotlin source files without Android/AndroidX/Material classpath. It reported unresolved Android/dependency symbols (1,552 compiler errors); no parser/syntax, conflicting-overload, redeclaration, or duplicate-import diagnostics were reported. This is not a successful Kotlin/Android build.
- Confirmed `Quantizer.kt`, `Planner.kt`, and `ExtendedPlanner.kt` are byte-identical to the source ZIP baseline.

## Not run / limitations

- `gradle assembleDebug`: not run; this extracted source ZIP does not include a Gradle wrapper and the environment has no installed Gradle/Android SDK toolchain.
- Full Kotlin compile with Android, AndroidX, Material, and generated `R` class: not run.
- Device testing: not run. Verify system-language following, Indonesian/English switching, scroll restoration, image restoration, and that an active DrawService run continues through Activity locale recreation on a real device.

This is a source ZIP patch, not an installable APK. Do not treat it as build-verified until Android Gradle build succeeds.
