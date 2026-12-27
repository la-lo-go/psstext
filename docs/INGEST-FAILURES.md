# Ingest failures

Scope: `ingest/` (notification listener, notification parser, folder scanner, scan worker, scan scheduler). Plan: `docs/PLAN.md` sections 5, 6.2, and 11.4.
Each line gives the failure, the cause, and the required behavior. The attribution rules are in `docs/ATTRIBUTION-FAILURES.md`.

## Folder and grant

| ID | Failure | Required behavior |
|---|---|---|
| I1 | The user revokes the SAF grant, or the system removes it. | The tree is not in `persistedUriPermissions`. Remove the grant at once (`setGrant(source, null)`). When the grant is there but the query gives a `SecurityException`, do as in I2. Post nothing. The UI shows the missing grant. |
| I2 | A WhatsApp update renames or moves the folder. | The query of the tree gives no cursor or an `IllegalArgumentException`. The storage provider gives the same answer for a short time when it is not ready (start of the phone, storage not mounted), and a grant that is removed then is lost for good. Save the time of the first failure and keep the grant. A good scan clears that time. Remove the grant when the folder is still not readable 1 h after the first failure. Then the user must grant the new folder. The folder path is in `Sources.kt` only. |
| I3 | A new week folder starts (`202641` to `202642`). | Each scan lists the folders of the tree again. It takes the 2 week folders with the highest names and the 2 that changed last. A note at the end of the old week is still found. |
| I3b | The year changes. WhatsApp joins the calendar year and the number of a week that already belongs to the next year: on 2026-12-27 the new folder is `202601`, lower than `202652`. With the names only, the app finds no voice note until `202701` starts. | The change date of the folder finds it. Do not calculate the folder name: the first day of the week depends on the phone region. |
| I4 | The user grants a week folder, not the voice notes folder. | The scanner also reads the files at the top level of the tree. The scan works until the week ends. Known limit: after that week, no new files come in that tree. |
| I4b | The user picks a wrong or empty folder (`Recordings`, but the recorder writes to `Documents/CubeCallRecorder`). The app then finds nothing and says nothing. | At the selection, read the newest audio of the folder, also when it is older than the grant. No audio, or none in the last 30 days: keep the grant and show a warning in Settings, in onboarding and on the Home screen. In Settings it stays until the user closes it. When Cube ACR is installed, the picker for calls opens in its folder. The folder row in Settings always shows the date of the newest audio, or that there is none. A new user can have an empty folder, so this is not an error. |
| I5 | About 500 week folders exist. | List the top level one time for each scan. Read the files of 4 week folders at most (I3). |
| I6 | The folder has other files (`.nomedia`, temp files). | Accept only names that start with `PTT-` and end with `.opus` (any case), with a size larger than 0. |
| I7 | WhatsApp still writes the file when the scan runs. | A voice note is complete when its last Ogg page ends at the end of the file and has the end-of-stream flag. With no flag, it is complete when the file did not change for 1 s. When the size of the open file is not the size in the folder list, WhatsApp wrote after the list: it is not complete, and the next look reads the list again. Skip an incomplete file that changed in the last 3 s. Enqueue a scan again after 5 s. Call recordings always wait 3 s (C2). |
| I8 | The first grant must not transcribe the full history. | Skip files with a `lastModified` before `grant.since`. During onboarding, this is the time of the selection. |
| I8b | The user picks the folder again, or corrects a wrong folder. With the time of the selection as the limit, the files of the hours before are lost and the app says nothing. | After onboarding, the limit is 24 h before the selection. The same folder keeps an earlier limit. The hints of the last 24 h are still there (I55), so these notes get their chat. |
| I9 | The same file is found two times (two scans, or two grants that overlap). | The key is the SAF document ID. `knownDocuments` removes known files. The unique index on `documentId` makes a second insert do nothing. |
| I10 | Too many new files for one SQL query (more than 999 variables). | Ask `knownDocuments` in blocks of 500 IDs. |
| I11 | The file duration cannot be read (file not complete, bad file). | Use the notification duration, else 0. The decoder reports the failure later. |
| I12 | The user shares or imports a voice note that is already a note (shared two times, or found in the folder before). | Read `DISPLAY_NAME` and `SIZE` of the shared URI. The key is `share:<name>:<size>`. Do not add the file when a note has this key, or when a folder note has a document ID that ends with `/<name>` (WhatsApp name `PTT-*.opus`). For an other name, find a note with the same duration within 24 h of the file time and the same file size. Return the known note ID and count it as skipped. A known note in the trash goes back out of the trash. |
| I13 | The folder scan finds a file that the user shared before (same name and size). | Do not add a new note. The shared note takes the folder document ID and URI, because the share grant can end (`docs/ENGINE-FAILURES.md` D8). |
| I14 | A shared file gives no name or no size. | The key is `share:<random UUID>`, as before. The duration and size match (I12) still applies when the size is known. Known limit: with no size, a second import adds a second note. |

## Notifications

