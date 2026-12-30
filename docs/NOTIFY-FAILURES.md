# Notification failures

Scope: `notify/Notifier.kt`, `notify/CopyReceiver`, and the queue notification of `work/TranscribeWorker.kt`. Plan: `docs/PLAN.md` section 6.8. E2E-NOTIFY checks the items with an ID.

| ID | Failure | Required behavior |
|---|---|---|
| N1 | `POST_NOTIFICATIONS` denied. | Post nothing. The transcription still completes. The Home screen shows the note. |
| N2 | Channel "Transcriptions" disabled by the user. | Post nothing. |
| N3 | Many notes at the same time. | One notification for each note, grouped by chat, one summary for each group. The channel is silent and `onlyAlertOnce` is set. |
| N4 | Lock screen shows private text. | `VISIBILITY_PRIVATE` with a public version "New transcription from <chat>". |
| N5 | App lock on. | The notification never shows the transcript. No Copy and no Share action (they would give the text without authentication). |
| N6 | Share action starts an activity from a receiver. | Android 12 blocks trampolines. Share is an activity `PendingIntent` with a chooser. |
| N7 | Copy action receives a note that the user deleted. | Do nothing. |
| N8 | Chat muted. | Post nothing for that chat. |
| N9 | Tap on a notification for a note in the Trash or a deleted note. | Open the app on Home. |
| N10 | `PendingIntent` request codes collide. | Request code = note ID. Notification ID = note ID. Summary ID = 1 000 000 + chat ID. |
| N11 | No model for the language. | A separate notification with the action "Download <model>". The action enqueues the download with the Wi-Fi rule. |
| N12 | The queue notification does not say whose voice note runs now. | The queue notification (channel "queue") shows the chat of the running note under the progress title, and the sender in a group ("Chat · Sender"). Each request of the queue updates it, so the name changes with the note. |
| N13 | The queue notification names a contact that the user muted, or a note with no chat. | Show no name for a muted chat (N8) and no name for a note with no chat. |
| N14 | The queue notification shows a name on the lock screen. | `VISIBILITY_PRIVATE` with a public version that has the progress and no name. |
| N15 | The user wants a short notification. | Setting "Notification text": Full (default) or Start. Start shows the first 100 characters. Copy and Share use the full text in both modes. The app lock (N5) wins over both: no text at all. |
| N16 | The cut of the Start mode splits a word or a surrogate pair. | Cut at the last space within the limit when it is in the second half of the limit. Else cut at the limit, one position earlier when the cut would split a surrogate pair. Add an ellipsis. Remove spaces and `,;:` before it. A text within the limit stays as it is, with no ellipsis. |
| N17 | One contact posts many notes. | One group for each chat (N3). The group summary has the chat title, the count ("3 new transcriptions"), and one line for each active note, newest first, at most 5 lines: "Sender: start of text". The lines come from the database, not from the active notifications, because a notification that was just posted is not in the list yet. |
| N18 | The app lock is on. | The summary has the count and no lines (N5). |
| N19 | The summary alerts as well as the notes. | Group alert behavior is "children". The channel is silent in any case (N3). |

## Grouped summary written by Gemini Nano

The setting "Summarize grouped notifications" shows only when the phone has AICore. Off is the default.

| ID | Failure | Required behavior |
|---|---|---|
| N30 | A chat has 2 or more note notifications and the setting is on. | Gemini Nano writes one short summary of those notes. It replaces the note lines of the group summary (N17). The title and the count stay. |
| N31 | Gemini Nano is not on the phone, is downloading, or the quota is used up. | Keep the note lines (N17). |
| N32 | `BACKGROUND_USE_BLOCKED`: ML Kit GenAI runs only when the app is the top foreground app. Notes come while the app is closed. | The group shows the note lines. When the user opens the app, the foreground step writes the summary of each group that is still on screen. |
| N33 | The user dismissed the group before the app opened. | Post nothing: only active groups get a summary. |
| N34 | App lock on, or a note of the group has a hiding category. | No summary text: the app lock shows the count only (N18), and a hidden note must not leak through a summary (`docs/CLASSIFY-FAILURES.md` K53). |
| N35 | A second note of the same chat comes while its group is on screen. | The note joins the group. Only the group summary can alert, and only once (`setOnlyAlertOnce`). An alert category keeps its own alert. |
| N36 | The queue channel kept the old importance (Android does not change a channel after its creation). | Each new importance needs a new channel ID, and the app deletes the old channel. The queue channel is `queue_low`, with low importance: no sound, no pop-up, and the negative icon in the status bar. The minimum importance (`queue_min`) hides the icon when no foreground service holds the notification (N39). |
| N37 | The user looks for the model-needed or download notifications in the system settings. | Each type has its own channel, created at the app start: transcriptions, alerts, queue, model needed, model downloads. |
| N38 | A short note shows no queue notification. Android 12 and later wait 10 s before they show the notification of a foreground service, and most notes end before that. | The queue notification asks for immediate display (`FOREGROUND_SERVICE_IMMEDIATE`). |
| N39 | Android refuses the foreground service (`docs/ENGINE-FAILURES.md` Q9), so its notification does not show. | The job posts the same notification with the same ID, and removes it when the job ends or stops. If the process dies, the notification stays until WorkManager runs the request again. |
