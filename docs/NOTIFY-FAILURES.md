# Notification failures

Scope: `notify/Notifier.kt`, `notify/CopyReceiver`. Plan: `docs/PLAN.md` section 6.8. E2E-NOTIFY checks the items with an ID.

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
