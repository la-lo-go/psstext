# Psstext

Android app. It transcribes WhatsApp voice notes on the device, automatically. No audio leaves the device.
Application ID and package: `dev.lalogo.psstext`. Full plan: `docs/PLAN.md`.

## Rules
- Write all docs and plans in ASD-STE100 Simplified Technical English.
- Use English for code, comments, commits, and docs. The UI has English (base) and Spanish strings.
- At the end of each big change or new complex feature, pass the complexity lint (Detekt `CyclomaticComplexMethod` and `CognitiveComplexMethod`, threshold 15). Fix the code until the lint passes.
- Follow YAGNI. Prefer one-liner solutions when they stay readable.
- NEVER write unit tests after you write code.
- Use E2E tests as the only test mechanism. Use them to verify only complex features. At the end of each E2E run, produce a verifiable and repeatable artifact (JSON report, screenshots) in `e2e-artifacts/`.
- To test a system in isolation: FIRST list all the ways it can fail in `docs/<AREA>-FAILURES.md`. THEN write the code. The failure list and the code go in the same change.
- Comments explain invariants, constraints, failures, or non-obvious decisions. No narration. No commented-out code.
- Make atomic English commits as `Lalo`. Do not add co-author trailers or tool references.
- Do not push or publish until the owner says so. Future remote: `https://github.com/la-lo-go/psstext`.

## Persistent decisions
- License: Apache-2.0.
- JDK 17, Gradle 9.5, AGP 9.3, built-in Kotlin, `compileSdk 37`, `targetSdk 36`, `minSdk 31`.
- One module `:app`. Kotlin DSL and the Gradle version catalog.
- One Activity, Compose, Navigation 3, ViewModels, immutable `UiState`, explicit UI actions, `StateFlow`, unidirectional data flow.
- Material 3 Expressive: pin `androidx.compose.material3:material3:1.5.0-alpha27` exactly. Keep alpha-only calls in `ui/theme` and `ui/components`. Use stable Material 3 Adaptive `1.3.0` for list-detail.
- Koin for dependency injection. Room for the database. DataStore for settings. WorkManager for transcription jobs.
- Speech engines: sherpa-onnx (downloadable models) and Cactus Whistle (bundled in the APK).
- Translation: ML Kit Translation, on the device.
- The app must stay compliant with Google Play policy. Do not use `MANAGE_EXTERNAL_STORAGE`, `READ_CONTACTS`, or the Accessibility API.
- Use the Storage Access Framework for the WhatsApp folder. Never copy voice notes. Keep a URI only.
- Use the `INTERNET` permission only to download models and translation languages.
- Do not add analytics, crash reporters, backend code, product flavors, Fragments, XML screen layouts, or `GlobalScope`.
- Do not use models with a non-commercial license.
