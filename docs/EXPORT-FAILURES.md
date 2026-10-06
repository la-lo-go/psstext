# Export failures

Scope: `export/Exporter.kt` (formats), the export actions of the chat and of a note, `BackupManager.export` (all chats, Markdown). Plan: `docs/PLAN.md` section 10.

Formats: plain text (`.txt`), Markdown (`.md`), SubRip (`.srt`) and WebVTT (`.vtt`). Text and Markdown work for a chat or one note. The subtitle formats work for one note, because the times belong to the audio of one note.

| ID | Failure | Required behavior |
|---|---|---|
| X1 | A note has no word times (the model gave none, or the user edited the text). | The subtitle formats are not offered for that note. |
| X2 | The words are shorter than the text (the engine times a part of it). | Build the cues from the timed words only. A text with no timed word gives no subtitle file. |
| X3 | A cue is too long to read. | Start a new cue at a pause of more than 0.8 s, at the end of a sentence, or after 80 characters or 6 s. |
| X4 | Two cues overlap or a cue has a zero length. | The end of a cue is not later than the start of the next one. A cue lasts at least 0.3 s. |
| X5 | The time format. | SRT: `HH:MM:SS,mmm`. VTT: `HH:MM:SS.mmm` with the first line `WEBVTT`. Hours past 99 are not supported (a note is at most 30 min). |
| X6 | The text has a line that looks like a cue number or a time arrow (`-->`). | Replace `-->` with `->` in the text of a cue. A blank line cannot occur inside a cue: the cue text has no blank line. |
| X7 | A note has a translation. | The file has the text of the note. The user chooses "Original" or "Translation" when the note has both. |
| X8 | A chat has trashed notes. | Trashed notes are not exported. |
| X9 | A chat has notes that are not done (no transcript). | They are not exported. |
| X10 | The user cancels the file picker. | Nothing is written. No message. |
| X11 | The write fails (storage full, a provider error). | Show the message "Could not write the file." The app does not crash. |
| X12 | The file name has characters that the provider refuses. | The suggested name has only letters, digits, space, dash and underscore. |
| X13 | A note has speaker turns (`docs/DIARIZATION.md`). | Text and Markdown have one line for each turn with the speaker label. SRT and VTT have one cue for each turn (cut by X3) with the label at the start of the cue. |
| X14 | A very large chat. | The text is built in memory in one pass: the limit is the size of the chat text, which is small. The write runs on `Dispatchers.IO`. |