| ID | Failure | Required behavior |
|---|---|---|
| I20 | The notification arrives before the file. | The hint stays unused. The scan runs at once and looks again each 500 ms while a hint of the last 15 s has no file (30 looks at most). The loop runs in the expedited worker, so the CPU stays awake. If young unused hints remain after the loop, scan again after 30 s. |
| I21 | The file arrives before the notification. | A file with no hint that is younger than 3 min (listener on) stays out of the database. Scan again when the file is 3 min old. |
| I22 | The system disconnects the notification listener. | `onListenerDisconnected` calls `requestRebind`. `onListenerConnected` enqueues a scan, which finds files of the missed time. |
| I23 | WhatsApp posts the same message again (each new message posts the chat history again). | The unique index on (source, chatKey, messageTime, sender) ignores the duplicate. Only a new row starts a scan. |
| I24 | SQLite unique indexes accept many NULL values. A NULL sender breaks I23. | Store an empty string when the message has no sender. The scan writes NULL to the note when the string is empty. |
| I25 | Group summary notification ("5 new messages"). | Skip notifications with `FLAG_GROUP_SUMMARY`. |
| I26 | A notification of an other app. | `Sources.forNotificationPackage` gives null. Do nothing. |
| I27 | Privacy: the notification has text of other messages. | The parser keeps only voice-note messages. It never keeps message text. |
| I28 | A burst of notifications (busy group). | Each new hint enqueues a scan. A scan that waits for a file also finds the files of later hints. The scans run one after the other (`APPEND_OR_REPLACE`). A scan does not add a follow-up scan when an other scan is already pending. |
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
| I57 | The app is closed and the phone is in Doze or the app is in a low standby bucket. A normal or delayed WorkManager request waits for a maintenance window, often until the user opens the app. | Each scan request is expedited (`RUN_AS_NON_EXPEDITED_WORK_REQUEST` when the quota is empty). WorkManager refuses a delay on expedited work, so a delay (follow-ups) runs as a timer in the process, and the timer then enqueues the scan. The bound notification listener keeps the process alive. One timer at a time: a later timer does nothing while an earlier one waits (I28). |
| I59 | The scan runs at once, so the hint of a second chat is possibly not there yet. A file of the second chat then matches the first hint. | The duration must fit (A21). When the hint or the file has no duration, wait until the file is 5 s old, as before. When the two notes have the same length (1 s), the scan marks them `UNCONFIRMED` after the second hint arrives (`docs/ATTRIBUTION-FAILURES.md` A28). |
| I58 | The system stops the process while a scan timer waits. | Known limit: that follow-up is lost. The hint stays unused, so the next notification, the next listener connection, or the next app start scans and finds the file. |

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

## Call recordings

The user picks the folder of a call recorder (Cube ACR, the phone call recorder). The folder is a source called `calls`, like the WhatsApp folder, with its own SAF grant. A call recording has no notification. Every recording goes to the one chat "Calls". The file name gives the contact, and the contact is the sender of the note.

| ID | Failure | Required behavior |
|---|---|---|
| C1 | The folder has many old recordings. | Same as the WhatsApp grant: only files that changed after the grant time are read (`SourceGrant.since`). |
| C2 | The recorder is still writing the file (the call is on). | The scan skips a file that changed in the last 3 s and asks for a new scan in 5 s (I7). A file that fails to decode while the recorder finishes it ends as `corrupt`. The user taps "Try again". |
| C3 | The folder has files that are not audio (`.nomedia`, text, images). | Only these extensions are read: `amr`, `awb`, `m4a`, `mp3`, `aac`, `wav`, `flac`, `ogg`, `oga`, `opus`, `3gp`, `3ga`, `mka`. The test ignores the case. |
| C4 | The recorder makes subfolders (one for each month or contact). | The scan reads the folder and two levels of subfolders. It keeps the 500 newest files of a scan. |
| C5 | The same file is found again. | The SAF document ID is the key of the note. The insert ignores a known key (I12 also covers a file that the user shared before). |
| C6 | The contact in the file name. | Replace `_` with a space. Drop the words that are a date or a time (`240101`, `20240101`, `20240101123456`, `2024-01-01`, `12-34-56`, `AM`, `PM`, `(1)`). Drop the words of the recorder at the start (`Call recording`, `Call with`, `Llamada grabada`, `Grabación de llamada`, `REC`). The rest is the contact: a name or a phone number. It is the sender of the note. A phone number with 8 digits can look like a date: known limit. Nothing left: the note has no sender. |
| C7 | The app language changes. | The chat key is fixed (`calls`), so there is one chat in all languages. The title is the string of the current language when the chat is created. Two spellings of one contact (`María`, `Maria`) give two senders in the one chat. |
| C8 | The user shared the same recording by share-in before. | I13: the shared note takes the folder document. No second note. |
| C9 | The grant is lost or the folder is deleted. | Same as I1 and I2: the grant is removed and the periodic scan stops. |
| C10 | No notification starts a scan. | The scan runs each time the app comes to the front and, while the grant exists, every 15 min (the WorkManager minimum). The app registers the periodic work again at each start (C16). |
| C11 | The recorder writes to `Android/data`. Android 11 and later do not give this folder through the picker. | The picker refuses the folder, or the grant fails. The user sees the message "Psstext cannot keep access to this folder." in the settings screen. |
| C12 | The chat has automatic mode off. | The note is `SKIPPED` with the detail `auto_off`, as for WhatsApp. |
| C13 | The recording is a call of two people. | The sender is the contact from the file name, or empty. Speaker separation (`docs/DIARIZATION.md`) gives the two voices. |
| C14 | A long call (more than 30 min). | The decoder limit `too_long` stays. |
| C15 | Recordings of both sides of the user's calls. | The "sent note" rule (I40) does not apply: every recording is transcribed. |
| C16 | The system loses the periodic work (update, data cleared). | The app calls `setPeriodic` at each start when a calls grant exists. |
| C17 | An old version saved the shared chat with the key `calls:calls` or `calls:llamadas`. | The scan uses that chat, with its settings, when no chat has the key `calls`. |
