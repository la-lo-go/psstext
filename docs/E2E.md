# E2E tests

The E2E tests are the only tests (AGENTS.md). Plan: `docs/PLAN.md` section 11.

## Run

```
powershell -File scripts/e2e.ps1 -Api 36
powershell -File scripts/e2e.ps1 -Api 31
powershell -File scripts/e2e.ps1 -Api 36 -Class dev.lalogo.psstext.ShareE2ETest
```

The script starts the AVD `psstext_api<level>` if it does not run, turns off animations, runs `connectedDebugAndroidTest` and copies the artifacts to `e2e-artifacts/<time>-api<level>/`. Each scenario writes a JSON report and screenshots. The script never uses a physical phone.

Gradle runs one connected test task for each project at a time. To run on a second emulator at the same time, install the two debug APKs and use `adb shell am instrument -w dev.lalogo.psstext.test/androidx.test.runner.AndroidJUnitRunner`. Then pull `/data/local/tmp/psstext-e2e/`.

## How the tests work

- The test APK is a separate package (`dev.lalogo.psstext.test`). It drives the app with UI Automator, like a user. It also plays WhatsApp: it posts `MessagingStyle` notifications and writes `PTT-*.opus` files into the WhatsApp folder. Debug builds of the app accept its notifications as WhatsApp notifications (`data/Sources.kt`).
- The tests read the app database through `run-as` (debug builds only).
- The corpus (`e2e/corpus/`, `docs/CORPUS.md`) is in the debug assets of the app and of the test APK.
- E2E-WER runs inside the app through the debug-only `BenchmarkReceiver`. It compares the result with `e2e/baseline.json`. A model and language fails when its mean error is more than 0.05 above the baseline.

## Scenarios

| ID | Test | Checks |
|---|---|---|
| E2E-SHARE | `ShareE2ETest` | Share a clip, make a chat, transcript in the chat screen, notification. |
| E2E-AUTO, E2E-ATTRIB, E2E-GROUP | `AutoE2ETest.auto_attrib_group` | SAF grant through the picker, notification then file, file then notification, two chats in the same minute (confirmed), same duration (unconfirmed), group sender. |
| E2E-START | `AutoE2ETest.starts_at_once` | Time from the notification and the complete file to the start of the transcription, for a file 0.3 s, 2 s, 4 s and 8 s after the notification. A file that is written in two parts is transcribed whole. |
| E2E-SWAP | `AutoE2ETest.same_length_is_unconfirmed` | A note is transcribed for one chat, then an other chat sends a note of the same length: both are unconfirmed. A note of the same length 15 s later is confirmed. |
| E2E-BATTERY | `AutoE2ETest.battery_low_waits` | Low battery holds the job. The job runs after the battery is back. |
| E2E-QUEUE | `AutoE2ETest.queue_does_not_stall` | Low battery holds an automatic note, but a shared note is transcribed. A queued note that is in the trash when its request runs is transcribed after a restore. |
| E2E-WER | `WerE2ETest` | Canary download from the Models screen, every installed model on the corpus, WER, CER and RTF. |
| E2E-RESOLVE | `ResolveE2ETest` | Chat locked to Japanese with Whistle and Canary: `NEEDS_MODEL`, detail `ja`, notification offers Whisper. |
| E2E-SEARCH | `SearchE2ETest` | 56 queries on a fixture database: all operators, accents, punctuation, typos, edit (S1-S36). |
| E2E-TRANSLATE | `TranslateE2ETest` | Target language, translation on for one chat, language download, a note in airplane mode is translated. |
| E2E-BACKUP | `BackupE2ETest` | Backup through the SAF picker, clear data, restore, same rows. |
| E2E-NOTIFY | `NotifyE2ETest` | Play, Copy and Share actions, private visibility with a public version, app lock hides the text, lock screen after the app leaves. |
| E2E-NOTIFY-PLAY | `NotifyPlayE2ETest` | Play in the notification starts the media service with the app closed. Pause stops it and a second Play continues from the position. The end of the note stops the service and gives Play again. |
| E2E-NOTIFY-GROUP | `NotifyGroupE2ETest` | The queue notification names the contact of the running note. One group and one summary for each chat. The Start mode of the notification text cuts the text. |
| E2E-FORMATS | `FormatsE2ETest` | Share AMR (narrowband and wideband), M4A, MP3 and 3GP clips with the MIME types that senders give, also a generic type. A file with no audio opens no picker. The clips are in `e2e/corpus/formats/`. |
| H6 | `OrganizeE2ETest` | Delete with undo, restore from the Trash, edit the text, search the new word. |
| E2E-CLASSIFY | `ClassifyE2ETest` | Category pack download and presets. Kotlin tokenizer against Hugging Face IDs (`e2e/classify/tokens.json`). Precision and recall of the preset on `e2e/classify/corpus.json`. A matching note of a test category posts on the alert channel, shows blurred text, and a removed category adds a negative example. |
| E2E-LINKS | `LinksE2ETest` | A note text with a URL, a phone number, an email and a date shows links. A tap on the URL leaves the app. |
| E2E-A11Y | `A11yE2ETest` | Every clickable node has a label. Chat rows and notes give TalkBack custom actions. |
| E2E-SELECT | `SelectE2ETest` | A long press on a chat starts the selection, taps add chats, the selection bar shows. Merge puts the notes of all selected chats in the chat to keep. Three seeded chats, no transcription. |

## Known limits of the emulators

| Limit | Effect |
|---|---|
| The x86_64 emulators run the arm64 libraries through ARM translation. | RTF values are much higher than on a phone. |
| onnxruntime 1.23 and later crash under ARM translation (ENGINE-FAILURES.md E14). | sherpa-onnx is pinned to v1.12.29. |
| The ML Kit translation native code aborts under ARM translation on the API 31 image (T5). | E2E-TRANSLATE is skipped on API 31 with a reason in its report. It runs on API 36. |

## Demo data for UI review

`python scripts/seed-demo.py [serial]` replaces the chats, notes, transcripts, and tags of the debug app with fake data. It uses no audio and no real transcription. Use it for screenshots and design reviews only. The app must have run once on the device, so that Room has made the schema. Notes in the states QUEUED or RUNNING go to FAILED when the worker runs, because the audio files do not exist.
