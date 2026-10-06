# Ingest failures

Scope: `ingest/` (notification listener, notification parser, folder scanner, scan worker, scan scheduler). Plan: `docs/PLAN.md` sections 5, 6.2, and 11.4.
Each line gives the failure, the cause, and the required behavior. The attribution rules are in `docs/ATTRIBUTION-FAILURES.md`.

## Folder and grant

| ID | Failure | Required behavior |
|---|---|---|
| I1 | The user revokes the SAF grant, or the system removes it. | The tree is not in `persistedUriPermissions`, or the query gives a `SecurityException`. Remove the grant (`setGrant(source, null)`). Post nothing. The UI shows the missing grant. |
| I2 | A WhatsApp update renames or moves the folder. | The query of the tree gives no cursor or an `IllegalArgumentException`. Remove the grant, as in I1. The user must grant the new folder. The folder path is in `Sources.kt` only. |
| I3 | A new week folder starts (`202641` to `202642`). | Each scan lists the folders of the tree again. It takes the 2 newest week folders by name. A note at the end of the old week is still found. |
| I4 | The user grants a week folder, not the voice notes folder. | The scanner also reads the files at the top level of the tree. The scan works until the week ends. Known limit: after that week, no new files come in that tree. |
| I5 | About 500 week folders exist. | List the top level one time for each scan. Read the files of only 2 week folders. |
| I6 | The folder has other files (`.nomedia`, temp files). | Accept only names that start with `PTT-` and end with `.opus` (any case), with a size larger than 0. |
| I7 | WhatsApp still writes the file when the scan runs. | Skip files that changed in the last 3 s. Enqueue a scan again after 5 s. |
| I8 | The first grant must not transcribe the full history. | Skip files with a `lastModified` before `grant.since`. |
| I9 | The same file is found two times (two scans, or two grants that overlap). | The key is the SAF document ID. `knownDocuments` removes known files. The unique index on `documentId` makes a second insert do nothing. |
| I10 | Too many new files for one SQL query (more than 999 variables). | Ask `knownDocuments` in blocks of 500 IDs. |
| I11 | The file duration cannot be read (file not complete, bad file). | Use the notification duration, else 0. The decoder reports the failure later. |

## Notifications

| ID | Failure | Required behavior |
|---|---|---|
| I20 | The notification arrives before the file. | The hint stays unused. The scan runs 5 s after the hint. If young unused hints remain after the scan, scan again after 30 s. |
| I21 | The file arrives before the notification. | A file with no hint that is younger than 3 min (listener on) stays out of the database. Scan again when the file is 3 min old. |
| I22 | The system disconnects the notification listener. | `onListenerDisconnected` calls `requestRebind`. `onListenerConnected` enqueues a scan, which finds files of the missed time. |
| I23 | WhatsApp posts the same message again (each new message posts the chat history again). | The unique index on (source, chatKey, messageTime, sender) ignores the duplicate. Only a new row starts a scan. |
| I24 | SQLite unique indexes accept many NULL values. A NULL sender breaks I23. | Store an empty string when the message has no sender. The scan writes NULL to the note when the string is empty. |
| I25 | Group summary notification ("5 new messages"). | Skip notifications with `FLAG_GROUP_SUMMARY`. |
| I26 | A notification of an other app. | `Sources.forNotificationPackage` gives null. Do nothing. |
| I27 | Privacy: the notification has text of other messages. | The parser keeps only voice-note messages. It never keeps message text. |
| I28 | A burst of notifications (busy group). | Each new hint enqueues a scan. The scans run one after the other (`APPEND_OR_REPLACE`). A scan does not add a follow-up scan when an other scan is already pending. |
| I29 | The large icon cannot be read or written. | Best effort. Keep the hint with no avatar path. |
| I30 | The avatar is written again for each post. | Write the avatar only when the file does not exist or is older than 24 h. |
| I31 | The listener gets the notification on the main thread. | Parse on the main thread (fast, no I/O). Do the database and file work in the service scope on `Dispatchers.IO`. Cancel the scope in `onDestroy`. |

## Sent notes and missing notifications

| ID | Failure | Required behavior |
|---|---|---|
| I40 | Sent notes are in the same folder as received notes (H0: no "Sent" subfolder). | Listener access on and no hint after 3 min: insert the note with status `SKIPPED`, detail `no_notification`, no chat. The user can tap "Transcribe". |
| I41 | WhatsApp does not post a notification while the chat is open on the screen, or for a muted chat. | Same as I40. Known limit: these received notes are `SKIPPED` too. |
| I42 | Listener access is off. | The app cannot tell sent notes from received notes. Insert the note with no chat, `UNCONFIRMED`, and transcribe it. |
| I43 | Listener access is on, but the system did not bind the listener yet. | Same as I40. The rebind (I22) makes this time short. |

## Worker

| ID | Failure | Required behavior |
|---|---|---|
| I50 | `ExistingWorkPolicy.KEEP` drops a request while a scan is pending or running. A file that arrives during a scan is then lost until the next trigger. A worker cannot enqueue its own follow-up with `KEEP`. | Use `APPEND_OR_REPLACE`. The new scan runs after the current one. If the chain failed, the new request replaces it. |
| I51 | Scans loop forever. | A scan adds a follow-up only for a reason with an end: young files (3 s), deferred files (3 min), young unused hints (3 min). |
| I52 | The clock moves back. A hint gets a `postedAt` in the future. | Known limit: the "young unused hints" rule repeats scans until that time. The 24 h hint delete does not remove it. |
| I53 | The chat row exists already (same source and key) when the scan inserts it. | Catch the constraint error and read the row again. |
| I54 | A note insert and the hint mark are not atomic. | Do both in one Room transaction. |
| I55 | Old unused hints keep private data. | Each scan deletes unused hints older than 24 h. |
