# Backup failures

Scope: `backup/BackupManager.kt` and the export, backup, and restore rows of the Settings screen. Plan: `docs/PLAN.md` sections 3 (Extras), 11.4, and 12 (H8). E2E-BACKUP checks the items with an ID.

The backup file is UTF-8 JSON: `{format: "psstext-backup", version: 2, createdAt, chats, notes, transcripts, tags, noteTags, tagExamples}`.
Version 1 has the same fields. It can contain the removed presets (B28).
The export file is UTF-8 Markdown text, grouped by chat. The app cannot read an export file again.
`restore` returns a result. The result codes are: `ok`, `format`, `version`, `invalid`, `io`, `data`.

## Write (export and backup)

| ID | Failure | Required behavior |
|---|---|---|
| B1 | The user closes the file picker with no file. | Do nothing. Show no message. |
| B2 | The document provider cannot open the file for write (provider removed, no permission). | Catch the error. Show "The operation failed". |
| B3 | The write stops (disk full, cloud provider error). | Same as B2. The file can be partial. A partial backup file fails B11 on restore. |
| B4 | The database changes during the backup (a transcription job saves a note). | Read all tables in one database transaction. The backup is consistent. |
| B5 | Notes in the Trash. | Backup: keep them with `trashedAt`. Export: do not include them. |
| B6 | A note has no transcript (queued, failed, needs a model). | Backup: keep the note row. Export: do not include the note. |
| B7 | A note has no chat. | Export: put it under the "Unassigned" heading. |
| B8 | The export has text with Markdown characters. | Write the text as it is. The file is for humans to read. |

## Read (restore)

| ID | Failure | Required behavior |
|---|---|---|
| B10 | The file is not JSON, or it is JSON from another app. | No `format` field with the value `psstext-backup`: result `format`. Do not change data. |
| B11 | The file is partial (the backup write stopped) or the JSON is not valid. | The parser fails before the database changes: result `invalid`. Do not change data. |
| B12 | The backup version is newer than this app (backup from a newer app version). | Result `version`. Do not change data. |
| B13 | The backup version is older than this app (old backup). | Fields that are not in the old version get their default values. Unknown fields are ignored. |
| B14 | A row has a reference that does not exist (a note tag for a note that is not in the file). | The database refuses the insert. Roll back the transaction: result `data`. Do not change data. |
| B15 | An enum value is not known (status or attribution). | Result `invalid`. Do not change data. |
| B16 | The document provider cannot open the file, or the read stops. | Result `io`. Do not change data. |
| B17 | The file is very large. | Read the full text into memory. The data is text only, so the size stays small. |

## Restore over existing data

| ID | Failure | Required behavior |
|---|---|---|
| B20 | The user restores by mistake. | Show a confirmation dialog: "Restore replaces all your data". Restore only after the user confirms. |
| B21 | Data exists in the database. | In one transaction: delete all note tags, tags, transcripts, notes, chats, and hints. Then insert all rows with their IDs. |
| B22 | Notification hints point to notes that do not exist after the restore. | Delete all hints (B21). |
| B23 | Search vocabulary ("Similar results") does not have the words of the restored text. | After the transaction, add each normalized text, translation, and summary to the vocabulary. |
| B24 | Restored notes have the status `QUEUED` or `RUNNING`. | After the transaction, put each pending note in the transcription queue. |
| B25 | Restored notes point to audio files that are not on this phone (other phone, deleted file). | Keep the text. The player shows that the file is missing. Restore does not check the files. |
| B26 | The full-text index is not in sync after the restore. | The Room FTS triggers update the index on each insert and delete. |
| B27 | A screen shows old data during the restore. | Room flows emit again after the transaction ends. |
| B28 | A backup of version 1 brings back the removed Urgent and Sensitive presets. | In the restore transaction, apply the same rule as the database migration (`docs/CLASSIFY-FAILURES.md` K61). A category with a USER link stays as a plain user tag. |
| B29 | The user makes a new category named Urgent after the removal, then restores a new backup. | The backup version is 2. Do not apply B28. The category stays as it is. |
