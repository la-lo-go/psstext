<p align="center">
  <img src="docs/images/banner.png" alt="Psstext. Voice notes, already written, by AI models that run on your phone. Completely free." width="840">
</p>

<p align="center">
  <b>Psstext turns your WhatsApp voice notes into text, automatically.</b><br>
  The AI runs on your phone. No cloud, no account, no minute limit. Completely free.
</p>

<p align="center">
  <a href="#six-ai-models-zero-cloud">Models</a> ·
  <a href="#what-you-can-do">Features</a> ·
  <a href="#your-voice-notes-stay-yours">Privacy</a> ·
  <a href="#get-psstext">Get Psstext</a> ·
  <a href="#build">Build</a>
</p>

You are in a meeting, on the bus or in bed, and a voice note of four minutes arrives. Do not play it. Read it.

Psstext finds each new voice note, transcribes it on your phone and shows the text in a notification. You do not open an app, forward a message or press a button.

<p align="center">
  <img src="docs/images/home.png" alt="The chat list, with the text of the last voice note of each chat." width="32%">
  <img src="docs/images/models.png" alt="The Models screen, with Whistle and the models to download." width="32%">
  <img src="docs/images/player.png" alt="A chat with the player running. The current word is highlighted." width="32%">
</p>

## Why Psstext

- **Automatic.** A voice note arrives and its text follows. You set it up one time.
- **Local.** The speech models run on your phone, also in airplane mode. No audio and no text leave the device.
- **Completely free.** No subscription, no in-app purchases, no ads. Your phone does the work, so there are no minutes to buy.
- **Open source.** Read the code, build it, change it. The license is Apache 2.0.

## Six AI models, zero cloud

Whistle is included in the app and works from the first minute. Do you want more accuracy or more languages? Download a different model, also free. After the download, it works offline.

| Model | Languages | Download | Good for |
|---|---|---|---|
| **Whistle** | 7 | Included | A start with no download |
| **Canary 180M Flash** | 4 | 207 MB | Better text in English, Spanish, German and French |
| **Parakeet TDT 0.6B v3** | 25 | 670 MB | High accuracy in European languages |
| **Whisper base** | 99 | 161 MB | Many languages in a small download |
| **Whisper small** | 99 | 375 MB | Many languages, with more accuracy |
| **Whisper large-v3-turbo** | 100 | 1.0 GB | The most languages, with high accuracy |

You can use one model for all chats, or a different model and language for each chat. The Models screen measures the speed of each model on your phone.

## What you can do

**Read**
- See your notes by chat, like in WhatsApp. In groups, each note shows who sent it.
- Play the voice note, or copy or share its text, from the notification.
- Translate a chat on your phone. The original is one tap away.
- Get a summary of long notes, on phones with Gemini Nano (English, Japanese and Korean).

**Listen**
- Follow the voice word by word, and tap a word to go to it (with Whistle and Parakeet).
- Separate the speakers in a recording, with an optional download.

**Find**
- Search inside every voice note. Psstext also finds similar words when you make a typo.
- Use filters for precise results: `from:Ana since:7d "birthday cake"`, `dur:>60`, `lang:es`, `is:fav`.

**Organize**
- Pin chats, mark favorites, add tags, edit the text, and undo a delete from the Trash.
- Make your own categories. A model on your phone tags the notes that match.
- Export to text, Markdown, SRT or VTT. Make a backup and restore it.
- Lock the app with your fingerprint, your face or your screen lock.

Psstext also works with WhatsApp Business, with audio files that you share from other apps, and with a folder of call recordings. The app is in English and Spanish.

## Your voice notes stay yours

- **Your audio and text stay on your phone.** There is no Psstext server and no account.
- **Your files stay in their place.** Psstext reads the voice notes folder that you select. It does not copy the audio.
- **Your other messages are not kept.** Psstext uses notification access to know when a voice note arrives. It keeps the chat name and picture, the sender, the time and the duration. It never keeps the text of other messages.
- **The internet is for downloads.** Psstext downloads models and translation languages. The Google ML Kit library also sends technical data about its own use to Google, never your audio or your text.

Read the [privacy policy](docs/PRIVACY.md), or read the code.

## Get Psstext

Psstext is not on Google Play yet. Until then, you can [build it](#build) from this repository. Select **Watch** > **Custom** > **Releases** on GitHub to get a message when the first release is available.

You need a phone with Android 12 or later and a 64-bit ARM processor (`arm64-v8a`).

1. Give Psstext notification access.
2. Select the WhatsApp voice notes folder. Psstext opens the folder picker for you.
3. Wait for the next voice note, and read it.

Do you have an idea, or did you find a problem? [Open an issue](https://github.com/la-lo-go/psstext/issues). If Psstext saves you time, give it a star: it helps other people find it.

## Build

Requirements: JDK 17, Android SDK with NDK 27.2.12479018 and CMake 3.31.6.

```
./gradlew :app:assembleDebug
```

The first build downloads pinned binary inputs into `.deps/` and checks their SHA-256: the sherpa-onnx AAR, the Needle engine (`libneedle.a`, `needle.h`), the Whistle weights and the Silero VAD model.

Psstext uses Kotlin, Jetpack Compose and Material 3 Expressive. [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and Needle run the speech models.

- Plan: [`docs/PLAN.md`](docs/PLAN.md). Rules: [`AGENTS.md`](AGENTS.md). Risk spike: [`docs/H0-SPIKE.md`](docs/H0-SPIKE.md).
- Failure lists: `docs/*-FAILURES.md`. Test corpus: [`docs/CORPUS.md`](docs/CORPUS.md).

## Checks

```
./gradlew :app:detektComplexity
powershell -File scripts/e2e.ps1 -Api 36
powershell -File scripts/e2e.ps1 -Api 31
```

The E2E run writes its artifacts (JSON reports, screenshots) to `e2e-artifacts/<time>-api<level>/`.

## Release

See `docs/RELEASE.md`. Privacy policy: `docs/PRIVACY.md`.

## License

Apache-2.0. Model and data licenses: Settings > Licenses in the app, and `docs/CORPUS.md`.

Psstext is not affiliated with WhatsApp or Meta.
