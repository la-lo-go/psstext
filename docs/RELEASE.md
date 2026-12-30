# Release to Google Play

The tools come from the PassTick and Priceverter projects of the owner. Requirements checked on 2026-12-26.

## 1. Upload key

Gradle signs the release with the upload key when all four values exist. Else the bundle is unsigned.
The values come from the git-ignored `keystore.properties` file in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), or from `PSSTEXT_KEYSTORE_FILE`, `PSSTEXT_KEYSTORE_PASSWORD`, `PSSTEXT_KEY_ALIAS` and `PSSTEXT_KEY_PASSWORD`.

Make a new key for Psstext, one time. `keytool` asks for the password:

```
keytool -genkeypair -v -keystore psstext-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Do not commit the key. Keep a copy outside this computer. Google Play App Signing keeps the app signing key, so Google can reset a lost upload key.
`-PlocalReleaseSign=true` signs with the debug keystore, for local checks only. Google Play refuses that key.

## 2. Build

1. Increase `versionCode` and `versionName` in `app/build.gradle.kts`. The first release keeps `1` and `0.1.0`.
2. Write `fastlane/metadata/android/<language>/changelogs/<versionCode>.txt` for `en-US` and `es-ES` (500 characters or less).
3. Run `./gradlew :app:bundleRelease`. Output: `app/build/outputs/bundle/release/app-release.aab`.
4. Install the release build on a physical phone and do the checks of section 6.

## 3. First release, by hand

The Google Play API cannot create an app.

1. In Play Console, create the app: name `Psstext`, default language `en-US`, app, free.
2. Fill in "App content" with the answers of section 5.
3. Upload the first bundle to the internal testing track. Accept Play App Signing.
4. In "Users and permissions", give the service account release access to Psstext.

## 4. Next releases

The service account key is a JSON file outside the repository. Give its path in `PSSTEXT_PLAY_JSON_KEY` or `--json-key`. PassTick and Priceverter use the same scheme.

```
uv run tools/play/publish.py --check      # local files only
uv run tools/play/publish.py              # validates in Google Play, then discards the edit
uv run tools/play/publish.py --upload     # sends the listing and a draft release
```

The default track is `internal`. Use `--track alpha` for the closed test. The release stays a draft until you roll it out in Play Console.

A personal developer account made after 2023-11-13 needs a closed test before production: 12 testers or more, opted in for 14 days in a row ([source](https://support.google.com/googleplay/android-developer/answer/14151465)).

## 5. Answers for Play Console

| Item | Answer |
|---|---|
| Privacy policy | https://github.com/la-lo-go/psstext/blob/main/docs/PRIVACY.md. The page must be public. The app opens the same page from Settings > About. |
| Ads | No. |
| App access | All functions work with no account. Reviewers can share an audio file to Psstext: they do not need WhatsApp. |
| Target audience | 18 and over. Not made for children. |
| News, health, finance, government | No. |
| Content rating | Utility. No user interaction, no shared location, no purchases. |
| Target API level | 36. Google Play requires 36 since 2026-08-31 ([source](https://support.google.com/googleplay/android-developer/answer/11926878)). |

### Data safety

Audio, transcripts and notification data stay on the phone, so they are not "collected". ML Kit sends technical data to Google, and data that a library sends counts as collected ([source](https://support.google.com/googleplay/android-developer/answer/10787469)). Declare, from the [ML Kit disclosure](https://developers.google.com/ml-kit/android-data-disclosure):

| Data type | Collected | Shared | Purpose |
|---|---|---|---|
| App info and performance > Diagnostics | Yes | No | Analytics |
| App activity > App interactions | Yes | No | Analytics |
| Device or other IDs | Yes | No | Analytics |

Encrypted in transit: yes. Collection is required (the user cannot turn it off). The mapping to data types is our reading: ML Kit gives no mapping. Read the ML Kit page again before you send the form.

### Notification access

Google Play has no separate form for `NotificationListenerService` in the pages that we read. The User Data policy applies: a clear disclosure in the app directly before the request. The first onboarding card has this text. Use this explanation if the review asks:

> Psstext uses NotificationListenerService for its core feature: automatic transcription of voice notes that the user receives in WhatsApp. When a WhatsApp notification of a voice note arrives, Psstext keeps the chat name, sender, time, duration and chat picture, then transcribes the matching file from the folder that the user selected. Psstext ignores the notifications of all other apps and never stores message text. All processing is on the device. The access is optional: the user can share audio files to Psstext without it.

### Foreground services

Each type needs a description and a video link ([source](https://support.google.com/googleplay/android-developer/answer/13392821)). The video must show that the user starts the task.

| Type | Use in Psstext | Use case in the form |
|---|---|---|
| `dataSync` | Download of a speech model that the user selects. | Network transfer: download. |
| `dataSync` (Android 14 and earlier), `mediaProcessing` (Android 15 and later) | Transcription. | Media transcoding, or local processing. See the risk below. |
| `mediaPlayback` | Playback of a voice note. The user taps Play in the notification. | Media playback. |

**Known risk, accepted by the owner (2026-12-26).** Google lists `mediaProcessing` for the conversion of media files to other formats, and local `dataSync` only for tasks that the user starts. Psstext also starts this service for automatic transcriptions. The owner keeps it: the progress notification and long jobs are too useful. Do not hide the automatic use in the form. Use this explanation:

> Psstext converts voice notes to text on the device. The user turns this on: the user gives notification access and selects the voice notes folder. The user can also start a transcription by hand, with "Transcribe again" or by sharing an audio file. The service runs only while a transcription is in progress and shows a notification with the progress. If the system interrupts it, the user waits longer for the text or a long voice note does not finish.

In the video, show a transcription that the user starts (share-in), its notification, and the end of the service.

If Google refuses it: use `dataSync` for all transcriptions, start the service only for user requests, and remove `FOREGROUND_SERVICE_MEDIA_PROCESSING`. Automatic jobs already run without the service when Android refuses it (docs/ENGINE-FAILURES.md Q9), but with no progress notification, and the system can stop a long job.

## 6. Checks before the first upload

- [ ] The repository or the policy page is public. Open the link in a private window.
- [ ] Update from an older version with data, and restore of an old backup, on an emulator or a phone. The tests of the preset removal did not run on a device.
- [ ] App lock, rotation and landscape on a physical phone. Tested on an emulator only.
- [ ] Release build on a physical phone: automatic note, share-in, model download, translation.
- [x] 2 to 8 phone screenshots with demo data, in `phoneScreenshots/`.
- [ ] Video: share-in, transcription, model download, notification access.
- [ ] `uv run tools/play/publish.py --check` passes.
