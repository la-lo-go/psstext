# Plan: Psstext Android app (on-device transcription of WhatsApp voice notes)

Status: approved by the owner on 2026-10-05. Rules: `AGENTS.md`.

## 1. Context

The user gets WhatsApp voice notes. The user cannot always listen to them. Psstext reads each new voice note and writes it as text. All speech recognition runs on the device. No audio and no text leave the device.

Project folder: `C:\dev\psstext`. Package and application ID: `dev.lalogo.psstext`.

### 1.1 Competitor

[Unvoice](https://play.google.com/store/apps/details?id=de.kuatsu.unvoice) transcribes voice notes on the device with Whisper. The user must share each note by hand. The free tier has 5 minutes each month.

Psstext is different in three ways:
1. Automatic mode. The app transcribes each new voice note with no user action.
2. Faster and more accurate models than Whisper (Canary, Parakeet), and a choice of models.
3. No minute limit.

## 2. Research summary (speech models)

Device data comes from the [VoicePing Android benchmark](https://voiceping.net/en/blog/research-offline-speech-transcription-benchmark/) (Galaxy S10, 30 s clip, sherpa-onnx). RTF = processing time divided by audio time. Lower is better.

| Model | Size | RTF (S10) | Spanish WER | License | Role in Psstext |
|---|---|---|---|---|---|
| Cactus Whistle | 16.9 MB | not published | not published (claims better than Whisper Base on FLEURS average) | Apache-2.0 (Hugging Face card) | Bundled in the APK. Works on the first start. |
| Canary-180M-Flash, int8 | < 200 MB | not in benchmark, fast | 3.17 % MLS, 4.90 % Common Voice | CC-BY-4.0 | Suggested first download. Default after download. en, es, de, fr. Needs the source language. Translates en <-> es/de/fr. Max 40 s per pass. |
| Parakeet TDT 0.6B v3, int8 | ~670 MB | 0.09 | 3.45 % FLEURS, 4.39 % MLS | CC-BY-4.0 | High quality. 25 European languages. Detects the language. Punctuation. |
| Whisper base | ~160 MB | 0.13 | ~14.5 % MLS | MIT | 99 languages, low cost. |
| Whisper small | ~490 MB | 0.41 | ~9.1 % MLS | MIT | 99 languages. |
| Whisper large-v3-turbo | ~1 GB | 0.60 | ~4-6 % | MIT | 99 languages, best non-European quality, slow. |

Rejected:
- Moonshine non-English models: non-commercial license.
- SenseVoice: no Spanish.
- Qwen3-ASR, Omnilingual: too slow or too large on phones.
- ML Kit GenAI Speech Recognition: alpha, file input must arrive at real-time rate, advanced mode only on Pixel 10 and 11.
- whisper.cpp: about 51 times slower than sherpa-onnx for the same model in the benchmark.

Important: benchmark WER uses clean audio. Voice notes have noise and slang. Measure real quality with the E2E corpus (section 11).

Sources: [Parakeet v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3), [Canary-180M-Flash](https://huggingface.co/nvidia/canary-180m-flash), [sherpa-onnx Canary int8](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8), [Whistle](https://cactuscompute.com/blog/whistle), [Whistle weights](https://huggingface.co/Cactus-Compute/whistle), [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), [ML Kit GenAI Speech](https://developers.google.com/ml-kit/genai/speech-recognition/android).

## 3. Product decisions

| Topic | Decision |
|---|---|
| Distribution | Google Play compliant from the start. Publish first on GitHub. Play later. |
| License | Apache-2.0. |
| Android | `minSdk 31` (Android 12). |
| UI languages | English (base) and Spanish. |
| Sources | WhatsApp (`com.whatsapp`) and WhatsApp Business (`com.whatsapp.w4b`). One data list of two entries. Connect Business only when it is installed. |
| Detection | The user grants the voice notes folder once (SAF). A WhatsApp notification starts a folder scan. The app also scans when it comes to the front. Manual share-in always works. |
| Own sent notes | Do not transcribe them. |
| Chat attribution | Match each new file to a WhatsApp notification by time and duration. No `READ_CONTACTS`. If the match is not certain, mark the note "unconfirmed". The user confirms or changes the chat with one tap. A shared note asks for the chat. |
| Groups | Organize by chat, as WhatsApp does. In a group, each note shows the sender. |
| Automatic mode | On for all chats by default. The user can turn it off for each chat. |
| Battery | One setting with three values: "Now", "Now, except low battery" (default), "Only while charging". Manual share-in always runs now. |
| Audio file | Do not copy it. Keep the URI only. If WhatsApp deletes the file, keep the text and disable play. |
| Engines | sherpa-onnx (downloadable models) and Whistle (bundled). |
| Default model | Whistle at first. The welcome flow suggests the Canary download (Wi-Fi only). After the download, Canary becomes the default. |
| Model catalog | One `catalog.json` file in `assets/`. It changes only with an app release. Downloads come from Hugging Face. |
| Model tags | Language (languages, language detection), text quality (punctuation and capitals, word timestamps), cost (download size, RAM, speed measured on this phone), extras (translation, license). The model list filters by these tags with chips. |
| Model per chat | Optional. |
| Model resolution | Section 6.4. |
| Language | Global setting "Automatic" by default. A chat can lock a language. Section 6.5. |
| Translation | ML Kit Translation, on the device. Only for chats where the user turns it on. Target: one global setting (default: phone language). Do not translate when the audio is in the target language. Show the translation. Show the original below it, folded. |
| Notification | One notification for each note, silent, grouped by chat. It shows the full text (expandable) and the actions Play, Copy and Share. On the lock screen it shows only "New transcription from <chat>". The user can mute notifications for each chat. |
| Search | Twitter-like search. Section 8. |
| Organize | Pin chats, favorite notes, archive chats, Trash with undo, user tags. No read/unread state. |
| Categories | A user tag can be a category: the classifier adds it to notes that match. Preset: Sad. Each category has a description, examples, a sensitivity, and the actions "alert with sound" and "hide the text". Engine: multilingual-e5-small embeddings on every phone (downloadable pack, MIT). Gemini Nano checks unclear notes when the app is in the foreground, on phones with AICore. Failure list: `docs/CLASSIFY-FAILURES.md`. |
| Smart links | Dates, addresses, phone numbers, emails and URLs in a transcript open the calendar, Maps, the dialer, mail or the browser. The system `TextClassifier` runs on the device. Failure list: `docs/LINKS-FAILURES.md`. |
| Extras | Player with the current word highlighted, re-transcribe, edit text, export and backup, app lock, summary of long notes, statistics. |
| Navigation | Home is the chat list with a search bar on top. A chat opens its notes. On large windows, list and chat show side by side. Models, Tags, Archive, Trash, Statistics, and Settings open from the top bar menu. No bottom navigation bar. |

## 4. Stack

| Area | Decision |
|---|---|
| Build | JDK 17, Gradle 9.5, AGP 9.3, built-in Kotlin, Kotlin DSL, version catalog. Copy the versions from `C:\dev\lensfx\gradle\libs.versions.toml` and `C:\dev\PassAndroid\gradle\libs.versions.toml`. |
| SDK | `minSdk 31`, `compileSdk 37`, `targetSdk 36`. |
| UI | Compose BOM `2026.08.00`, Material 3 `1.5.0-alpha27` (pinned), Material 3 Adaptive `1.3.0`, Navigation 3 `1.1.x`. App-owned Material Symbols vector drawables. Do not use `material-icons-extended`. |
| Theme | `MaterialExpressiveTheme`, `MotionScheme.expressive()`. Use the same shape set as LensFX: 12, 20, 28 dp. Theme manager from PassTick: theme mode (system, light, dark), dynamic colors (on by default), accent seed and palette style (MaterialKolor, used when dynamic colors are off), pure black for OLED. The app gives the theme mode to the system with `UiModeManager.setApplicationNightMode`, so the splash screen and the window background follow it. |
| DI | Koin. |
| Database | Room with an FTS4 table and a trigram table (section 8). |
| Settings | DataStore Preferences. |
| Jobs | WorkManager. Long jobs call `setForeground`: type `dataSync` on API 31-34, type `mediaProcessing` on API 35+. |
| Audio decode | `MediaExtractor` and `MediaCodec` (Opus in Ogg). Output: PCM float, 16 kHz, mono. |
| Speech | sherpa-onnx Android library. Silero VAD from sherpa-onnx cuts long audio. Cactus Whistle through its C++ engine and JNI. |
| Translation | ML Kit Translation. |
| Summary | ML Kit GenAI Summarization (Gemini Nano through AICore). Only on supported devices. ML Kit GenAI runs only while the app is the top foreground app: summaries of notes that come in the background are made when the app opens. |
| Categories | ONNX Runtime 1.17.1 (the same version as in sherpa-onnx) with multilingual-e5-small. ML Kit Prompt API (Gemini Nano) for the check of unclear notes and the optional summary of grouped notifications. |
| App lock | `androidx.biometric`, `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`. |
| Lint | Detekt complexity rules. Copy `C:\dev\lensfx\config\detekt-complexity.yml` and the `detektComplexity` task. |
| E2E | Compose UI tests and UI Automator on the emulator. One command: `scripts/e2e.ps1` (copy the LensFX pattern). |

## 5. Permissions and privacy

| Permission | Why |
|---|---|
| Notification listener access (special access) | Start a scan when a voice note arrives. Read the chat name, sender, time, and duration. |
| `POST_NOTIFICATIONS` | Show the transcription notification. |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Download models and translation languages only. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PROCESSING` | Long transcription and model downloads. |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | Play a voice note from its notification. |
| `USE_BIOMETRIC` | App lock. |
| SAF tree grant (not a manifest permission) | Read the WhatsApp voice notes folder. |

Privacy rules:
- From a WhatsApp notification, keep only data of voice-note messages: chat name, group flag, sender, post time, duration text, avatar. Never store the text of other messages.
- Delete unused notification hints after 24 hours.
- When the app lock is on, notifications never show the transcript text.
- No analytics. No crash reporter. No network call except downloads.

## 6. Core flows

### 6.1 Onboarding
1. Explain the app in one screen.
2. Ask for notification listener access (system settings screen).
3. Open the SAF folder picker with `EXTRA_INITIAL_URI` at `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes`. Take a persistable read permission. Repeat for WhatsApp Business if it is installed.
4. Ask for `POST_NOTIFICATIONS`.
5. Suggest the Canary download. The user can skip it.

Verify the folder paths in H0. Do not hard-code them in more than one place.

### 6.2 Ingest (automatic mode)
1. `WaNotificationListener.onNotificationPosted` receives a notification from a source package.
2. The parser reads `MessagingStyle` extras. If a message is a voice note, save a `NotificationHint` (chat key, chat title, group flag, sender, post time, duration).
3. Enqueue a unique `ScanWorker` (policy `APPEND_OR_REPLACE`, no delay). It waits for the file (`docs/INGEST-FAILURES.md` I7, I20).
4. `ScanWorker` lists the newest subfolders of each granted tree. It finds files with no `VoiceNote` row (key: SAF document ID).
5. For each new file: read the duration, run the attribution (6.3), insert a `VoiceNote` row with status `QUEUED`, and enqueue a `TranscribeWorker`.
6. The app also runs `ScanWorker` when it comes to the front. This finds notes from missed notifications.

Skip a file when the chat has automatic mode off. Keep the row with status `SKIPPED`. The user can tap "Transcribe".

### 6.3 Chat attribution
- Candidate hints: same source app, post time within a window around the file time, not yet used.
- Score each candidate by time distance and duration difference (notification duration text vs file duration, 1 s tolerance).
- One clear best candidate: attribution `CONFIRMED`.
- Two or more close candidates, or none: attribution `UNCONFIRMED`. Use the best candidate if one exists. Else use no chat.
- A file with no hint and no notification is possibly a sent note. Verify in H0 how sent notes look on disk. Exclude them by folder if WhatsApp separates them. Else exclude files with no hint in a window.
- User confirm or change sets attribution `MANUAL`.

### 6.4 Model resolution
For each note, in this order:
1. The model locked on the chat, when it is downloaded.
2. The default model, when it supports the language.
3. Another downloaded model that supports the language. Prefer the best measured quality-speed rank. Show "Used <model>" on the note.
4. No model: set status `NEEDS_MODEL`. The notification offers the download of a model that supports the language.

"Language" here is the chat language lock, else the global language, else unknown. An unknown language accepts any model with language detection.

### 6.5 Language
- Global setting: "Automatic" (default) or one fixed language.
- Chat setting: "Use global" (default) or one fixed language.
- "Automatic" with a model that detects the language: let the model detect it.
- "Automatic" with a model that needs the language (Canary): use the phone language.

### 6.6 Transcription job
1. Apply the battery setting as WorkManager constraints (`setRequiresBatteryNotLow`, `setRequiresCharging`). A job that waits for the battery stays in its own chain and does not hold the others (`docs/ENGINE-FAILURES.md` Q3). Share-in jobs use expedited work with no constraints.
2. Decode the file to PCM 16 kHz mono.
3. If the audio is longer than the model limit (`maxChunkSec` in the catalog), cut it with Silero VAD at pauses.
4. Run the engine. Join the chunks. Keep word timestamps when the model gives them.
5. Save the transcript, the detected language, the model ID, and the processing time.
6. If the chat has translation on and the language is not the target: translate with ML Kit. Save the translation.
7. If the note is longer than 60 s and the summary feature is available: save a summary.
8. Post the notification, unless the chat is muted.

Load one engine at a time. Release the model before you load a different one. Keep the loaded model in memory for 2 minutes after the last job, then release it.

### 6.7 Share-in
- Accept `ACTION_SEND` and `ACTION_SEND_MULTIPLE` with `audio/*` (WhatsApp shares Opus as `audio/ogg`) and `application/ogg`. Other apps share their own audio: a call recorder such as Cube ACR gives `.amr`. The platform decodes AMR (narrowband and wideband), AAC, MP3, 3GP and more. The decoder resamples to 16 kHz.
- A recorder can give a weak type. The manifest also accepts `application/octet-stream`, `video/3gpp`, `video/3gpp2` and `video/mp4`. For these types the app checks that the file has an audio track. A file with no audio track opens no picker: a message says "Psstext reads audio files only." (docs/INGEST-FAILURES.md I60 to I67).
- Ask for the chat with the chat picker: list of known chats, a new chat name, or "Unassigned".
- Transcribe now (expedited work). Open the note when it is done.

### 6.8 Notification
- Channel "Transcriptions": low importance (silent).
- Group key: chat ID, so one contact is one group. One summary notification for each group: the chat title, the count, and one line for each note ("Sender: start of text"), at most 5.
- Style: `BigTextStyle`. Setting "Notification text": the full text (default) or the start (100 characters, cut at a word). Translation first when present. Copy and Share always use the full text.
- `VISIBILITY_PRIVATE` with a public version: "New transcription from <chat>". With the app lock on, no notification shows the transcript.
- Action Play: a foreground service (`mediaPlayback`) plays the note with no screen. The action changes to Pause. See `docs/PLAYER-FAILURES.md` P20 to P32.
- Action Copy: a broadcast receiver writes to the clipboard.
- Action Share: `PendingIntent.getActivity` with a chooser intent. Do not start an activity from a receiver (Android 12 trampoline rule).
- Tap: open the note in the app.
- Queue notification (channel "Background work"): "Transcribing 2 of 5" with the chat of the running note under it (and the sender in a group). No name for a muted chat or a note with no chat. The lock screen shows the progress only.

## 7. Model catalog

`assets/catalog.json`, one entry for each model:

```json
{
  "id": "canary-180m-flash-int8",
  "name": "Canary 180M Flash",
  "engine": "sherpa-onnx",
  "kind": "canary",
  "files": [{ "path": "encoder.int8.onnx", "url": "https://huggingface.co/...", "sha256": "...", "bytes": 0 }],
  "ramMb": 400,
  "languages": ["en", "es", "de", "fr"],
  "detectsLanguage": false,
  "punctuation": true,
  "wordTimestamps": false,
  "translates": ["en<->es", "en<->de", "en<->fr"],
  "license": "CC-BY-4.0",
  "maxChunkSec": 40
}
```

Fill the real values in H4 from the model cards. Put "unknown" tags as false until H0 or H4 measures them.

Rules:
- Download the listed files one by one. Do not use archives (no tar.bz2 extraction).
- Download on unmetered networks by default. The user can override for one download.
- Resume with HTTP `Range`. Check SHA-256. Delete a bad file and show an error.
- Store models in `filesDir/models/<id>/`.
- After a download, run a bundled 10 s clip. Save the measured RTF. Show it as "Speed on this phone".
- The Models screen shows tag chips. Chips filter the list. The user sets the default and deletes models there.
- Whistle has a catalog entry with `"bundled": true`. The user cannot delete it.

## 8. Search

### 8.1 Normalization
Store a normalized copy of each transcript, translation, and summary: lower case, Unicode NFD, no diacritics, punctuation replaced by spaces, one space between words. Apply the same function to the query. Do not depend on the SQLite tokenizer for accents.

### 8.2 Query syntax (one parser)
| Input | Meaning |
|---|---|
| `word word` | All words, any order. Each word is also a prefix (`cumple` finds `cumpleaños`). |
| `"exact phrase"` | Phrase match on normalized text. |
| `-word`, `-"phrase"` | Exclude. |
| `a OR b` | Either term. |
| `from:Ana` | Sender (groups) or chat name. |
| `in:"Family"` | Chat name. |
| `since:2026-10-01`, `until:2026-10-05` | Date range (inclusive, local time zone). Also `since:today`, `since:7d`. |
| `time:08:00-12:00` | Time of day. |
| `dur:>60`, `dur:<30` | Audio duration in seconds. |
| `lang:es` | Detected language. |
| `model:canary` | Model used. |
| `tag:work` | User tag. |
| `is:fav`, `is:translated`, `is:unconfirmed`, `is:failed`, `is:edited` | Flags. |

Filter chips and typed operators are the same data. A chip adds its operator to the query text. Edits in the text update the chips. Operator names are English in all UI languages.

### 8.3 Execution
- Compile text terms to plain FTS4 `MATCH` terms. Do exclusion and `OR` with SQL set operations. Do not depend on the FTS enhanced query syntax.
- Compile operators to SQL `WHERE` clauses on the note and chat tables.
- Sort by date, newest first. Group results by chat. Highlight hits.

### 8.4 Similar results
- Keep a vocabulary table of normalized words and a table of their trigrams.
- When the exact search has no results, find words that share trigrams with each query word. Keep words with edit distance 1 or 2, or with the same Spanish phonetic key (b = v, ll = y, silent h, c/z/s before e and i).
- Show them under "Similar results".

## 9. Data model (Room)

| Entity | Fields |
|---|---|
| `Chat` | id, source, key, title, isGroup, avatarPath, pinned, archived, autoOn, muted, languageLock, modelLock, translateOn |
| `VoiceNote` | id, chatId (nullable), sender, documentId, uri, receivedAt, durationMs, status (`QUEUED`, `RUNNING`, `DONE`, `FAILED`, `NEEDS_MODEL`, `SKIPPED`), attribution (`CONFIRMED`, `UNCONFIRMED`, `MANUAL`), favorite, trashedAt, fileMissing |
| `Transcript` | noteId, text, normText, language, modelId, wordsJson, edited, translation, normTranslation, translationLanguage, summary, processingMs, createdAt, previousText (one undo level) |
| `TranscriptFts` | FTS4 over normText, normTranslation, summary |
| `Word`, `Trigram` | Vocabulary for similar results |
| `Tag`, `NoteTag` | User tags. A tag with `auto` on is a category (description, sensitivity, alert, hide). A note tag has a source (USER, AUTO, CHECKED), a score and an unclear flag. |
| `TagExample` | Positive and negative example phrases of a category |
| `NoteEmbedding` | Cached embedding of each note, for a fast reclassify |
| `NotificationHint` | id, source, chatKey, chatTitle, isGroup, sender, postedAt, durationMs, usedByNoteId |
| `InstalledModel` | modelId, bytes, measuredRtf, installedAt |

## 10. Screens

| Screen | Content |
|---|---|
| Onboarding | Section 6.1. |
| Home | Expressive search bar. Filter chips. Pinned chats, then other chats (last note time, last text line, count of notes that need action). Top bar menu: Models, Tags, Archive, Trash, Statistics, Settings. Action "Transcribe a file" (SAF open document). |
| Chat | Notes, newest last, like a chat. Each note: time, duration, status, sender (groups), text, folded original (when translated), summary (long notes), player. Actions: copy, share, favorite, tags, edit, re-transcribe (model and language), move to another chat, delete. Banner on unconfirmed notes: "From <chat>?" with Confirm and Change. Chat settings sheet: automatic mode, mute, language lock, model lock, translation. |
| Search | Results grouped by chat, hits highlighted, "Similar results" section. |
| Models | Tag chips, model cards (tags, size, RAM, speed on this phone, license), download with progress, set default, delete. |
| Settings | Expressive segmented groups. Default model, global language, translation target, battery mode, appearance (theme mode as a connected button group, dynamic colors, accent, palette style, pure black), Wi-Fi only downloads, app lock, pause other audio, export, backup, restore, licenses. |
| Statistics | Minutes transcribed, estimated time saved, notes per chat. |
| Tags, Archive, Trash | Lists. Trash has restore and "Empty Trash" with confirmation. Each tag opens a category sheet: automatic detection, description, examples, sensitivity, alert, hide, and a test field. |

Design rules (from `C:\dev\PassAndroid\docs\research\material-3-expressive-2026.md`):
- Expressive motion for hero changes only. Standard motion for list actions and settings.
- Determinate wavy progress for downloads. Small `LoadingIndicator` for a running transcription.
- Status uses text or an icon together with color.
- Swipe actions also exist in a menu and as accessibility custom actions.
- Use `NavigableListDetailPaneScaffold` for Home and Chat.
- Phone at the ear: the note plays on the earpiece and the screen is off. Away from the ear, the note pauses (`docs/PLAYER-FAILURES.md` P40 to P47). Setting "Pause other audio" (off by default): music pauses while a note plays.
- Player: highlight the current word when `wordsJson` exists. A tap on a word moves playback to it. Without timestamps, show a plain seek bar.

## 11. Testing (E2E only)

### 11.1 Corpus
- `tools/fetch_corpus.py` downloads about 20 public clips from FLEURS (CC-BY-4.0) and Common Voice (CC0): Spanish, English, German, French, Italian, Portuguese, Japanese.
- It converts each clip like WhatsApp: Ogg Opus, mono, 16 kHz.
- It writes `manifest.json` with the reference text, language, and license of each clip.
- Commit the corpus (small files). Keep the license list in `docs/CORPUS.md`.

### 11.2 Emulator harness
- `scripts/e2e.ps1` starts the emulator, runs `connectedDebugAndroidTest`, and pulls artifacts to `e2e-artifacts/<timestamp>/`. Run on API 31 and API 36 images.
- Grant notification access with `adb shell cmd notification allow_listener dev.lalogo.psstext/<listener class>`.
- Push corpus files to the WhatsApp folder path on the emulator with `adb push`.
- Grant the SAF tree once with UI Automator.
- The debug build adds the test package to the source list. The test package posts `MessagingStyle` notifications that copy the WhatsApp format (captured in H0).

### 11.3 Scenarios
| ID | Scenario | Artifact |
|---|---|---|
| E2E-SHARE | Share a clip. Pick a chat. Check text and notification. | JSON, screenshots |
| E2E-AUTO | Post a notification, push the file. Check the note in the correct chat. | JSON |
| E2E-ATTRIB | Two chats post voice notes in the same minute. Check confirmed and unconfirmed states. | JSON |
| E2E-GROUP | Group notes show the sender. | JSON, screenshots |
| E2E-WER | Run each installed model on the corpus. Compare with `e2e/baseline.json`. Fail on a regression. | JSON with WER, CER, RTF per clip and model |
| E2E-RESOLVE | Chat locked to Japanese with only Canary installed. Check `NEEDS_MODEL` and the download offer. | JSON |
| E2E-SEARCH | Load a fixture database. Run a table of queries (all operators, accents, punctuation, typos). Compare result IDs. | JSON |
| E2E-TRANSLATE | Translation in airplane mode after the language download. | JSON |
| E2E-BATTERY | `adb shell dumpsys battery` sets low level. Check the queue waits. | JSON |
| E2E-BACKUP | Backup, clear data, restore. Compare database rows. | JSON |
| E2E-NOTIFY | Copy and Share actions. Lock screen version. App lock hides text. | JSON, screenshots |
| E2E-A11Y | TalkBack labels and custom actions on main screens. | JSON |

### 11.4 Failure lists
Before the code of each isolated system, write `docs/<AREA>-FAILURES.md`. Areas and first known failures:

- `INGEST`: SAF grant lost or revoked. Folder renamed by a WhatsApp update. New week subfolder. File still in write when the scan runs. Notification arrives before or after the file. Notification listener disconnected by the system. Duplicate notifications (update of the same message). Sent notes in the same folder.
- `ATTRIBUTION`: Two chats in the same second. Notification text format differs by locale or WhatsApp version. Duration text missing. Group summary notification ("5 new messages"). Chat renamed. User has WhatsApp notifications off.
- `DECODE`: Corrupt Opus file. Zero length file. Very long note (10 min or more). Sample rate not 16 kHz. Decoder not available.
- `ENGINE`: Out of memory with a large model on a small phone. Native crash. Model files missing or partial. Language not supported. Empty result. Chunk joins cut words.
- `DOWNLOAD`: No network. Metered network. Partial file. Bad SHA-256. Storage full. Server returns HTML.
- `SEARCH`: Empty query. Unbalanced quotes. Bad date. Operator with no value. Only exclusions. FTS reserved characters in input.
- `TRANSLATE`: Language model not downloaded. Source equals target. Detected language not supported by ML Kit.
- `BACKUP`: Old backup version. Partial file. Restore over existing data.
- `NOTIFY`: `POST_NOTIFICATIONS` denied. Channel disabled by the user. Many notes at the same time.

### 11.5 Complexity
Run `./gradlew detektComplexity` at the end of each milestone. Fix code until it passes.

## 12. Milestones

Each milestone ends with: its E2E scenarios pass, the complexity lint passes, artifacts exist in `e2e-artifacts/`.

| ID | Content | Exit condition |
|---|---|---|
| H0 | Risk spike on a physical phone. Small throwaway code. Write `docs/H0-SPIKE.md`. Check: (1) SAF picker accepts `Android/media/com.whatsapp/...` on Android 12, 14, 15, 16; (2) exact WhatsApp and Business folder paths and how sent notes are stored; (3) voice-note `MessagingStyle` extras in private chats and groups, in Spanish and English; (4) time gap between notification and file write; (5) Opus decode on API 31; (6) how to add sherpa-onnx to Gradle without a remote build script; (7) Whistle engine on Android arm64 through JNI, its RTF, its license; (8) ML Kit Translation offline after download. | Go or no-go for each item. Plan changes noted. |
| H1 | Project setup: Gradle, version catalog, Koin, Room, DataStore, theme, Navigation 3 shell, Detekt task, E2E harness, corpus script. | E2E harness runs one empty test and writes an artifact. |
| H2 | Share-in, decode, Whistle engine, transcript save, Chat screen (basic), notification. | E2E-SHARE, E2E-NOTIFY (basic). |
| H3 | Onboarding, SAF grant, notification listener, scan, attribution, groups, automatic mode, battery setting. | E2E-AUTO, E2E-ATTRIB, E2E-GROUP, E2E-BATTERY. |
| H4 | sherpa-onnx engine, catalog, Models screen with tag chips, downloads, speed measure, VAD chunks, model resolution, language rules, model per chat. | E2E-WER, E2E-RESOLVE. |
| H5 | Search: normalization, parser, FTS4, operators, chips, similar results. | E2E-SEARCH. |
| H6 | Organize: pin, favorites, archive, Trash, tags, edit, re-transcribe, move note. | E2E scenarios for Trash undo and edit search. |
| H7 | Translation for each chat. | E2E-TRANSLATE. |
| H8 | Player with word highlight, export, backup and restore, app lock, summary, statistics. | E2E-BACKUP, E2E-NOTIFY (app lock). |
| H9 | Polish: accessibility, adaptive layouts, R8 release build, privacy policy, store texts, physical phone check. | E2E-A11Y. Release build installs and runs on a physical phone. |

## 13. Open items (resolve in H0 or later)
- Exact WhatsApp folder layout and how sent notes are stored.
- Whistle Android integration effort and real quality on voice notes. If it fails, bundle no model and require the Canary download in onboarding.
- sherpa-onnx support for word timestamps for each model kind. Set `wordTimestamps` from real output.
- ML Kit GenAI Summarization languages and devices. Hide the feature where it is not available.
- Google Play release: the steps, the Play Console answers and the open checks are in `docs/RELEASE.md`. The demo video is not recorded.

## 14. Handoff
1. Open a new chat with the working directory `C:\dev\psstext`.
2. Read `AGENTS.md` and this plan.
3. Start H0. Do not write app code before H0 is complete.
