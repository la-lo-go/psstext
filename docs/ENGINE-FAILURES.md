# Decode and engine failures

Scope: `audio/` (decode, VAD chunks), `engine/` (Whistle, sherpa-onnx, model resolution) and `work/` (transcription job).
Plan: `docs/PLAN.md` sections 6.4, 6.5, 6.6. The failure kind goes to `VoiceNote.detail`. The Chat screen shows it as text with the status.

## Decode

| ID | Failure | Required behavior |
|---|---|---|
| D1 | Corrupt Opus file. | `MediaExtractor` or `MediaCodec` throws. Status `FAILED`, detail `corrupt`. |
| D2 | Zero length file, or no audio track. | Status `FAILED`, detail `empty`. |
| D3 | File deleted by WhatsApp, or SAF grant lost. | Status `FAILED`, detail `missing`, `fileMissing = true`. Keep an earlier transcript. Play is disabled. |
| D4 | Very long note (10 min or more). | Decode up to 30 min (about 115 MB of PCM). Longer: `FAILED`, detail `too_long`. Long jobs run as a foreground service. |
| D5 | Sample rate not 16 kHz (Opus decoders give 48 kHz), or stereo. | Mix to mono. Box-filter decimation to 16 kHz. |
| D6 | No decoder for the MIME type. | `FAILED`, detail `no_decoder`. |
| D7 | Decoder stops with no end-of-stream flag. | Stop after 5 s with no output. Use the samples decoded so far. |
| D8 | Shared URI grant ends before the job runs. | The share job is expedited and runs at once in the same process. If it fails: `FAILED`, detail `missing`. |

## Engine

| ID | Failure | Required behavior |
|---|---|---|
| E1 | Out of memory with a large model on a small phone. | Catch `OutOfMemoryError` at load and at decode. `FAILED`, detail `memory`. Release the model. |
| E2 | Native crash (the process stops). | Before each native call, write a crash marker (note ID, model ID) with a synchronous commit. At the next start, a marker that is still there means a crash: `FAILED`, detail `engine_crash`. The job does not run again in a loop. |
| E3 | Model files missing or partial. | `SherpaEngine` checks each file size. `FAILED`, detail `model_files`. The Models screen shows the model as not installed. |
| E4 | Language not supported by any installed model. | Status `NEEDS_MODEL`, detail = language code. Notification offers the smallest model that supports the language. |
| E5 | Empty result (silence, noise). | Status `DONE` with empty text. The Chat screen shows "No speech found". |
| E6 | Chunk joins cut words. | Cut at VAD pauses. With no speech segments, cut at fixed points (known limit). |
| E7 | Two jobs at the same time. | `EngineHost` holds one model and serializes calls with a mutex. A call for another model releases the current model first. |
| E8 | Model stays in memory. | Release 2 min after the last call. Whistle cannot unload (engine limit). It costs about 17 MB. |
| E9 | Whistle native library missing on the device ABI. | The APK ships arm64-v8a only. x86_64 emulators run it through ARM translation. |
| E10 | Canary needs the source language. | Use the chat or global language. Else use the phone language (6.5). If Canary does not support it, the resolver skips Canary. |
| E11 | Engine returns no language. | Use the requested language. Else ML Kit language identification on the text. Else no language. |
| E12 | Model deleted while a job uses it. | The delete waits for the engine mutex. The job then fails with `model_files` and the user can transcribe again. |
| E13 | Job runs while the process dies (not a crash). | At app start, enqueue again all notes with status `QUEUED` or `RUNNING`. |
| E14 | onnxruntime 1.23 and later stop the process with SIGSEGV in a static constructor when an x86_64 emulator runs the arm64 library through ARM translation (found by E2E-RESOLVE on API 31 and API 36). | Pin sherpa-onnx v1.12.29 (onnxruntime 1.17.1). Do a check on a physical phone before a newer version. |

## Translation

| ID | Failure | Required behavior |
|---|---|---|
| T1 | Language model not downloaded and no allowed network. | Keep the transcript. Save no translation. The chat settings sheet downloads the models when the user turns translation on. |
| T2 | Source language equals target. | Do not translate. |
| T3 | Detected language not supported by ML Kit. | Do not translate. |
| T4 | Unknown source language. | Do not translate. |
| T5 | The ML Kit native code stops the process (seen on the API 31 emulator: an ARM translation check fails). The job starts again at the next app start, so the crash repeats in a loop. | Save the transcript and set `DONE` before translation. A crash marker covers the translation phase. At the next start, a marker of this phase turns translation off on this device. The note keeps its transcript. |
| T6 | ML Kit waits for the network with no end when the device is offline. | Time limit of 20 s to load the models and 30 s to translate. Then save no translation. |

## Summary

| ID | Failure | Required behavior |
|---|---|---|
| U1 | Feature not available on the device (no AICore, unsupported language). | Hide the feature. Save no summary. |
| U2 | Feature downloadable but not downloaded. | Do not download in a job. Save no summary. |
| U3 | Note shorter than 60 s. | No summary. |
