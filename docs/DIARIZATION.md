# Speaker separation (diarization)

Scope: `engine/SpeakerSeparator.kt`, `engine/Turns.kt`, the turn step in `work/Transcriber.kt`, the speaker model pack (`assets/catalog.json`, key `speaker`), the chat setting "People speaking". The first use is call recordings (`docs/INGEST-FAILURES.md`, section "Call recordings"), but any chat can use it.

The goal: a transcript that says who speaks. Each change of voice starts a new line with a label ("Speaker 1", "Speaker 2"). The user sets how many people speak in a chat: off, automatic, or a number from 2 to 6.

## 1. Can the speech models separate speakers?

No speech model of the catalog gives speaker labels. They turn audio into text only. Separation is a second step with its own small models. The two steps are independent, so every speech model works with it.

| Speech model | Gives speaker labels | Gives word times | Works with speaker separation | Why |
|---|---|---|---|---|
| Whistle (bundled) | no | yes | yes | The app cuts the audio by speaker turn and sends each turn to the model. |
| Canary 180M Flash | no | no | yes | Same. It needs no word times. Each turn is at most 40 s: a longer turn is cut at pauses. |
| Parakeet TDT 0.6B v3 | no | yes | yes | Same. |
| Whisper base, small, large-v3-turbo | no | no | yes | Same. A very short turn can give a made-up text: the app skips turns under 0.4 s. |

The turns are recognized one by one. This does not need word times, so a model with no word times works as well as one with them. The cost is that a model sees no text of the other turns. For a call, the text of one turn rarely needs the words before it.

## 2. The method

1. Decode the audio to 16 kHz mono (as for every note).
2. Find who speaks when: a segmentation model finds the voice activity in windows of 10 s and splits it by speaker (it also detects overlap), a speaker embedding model gives a voice print for each segment, and a clustering step groups the segments by voice. The number of clusters is the number of people. When the user sets a number, the clustering uses it. In automatic mode, a distance threshold decides.
3. Merge: neighbor segments of one speaker that are less than 0.6 s apart become one turn. Drop turns shorter than 0.4 s. Number the speakers in the order of first speech.
4. For each turn: cut the audio (0.15 s of padding on each side), cut it again at pauses if it is longer than the model limit, and recognize it.
5. Save the turns, with the plain text of all turns as the transcript text.

The engine is the diarization API of sherpa-onnx, which the app already uses for speech recognition (`OfflineSpeakerDiarization`, in the pinned AAR `sherpa-onnx-1.12.29`). The API takes `numClusters` (the number of people, -1 for automatic) and `threshold`.

## 3. The model pack

One download of about 30 MB, in the Models screen. Two files.

| File | Model | Size | License | Source |
|---|---|---|---|---|
| `segmentation.int8.onnx` | pyannote segmentation 3.0, int8, converted by sherpa-onnx | 1.5 MB | MIT (Copyright CNRS) | `csukuangfj/sherpa-onnx-pyannote-segmentation-3-0` on Hugging Face (commit `9403a690`). Trained on AISHELL, AliMeeting, AMI, AVA-AVD, DIHARD, Ego4D, MSDWild, REPERE and VoxConverse. |
| `embedding.onnx` | 3D-Speaker CAM++ `zh_en_16k-common_advanced` | 28.3 MB | Apache-2.0 | Release `speaker-recongition-models` of sherpa-onnx on GitHub. About 200 000 speakers (VoxCeleb 1 and 2, CNCeleb 1 and 2, 3D-Speaker). Chinese and English voices. |

The app checks the SHA-256 of both files, like for every model (`docs/DOWNLOAD-FAILURES.md`).

Models that were rejected:

| Model | Reason |
|---|---|
| Reverb diarization v1 | Non-commercial license (AGENTS.md: no non-commercial models). |
| NVIDIA TitaNet small (NeMo) | The card of the large model says CC-BY-4.0. The sherpa-onnx file of the small model has no license text of its own, and it is 40 MB. The CAM++ model is smaller and has a clear Apache-2.0 license. |
| WeSpeaker VoxCeleb models | The license of the weights is not stated in the sherpa-onnx release. |

A voice print does not depend on the language, so a model trained on Chinese and English voices works for Spanish speech. The E2E test (E2E-SPEAKERS) checks it with Spanish clips.

## 4. Failures

