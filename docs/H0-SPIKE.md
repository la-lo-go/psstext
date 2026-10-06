# H0 risk spike

Date: 2026-10-05. Physical phone: Samsung Galaxy S24 Ultra (SM-S928B), Android 16 (API 36), WhatsApp 2.26.38.73. WhatsApp Business is not installed on this phone.
Emulators: `psstext_api31` and `psstext_api36` (Google APIs, x86_64, with ARM translation).

The spike used no throwaway app. Items 5, 7 and 8 use the real code and the E2E harness. The results of those runs are in section 3.

## 1. Results

| Item | Check | Result | Decision |
|---|---|---|---|
| 1 | SAF picker accepts `Android/media/com.whatsapp/...`. | Android 11 and later block `Android/data` and `Android/obb` in the picker, not `Android/media`. Verified on API 36: `EXTRA_INITIAL_URI` opens the picker in `WhatsApp Voice Notes`, "Use this folder" and "Allow" give a persistable grant (E2E-AUTO). Not checked on Android 14 and 15. | Go. |
| 2 | Folder paths. Sent notes. | Path on the phone: `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/<YYYYWW>/PTT-YYYYMMDD-WAnnnn.opus`. One folder for each ISO week (`202641`). Each week folder has a `.nomedia` file. The phone has about 500 week folders. Images have a `Sent` subfolder. Voice notes have no `Sent` subfolder: sent and received notes are in the same week folder with the same name pattern. Business path (not verified, no install): `Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Voice Notes`. | Go. The paths are in `data/Sources.kt` only. A file with no notification hint is a possibly sent note (status `SKIPPED`, detail `no_notification`). The first grant records a start time: older files are not transcribed. |
| 3 | Voice-note `MessagingStyle` extras. | Verified from the notification archive: id 1, tag = chat hash, channel `individual_chat_defaults_<n>`, shortcut ID `<number>@lid`, group key `group_key_messages`, category `msg`, `VISIBILITY_PRIVATE` with a public version, and a separate `GROUP_SUMMARY` notification. No live voice-note notification was present, so the message text format is not verified. | Go with a tolerant parser (`ingest/NotificationParser.kt`): mic emoji, or a known word and a `(m:ss)` duration. The chat key is the shortcut ID. Open item: capture one live voice-note notification in English and in Spanish, in a chat and in a group. |
| 4 | Time between notification and file write. | Not measured. | Attribution window ±3 min. The scan runs 5 s after a hint and again while unused hints are younger than 3 min. |
| 5 | Opus decode on API 31. | See section 3 (E2E-SHARE on API 31). | `MediaExtractor` and `MediaCodec`. |
| 6 | sherpa-onnx in Gradle with no remote build script. | No Maven Central artifact. The official AAR (v1.13.8, 50 MB, 4 ABIs) is on GitHub releases. | Go. `app/build.gradle.kts` downloads the pinned AAR into `.deps/` and checks its SHA-256. |
| 7 | Whistle on Android arm64 through JNI. RTF. License. | Weights: `Cactus-Compute/whistle`, Apache-2.0, 16.9 MB. Engine: Needle 3 (`Cactus-Compute/needle3`, Apache-2.0) gives `libneedle.a` and `needle.h` for `android-arm64` and `android-armv7`. No x86_64 Android build. The static library has no network symbols. C API: `needle_load`, `needle_transcribe` (16 kHz float PCM, at most 30 s, word timestamps, language detection for en, de, fr, es, it, nl, pl). The engine cannot unload a model. | Go. `src/main/cpp/whistle_jni.c` links the pinned static library. The APK ships arm64-v8a only. RTF: section 3. |
| 8 | ML Kit Translation offline after the download. | See section 3 (E2E-TRANSLATE). | ML Kit Translation. |

## 2. Plan changes

1. Onboarding: one screen with a checklist (owner request, 2026-10-06), not five steps. Each item is one tap. Start is always enabled.
2. sherpa-onnx: pinned to v1.12.29 (onnxruntime 1.17.1). Newer releases crash at load under the ARM translation of the x86_64 emulators, so E2E cannot run them (docs/ENGINE-FAILURES.md E14).
3. Corpus: FLEURS only (CC-BY-4.0). Common Voice needs an account to download. See `docs/CORPUS.md`.
4. App lock: the platform `BiometricPrompt` (API 30 and later) with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`. `androidx.biometric` needs a `FragmentActivity`, and the project does not use Fragments.
5. List-detail: Navigation 3 stays the single source of truth. Home and Chat use `ListDetailPaneScaffold` with a scaffold value calculated from the back stack (the PassAndroid pattern), not `NavigableListDetailPaneScaffold`, which keeps a second back stack.
6. ABI: arm64-v8a only (Whistle). Android 12 phones with 32-bit only CPUs are not supported.
7. `VoiceNote` has two more fields: `detail` (failure kind or needed language) and `usedFallbackModel`. `Transcript` has `normSummary` for the search index.
8. ML Kit libraries include Google transport libraries that can send anonymous usage logs. This conflicts with "no network call except downloads". Open item for the Play release: check the ML Kit data disclosure, or remove ML Kit.

## 3. Device and emulator runs

Filled in by the E2E runs (`e2e-artifacts/`).
