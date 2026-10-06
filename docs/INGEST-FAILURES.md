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
| I12 | The user shares or imports a voice note that is already a note (shared two times, or found in the folder before). | Read `DISPLAY_NAME` and `SIZE` of the shared URI. The key is `share:<name>:<size>`. Do not add the file when a note has this key, or when a folder note has a document ID that ends with `/<name>` (WhatsApp name `PTT-*.opus`). For an other name, find a note with the same duration within 24 h of the file time and the same file size. Return the known note ID and count it as skipped. A known note in the trash goes back out of the trash. |
| I13 | The folder scan finds a file that the user shared before (same name and size). | Do not add a new note. The shared note takes the folder document ID and URI, because the share grant can end (`docs/ENGINE-FAILURES.md` D8). |
| I14 | A shared file gives no name or no size. | The key is `share:<random UUID>`, as before. The duration and size match (I12) still applies when the size is known. Known limit: with no size, a second import adds a second note. |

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
| I30 | The contact changes the photo. The old file stays in image caches. | The file name is `avatars/<source>_<sha1(key)>_<hash>.png`. The hash is the SHA-1 of the pixels of a 32x32 copy, so the same photo gives the same name and is not written again. A new photo gives a new file. Delete the old files of the chat and set the chat avatar path at once. A lock stops two parallel posts from deleting each other's file. |
| I32 | An old hint has the path of an avatar file that a newer photo replaced. | The scan uses the hint avatar path only when the file exists. Else the chat keeps its avatar path. |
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
| I56 | The chat of the hint key was merged into an other chat. | Use the merge target (`docs/ATTRIBUTION-FAILURES.md` A12). |
| I54 | A note insert and the hint mark are not atomic. | Do both in one Room transaction. |
| I55 | Old unused hints keep private data. | Each scan deletes unused hints older than 24 h. |

## Share-in of other audio

Apps other than WhatsApp share their own audio: call recorders (Cube ACR gives `.amr`), voice recorders (`.m4a`, `.3gp`, `.mp3`, `.wav`, `.flac`).

| ID | Failure | Required behavior |
|---|---|---|
| I60 | A recorder app shares with a generic MIME type (`application/octet-stream`, `video/3gpp`, `video/mp4`) because the file has a weak type (`.amr`, `.3gp`). | The manifest accepts `audio/*`, `application/ogg`, and these three generic types. A file with a type from `audio/*` or `application/ogg` is accepted. A file with a generic type is accepted only when the platform finds an audio track in it. |
| I61 | A generic share is not audio (a PDF with no type, a text file). | Do not open the chat picker. Show the message "Psstext reads audio files only." Add no note. |
| I62 | The check of the audio track blocks the main thread. | Run it on `Dispatchers.IO`. Only a generic type needs it. |
| I63 | The platform has no decoder for the codec (`no_decoder`). | The note fails with the detail `no_decoder`, as before. The message names the problem. |
| I64 | AMR has a sample rate of 8 kHz (narrowband) or 16 kHz (wideband). The engines need 16 kHz. | The decoder resamples to 16 kHz. Narrowband speech has less quality: known limit. |
| I65 | A call recording is long. | The limit of 30 min (`too_long`) stays. |
| I66 | The recorder does not give the file date (a `FileProvider` has no `last_modified` column). | The note time is the share time plus the index of the file, as before. |
| I67 | Two recorders give two files with the same name and size. | Known limit: the second is a known note (I12). |