| ID | Failure | Required behavior |
|---|---|---|
| S1 | The speaker model pack is not installed and a chat asks for separation. | Transcribe the note as usual, with no labels. The chat shows a banner "Speaker separation needs a model (30 MB)" with a Download button. A note that was transcribed before the download keeps its text; "Transcribe again" separates it. |
| S2 | A pack file is damaged or has the wrong size. | The pack counts as not installed (S1). The Models screen offers the download again. |
| S3 | The diarization code crashes the process (native crash). | A crash marker with the phase `DIARIZE` stays (`CrashGuard`). At the next start the app turns separation off for the device and queues the note again, so the note gets a transcript with no labels. Deleting the pack and downloading it again turns separation on. One crash, not a crash loop. |
| S4 | Not enough memory for a long recording. | Catch `OutOfMemoryError` and transcribe with no separation (S1 path). The note is not marked as failed. |
| S5 | The system stops the job during separation. | The separation has no progress callback: sherpa-onnx calls it by JNI with the method signature `invoke(IIJ)Integer`, and the desugared lambdas of the build only have `invoke(Object, Object, Object)`. The process aborts (found in E2E-SPEAKERS). The run ends first, then the code checks the coroutine state and stops. WorkManager runs the request again (docs/ENGINE-FAILURES.md Q6). The wait is the time of the separation of one recording. |
| S6 | Only one voice is found (a voice note of one person, or the user asked for 1). | Save no turns and no labels: the note is plain text, as with separation off. |
| S7 | The user asks for more people than speak. | The clustering must make that many groups. One real voice can split in two. Known limit. The user sets a lower number and uses "Transcribe again". |
| S8 | Automatic mode counts wrong (it can merge two similar voices or split one). | Known limit. The user sets the number. |
| S9 | Two people speak at the same time. | The segmentation detects overlap, but each moment belongs to one turn in the result. Known limit. |
| S10 | A narrowband recording (8 kHz: AMR from a call recorder). | The audio is resampled to 16 kHz first. The voice prints are less exact. Known limit; E2E-SPEAKERS uses an 8 kHz AMR file. |
| S11 | A turn is very short (a "yes" of 0.3 s). | Turns under 0.4 s are dropped. Their words are missing from the text. Known limit. |
| S12 | No speech in the recording. | The result has no turns. Transcribe the whole audio as usual (no labels). |
| S13 | The speaker numbers. | The first person who speaks is Speaker 1. |
| S14 | A turn gives an empty text (noise, breath). | Drop the turn. Merge the turns of the same speaker that are now neighbors. |
| S15 | A turn is longer than the model limit (Canary: 40 s). | Cut the turn at pauses (`VadChunker`) and join the pieces. |
| S16 | The language. | The language of the note is the language of the first turn that has one. The language setting of the chat applies to every turn. |
| S17 | Models with word times. | The word times stay absolute (from the start of the note). The player highlights the word, with the speaker labels in the text. |
| S18 | Models with no word times. | The player highlights the turn that plays. A tap on a turn plays from its start. |
| S19 | The user edits the text of a note with turns. | The edit field shows the lines with their labels. A save with the same number of labeled lines updates the turns. Any other change keeps the text and drops the turns (the note becomes plain text with the `edited` flag). |
| S20 | Translation and summary. | They use the plain text of the turns. The translation has no labels. The original (with labels) stays folded under it. |
| S21 | Search. | The search index has the plain text only. A label is never a hit. |
| S22 | "Transcribe again" with another number of people. | The dialog has a "People speaking" choice. The new turns replace the old ones. |
| S23 | Backup and restore. | The turns and the chat setting are in the backup file. An older file has neither: the chat is off and the note has no turns. |
| S24 | Copy, share, export and the notification. | They use the lines with labels ("Speaker 1: ..."). The export formats are in `docs/EXPORT-FAILURES.md` X13. |
| S25 | The default of a chat. | All call recordings are in the one chat "Calls", which starts with 2 people. The setting is for every contact of that chat. Every other chat starts with separation off. A change of the setting does not touch old notes (S22 does). |
| S26 | The models stay in memory. | The separation loads the pack, runs once for one note, and releases the models. |
| S27 | The pack is deleted while a note runs. | The next note finds no pack (S1). The running note ends as usual: the files are open. |
| S28 | The pack download is on mobile data. | Same rules as every download: Wi-Fi only by default (`docs/DOWNLOAD-FAILURES.md` D2, D3). |
| S29 | The call is long (30 min). | The 30 min limit of the decoder stays. Separation time grows with the length: the progress is the queue notification of the note. |

## 5. Measured results

Source: E2E-SPEAKERS on the x86 emulator (API 36), with 8 kHz AMR calls made from FLEURS Spanish clips. Whistle was the speech model. The other speech models were not run: their compatibility comes from the design (section 1), not from a test.

| Check | Result |
|---|---|
| Call with 2 voices, 2 people set | 2 speakers, 4 turns, every turn has the right speaker (accuracy 1.0). |
| Time to process a call of 46 s | 75 s to 120 s on the emulator. A phone with an arm64 CPU is faster. |
| Call with 3 voices, 2 people set | 2 speakers. |
| Call with 3 voices, 3 people set | 2 speakers. Two voices of the clip merged. Known limit (S7, S10): the voice prints of narrowband audio are close. |
| UI | The lines show the label in color. The player highlights the word that plays. |

The setting never gives more speakers than the number set. It does not force the number: the clustering can merge two close voices.
