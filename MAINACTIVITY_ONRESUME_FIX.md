# MainActivity onResume duplicate fix

## Change
- Merged the two `MainActivity.onResume()` overrides into one implementation.
- The single override calls `super.onResume()`, updates `swAmoled.isEnabled` from `isEffectiveDark()`, then calls `updateStatus()`.
- No other application logic or resources were changed.

## Duplicate declaration audit
- `MainActivity`: exactly one each of `onCreate`, `onResume`, and `onSaveInstanceState`.
- Lifecycle overrides across project: `PixelGloryApp.onCreate`, `MainActivity.onCreate`, `MainActivity.onResume`, `MainActivity.onSaveInstanceState`, `DrawService.onDestroy`; no duplicate lifecycle override in the same class.
- No exact duplicate imports found.
- No repeated `@+id` declarations found in layout XML.
- No duplicate resource name within the same `values*` qualifier and resource type found.
- Candidate repeated names `onDraw`, `onItemSelected`, and `onNothingSelected` in `MainActivity` belong to distinct anonymous/nested view/listener classes and are valid overrides, not duplicate members of `MainActivity`.
- `imageW` declarations are constructor properties of three distinct nested overlay classes; `originX` appears in distinct nested data classes `Result` and `Candidate`. These are not duplicate properties in one class.

## Validation
- Source grep confirms one `MainActivity.onResume()` remains.
- `kotlinc` was invoked against all project Kotlin sources. It could not compile because Android and AndroidX/Material dependencies are not on the standalone compiler classpath (1,259 unresolved-reference/type errors). No `Conflicting overloads`, `Redeclaration`, or Kotlin syntax `Expecting` diagnostics appeared in that output.
- `gradle assembleDebug` was not run: Gradle/Android build toolchain is unavailable in this environment.
- No Android device test was run.
