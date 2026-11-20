# Classification failures

Scope: `classify/` (tokenizer, embedder, categorizer, Gemini Nano check, reclassify worker), the category actions in `notify/Notifier.kt` and in the UI, and the category editor. Plan: `docs/PLAN.md` section 3 (Categories).
A category is a user tag with automatic detection on. Each line gives the failure, the cause, and the required behavior.

## Model and runtime

| ID | Failure | Required behavior |
|---|---|---|
| K1 | sherpa-onnx and onnxruntime-android both carry `libonnxruntime.so`. Two different versions give a crash at load or at the first session. | Use onnxruntime-android 1.17.1, the version inside sherpa-onnx 1.12.29. Packaging keeps one copy (`pickFirsts`). A change of one version needs the same change of the other. |
| K2 | The classifier pack is not downloaded. | No note gets an automatic category. The categories stay as plain tags. The category editor and the Models screen show the pack card. |
| K3 | The download fails, or a file has a wrong checksum. | Same rules as the speech models (`docs/DOWNLOAD-FAILURES.md`). |
| K4 | The ONNX session cannot load (bad file, no memory). | Catch it. Classify nothing in this process. Log the cause. Do not retry in a loop: the next process tries again. |
| K5 | Native crash in ONNX Runtime during a job. | The crash marker of `CrashGuard` has a classify phase. At the next start, recovery turns classification off (`classifyDisabled`) and shows it in the editor. A new download or a user action turns it on again. |
| K6 | The Kotlin tokenizer is not the Hugging Face tokenizer. The precompiled char map of `tokenizer.json` is not read: the code uses NFKC and one space for each whitespace run. | Known small difference for rare chars. The spike compares the token IDs for a phrase list. A difference changes the score a little; it does not stop the classification. |
| K7 | Text longer than 512 tokens. | Cut at 512 tokens. The start of a voice note says most of what it is about. |
| K8 | Empty text, or no speech. | No embedding and no category. |
| K9 | The model takes memory while it is not used. | Load the session on demand. Close it 60 s after the last use. |

## Scores and categories

| ID | Failure | Required behavior |
|---|---|---|
| K20 | The absolute cosine of e5 is high for all texts (0.85 to 0.93). A fixed threshold marks normal notes. | The score is relative: score = mean cosine of the 3 nearest category phrases (description and positive examples) − mean cosine of the 3 nearest neutral phrases. The neutral phrases are a fixed list of everyday phrases (Spanish and English). The negative examples act for each category (K25). |
| K21 | A category has no description and no examples. | It has no phrases to compare with. It never matches. The editor says that it needs a description or an example. |
| K22 | A positive example of one category is a negative example of an other. | Both stay. Each category uses its own lists. |
| K23 | A note matches many categories. | It gets all of them. Each category decides alone. |
| K24 | The score is near the threshold. | The note is "unclear". It gets the category now (alerts must not wait). The Gemini Nano check can remove it later (K40). |
| K25 | The user removes an automatic category from a note. | Delete the note tag and add the note text as a negative example of the category. Score again the notes of the category. |
| K26 | The user adds a category tag to a note by hand. | Add the note text as a positive example. The tag source is USER: a later score never removes it. |
| K27 | The user edits the text of a note, or the note is transcribed again. | Embed again and score again. Remove automatic tags that do not match now. Keep USER tags. |
| K28 | A translated note. | Classify the original text. The model is multilingual. |
| K29 | The user changes a category (description, examples, sensitivity) or deletes it. | Enqueue one unique reclassify job (`REPLACE`). It uses the cached embeddings. A deleted tag removes its note tags by cascade. |
| K30 | Reclassify runs at the same time as a transcription. | One lock in `Categorizer` for the session and the writes. Each note write is one transaction. |
| K31 | A note has no cached embedding (an older note, or a failed embed). | The reclassify job embeds it first. |
| K32 | Many notes (thousands) to reclassify. | Dot products only: 384 floats for each note and prototype. The job reads the cache in blocks of 500. |
| K33 | A preset category conflicts with a tag of the user that has the same name. | The preset takes the existing tag and turns automatic detection on. The user tags of that tag stay USER. |
| K34 | Reclassify of old notes must not alert. | Only the first classification of a new note (in the transcription job) can post an alert. |

## Gemini Nano check

| ID | Failure | Required behavior |
|---|---|---|
| K40 | Gemini Nano gives an answer for an unclear note. | "Yes": the note tag becomes CHECKED, a later score keeps it. "No": remove the tag and add the note text as a negative example, so later scores do not add it again (K25 rule). |
| K41 | Gemini Nano is unavailable (no AICore), downloadable, or downloading. | Hide the switch, or show it off. No check. The embedding decision stays. A job never downloads Gemini Nano. |
| K42 | `BACKGROUND_USE_BLOCKED`: ML Kit GenAI runs only when the app is the top foreground app. | Run the check only in the foreground catch-up step. Stop it when the app goes to the background. The note stays unclear for the next start. |
| K43 | The per-app quota is used up, or other errors. | Stop the catch-up for this start. Keep the notes unclear. |
| K44 | The reply is not "yes" or "no". | Treat it as no answer. Keep the note unclear. |
| K45 | The note text is longer than the prompt limit (about 4000 tokens). | Send the first 2000 chars. |

## Actions

| ID | Failure | Required behavior |
|---|---|---|
| K50 | A note with an alert category comes from a muted chat. | Post it on the `alerts` channel. The alert is the reason to mute the other notes. |
| K51 | The user turned off the `alerts` channel in the system settings. | Post the note as a normal note (the muted rule applies). |
| K52 | App lock on. | The alert notification has no text, as all notifications (`docs/NOTIFY-FAILURES.md` N5). |
| K53 | A note with a hidden category. | The notification text is "Note marked <category>". No Copy, no Share action. The lock screen version stays "New transcription from <chat>". |
| K54 | A hidden note in the chat. | The text is blurred, with "<category>: tap to show". Copy, Share and the player work. Showing the text is for this screen visit only. |
| K55 | A hidden note in search results and in the Home last-text line. | Show "<category>" in place of the text. The note still matches the search. |
| K56 | Export and backup. | Export writes the real text (the user asked for it). Backup keeps the tags, the category settings, the examples and the note tag sources. The embedding cache is not in the backup: it is made again. |
| K57 | Restore of an older backup with no category fields. | Tags restore with automatic detection off. |

## Migration

| ID | Failure | Required behavior |
|---|---|---|
| K60 | Database version 5 to 6. | Add the columns with defaults (`auto` 0, `description` '', `sensitivity` 'MEDIUM', `alert` 0, `hide` 0, `source` 'USER', `score` NULL, `unclear` 0). Create `tag_example` and `note_embedding`. Existing tags stay plain tags. |
| K61 | Database version 6 to 7: the Urgent and Sensitive presets are removed. | Delete each automatic tag (`auto` 1) named Urgent, Urgente, Sensitive or Delicado, with its examples and its AUTO and CHECKED links. If the tag has a USER link, keep it as a plain user tag (`auto`, `alert`, `hide` 0). The migration matches these exact preset names only. A renamed preset stays as a normal automatic category (known limit). |
