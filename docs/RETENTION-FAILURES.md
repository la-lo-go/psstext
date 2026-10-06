# Automatic delete failures

Scope: `retention/RetentionWorker.kt`, `retention/RetentionScheduler.kt`, the queries in `NoteDao` (`trashOlderThan`, `purgeTrashBefore`, `countOlderThan`), the setting "Delete old notes". Plan: `docs/PLAN.md` section 3.

The setting is off by default. Its values are: off, 30 days, 90 days, 180 days and 365 days. The rule has two steps. A note older than the limit goes to the Trash. A note stays in the Trash for 30 days. Then the worker deletes it for good. The Trash is the safety net.

| ID | Failure | Required behavior |
|---|---|---|
| R1 | A favorite note is deleted. | A favorite note is never moved by the rule. |
| R2 | A note that waits for a transcript (QUEUED or RUNNING) is deleted. | These notes stay. The rule does not read their age. |
| R3 | Which date gives the age. The message time of an old file that the user imports now would put the note in the Trash at once. | The age of a note is the later of `receivedAt` and `addedAt`. `addedAt` is the time when the note came into the app. A note with `addedAt` 0 (a row from before the column) uses `receivedAt`. |
| R4 | The user restores a note from the Trash and the next run moves it back. | A restore sets `addedAt` to now. The note has the full limit again. |
| R5 | A restore of a backup brings old notes. | The restore sets `addedAt` to now for each note. |
| R6 | The user turns the setting on and many notes are older than the limit. | Before the change is saved, the app counts the notes that the rule moves now. When the count is more than zero, a confirmation dialog shows the count and says that the notes go to the Trash. Cancel leaves the setting as it was. |
| R7 | The Trash has notes that the user put there more than 30 days ago. | While the setting is on, the worker deletes every note that has been in the Trash for more than 30 days. The dialog of R6 says it. With the setting off, the Trash stays as it is. |
| R8 | The phone is off or the app is not opened for weeks. | The periodic work runs when the system allows it. The next run does all the steps for the whole time: it is one query with a cutoff, not one step for each day. |
| R9 | The clock moves back. | The cutoffs are earlier: the run deletes nothing new. |
| R10 | The clock moves far forward. | Known limit: the run moves many notes to the Trash, and the Trash is emptied for the notes older than 30 days by the new clock. The note audio files are never touched (they belong to WhatsApp or to the share source). |
| R11 | The user turns the setting off. | Cancel the periodic work. Notes in the Trash stay there. |
| R12 | A note with a notification is deleted. | The notification stays until the user removes it. A tap opens Home (`docs/NOTIFY-FAILURES.md` N9). |
| R13 | A chat has no note left. | The chat stays in the list. The user can delete or archive it. |
| R14 | Two runs at the same time (the periodic work and the run at the start of the app). | The work has a unique name. Both steps run in one Room transaction. |
| R15 | The WorkManager entry is lost (app data cleared, update). | The app registers the work again at each start when the setting is on. |
| R16 | The search index keeps the deleted text. | The delete cascades to the transcript. The FTS triggers of Room remove the index rows, as for "Empty Trash". |
