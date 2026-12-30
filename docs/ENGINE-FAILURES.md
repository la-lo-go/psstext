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
| D7 | Decoder stops with no end-of-stream flag, or stops before it took all the input. | Stop after 5 s with no output. Use the samples decoded so far. With no samples: `FAILED`, detail `empty`. |
| D8 | Shared URI grant ends before the job runs. | The share job is expedited. It runs after the requests before it in the queue (Q4), usually in the same process. If it fails: `FAILED`, detail `missing`. |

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
| E13 | Job runs while the process dies (not a crash). | See Q5. |
| E14 | onnxruntime 1.23 and later stop the process with SIGSEGV in a static constructor when an x86_64 emulator runs the arm64 library through ARM translation (found by E2E-RESOLVE on API 31 and API 36). | Pin sherpa-onnx v1.12.29 (onnxruntime 1.17.1). Do a check on a physical phone before a newer version. |

## Queue and process death

All transcription requests run in one unique WorkManager chain, `transcribe-queue`, with `APPEND_OR_REPLACE`. Requests that wait for the battery stay in a second chain, `transcribe-waiting`, until they can run (Q3). Each request has the tag `note:<id>`. "Recovery" is a step that runs one time in each process, at app start or at the start of the first job, whichever is first. It holds the transcription mutex, so no job runs at the same time.

| ID | Failure | Required behavior |
|---|---|---|
| Q1 | Many notes are queued at the same time (batch import, a full scan). Workers that wait on a mutex each use the job time limit, and the system can stop them. | One request for each note in one chain. Only one request runs at a time. No worker waits. Each job has its own time limit. The mutex stays as a second guard (Q15) and to keep recovery apart from jobs. |
| Q2 | A request ends with `FAILURE`. WorkManager then fails all the requests after it in the chain. | The worker always returns `Result.success()`. A failure goes to the note: the job sets `FAILED` (D1 to E12). An unexpected exception sets `FAILED`, detail `engine`, if the note is still `QUEUED` or `RUNNING`. |
| Q3 | An automatic request waits for its battery constraint (battery not low, or charging). In the same chain, all the requests after it wait too, also share-in and user requests. The Home screen shows "Transcribing 0" and a queue that does not move. | A request that must wait goes to a second chain, `transcribe-waiting`. When its constraint is true, the worker does not transcribe: it moves the note to `transcribe-queue`. Nothing in `transcribe-queue` has a constraint. When the user changes the battery setting, each waiting note is queued again with the new rule (Q17). |
| Q4 | Expedited work in a chain. | WorkManager accepts an expedited request in a chain. It refuses only a delay or constraints other than network and storage. Share-in and user requests are expedited with `RUN_AS_NON_EXPEDITED_WORK_REQUEST` and have no constraint. They run after the requests before them. Order is less important than one job at a time. |
| Q5 | The process dies during a job: the user swipes the app away, the system stops the process, or out of memory. The note stays `RUNNING`. | WorkManager runs the interrupted request again. Recovery sets each `RUNNING` note to `QUEUED`. It enqueues again each `QUEUED` or `RUNNING` note that has no unfinished request with its tag. |
| Q6 | The system stops a job (time limit, quota, foreground service time limit on API 35 and later). | Native code does not stop on a cancellation: the engine finishes the note. The job keeps this result: from the save to the notification, it ignores the cancellation. Without this rule, a note that takes longer than the time limit starts from zero each time and never ends. A cancellation before the result sets the note back to `QUEUED`. WorkManager runs the request again. |
| Q7 | Native crash in the engine or in ML Kit (E2, T5). | Recovery reads the crash marker before it resets `RUNNING` notes: an engine crash sets `FAILED`, detail `engine_crash`. A translation crash turns translation off. WorkManager runs the request again, but a request that runs again (run attempt above 0) does nothing when the note is not `QUEUED`, `RUNNING` or `NEEDS_MODEL`. So no crash loop. |
| Q8 | The phone restarts before the user opens the app. | WorkManager schedules its saved work again after boot. The system binds the notification listener after boot, and this starts the process: `Application.onCreate` runs recovery. No part of the queue needs the Activity. |
| Q9 | App in the background, or Doze. | An automatic request whose battery rule is true when it is queued is expedited with no constraint, so it runs now (Q16). Other jobs can wait for a maintenance window. The start of the foreground service can be refused (`ForegroundServiceStartNotAllowedException` or other). The job then runs with no foreground service and posts the progress notification itself (`docs/NOTIFY-FAILURES.md` N39). If the system stops it, see Q6. |
| Q10 | The user does a force stop. | The system cancels all jobs, and nothing runs until the user opens the app again. At that start, WorkManager schedules the unfinished requests again, and recovery enqueues the notes with no request. |
| Q11 | The user moves a note to the trash, deletes it, or moves it to another chat while it is queued or while its job runs. | Queued: the job finds no note, or a trashed note. It does nothing and returns success. Running: the job writes its result on the current row, so the trash time and the chat stay. |
| Q12 | A new WhatsApp note, a share-in or an import comes while the queue runs. | The request goes to the end of the chain. The total in the progress notification increases. |
| Q13 | The same note is queued two times (a scan and recovery at the same time, or the per-note jobs of an older version). | An automatic request runs only when the note is `QUEUED`, `RUNNING` or `NEEDS_MODEL`. A user request (share-in, transcribe again, transcribe a skipped note) runs at its first attempt whatever the status. |
| Q14 | Progress after process death. | Done count: a small saved counter. Total: done count plus the unfinished requests of the chain. The last job of the chain sets the counter to 0. A counter that a dead process left is set to 0 at the end of the next batch. |
| Q15 | Old per-note unique jobs (`transcribe-<id>`) of an older version are still queued after an update. | They run as automatic requests (Q13). The mutex keeps them from running at the same time as the chain. |
| Q16 | A new note comes while the app is closed. A request with a battery constraint is not expedited, so the system defers it until the user opens the app. | WorkManager refuses a battery constraint on expedited work. At enqueue time, read the battery rule: `NOW` always, `NOT_LOW` when `EXTRA_BATTERY_LOW` is false, `CHARGING` when the phone charges. If the rule is true, the request is expedited with no constraint. Else it waits in `transcribe-waiting` (Q3). Known limit: the battery can go low after the request is queued; the request still runs. |
| Q17 | A note is `QUEUED`, but no request exists for it. Causes: the scan is stopped between the insert and the request; the note was in the trash when its request ran (Q11) and the user restores it. The notification listener keeps the process alive for days, so the recovery of Q5 does not run again. | Each scan queues again each `QUEUED` or `RUNNING` note that has no request. A scan runs at each new voice note and each time the app comes to the front. A restore from the trash and a change of the battery setting do the same step at once. A note in `transcribe-waiting` counts as "no request" when its battery rule is true now. A second request for one note does no harm (Q13). |
| Q18 | WorkManager delays a request that runs again: 30 s, then two times more for each attempt, up to 5 h. All the requests after it wait. | Linear backoff of 10 s for each attempt. |
| Q19 | The first job after a start is stopped during recovery. | Recovery is complete only after its last step. The next job does it again. |
| Q20 | An ML Kit call gives no answer after the transcript is saved (summary, language models check, Gemini Nano). The note is `DONE`, but its job does not end, so the queue does not move. | Each ML Kit call in a job has a time limit (T6, U5, U6). |

## Translation

| ID | Failure | Required behavior |
|---|---|---|
| T1 | Language model not downloaded and no allowed network. | Keep the transcript. Save no translation. The chat settings sheet downloads the models when the user turns translation on. |
| T2 | Source language equals target. | Do not translate. |
| T3 | Detected language not supported by ML Kit. | Do not translate. |
| T4 | Unknown source language. | Do not translate. |
| T5 | The ML Kit native code stops the process (seen on the API 31 emulator: an ARM translation check fails). The job starts again at the next app start, so the crash repeats in a loop. | Save the transcript and set `DONE` before translation. A crash marker covers the translation phase. At the next start, a marker of this phase turns translation off on this device. The note keeps its transcript. |
| T6 | ML Kit waits for the network with no end when the device is offline. | Time limit of 20 s to load the models and 30 s to translate. Then save no translation. The check of the language models has the 20 s limit too. |

## Summary

| ID | Failure | Required behavior |
|---|---|---|
| U1 | Feature not available on the device (no AICore, unsupported language). | Hide the feature. Save no summary. |
| U2 | Feature downloadable but not downloaded. | Do not download in a job. Save no summary. |
| U3 | Note shorter than 60 s. | No summary. |
| U4 | The note comes while the app is closed. ML Kit GenAI runs only when the app is the top foreground app (`BACKGROUND_USE_BLOCKED`), so the job saves no summary. | When the app comes to the front, the foreground step summarizes up to 10 long notes of the last 7 days that have no summary. It stops when the app leaves the front. |
| U5 | AICore gives no answer. | Time limit of 10 s for the status and 60 s for the summary. Then save no summary. A download that the user starts has no limit. |
| U6 | Gemini Nano gives no answer for the group summary. | The same limits as U5. Then the notification shows the note lines. |
