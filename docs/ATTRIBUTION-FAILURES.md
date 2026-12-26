# Attribution failures

Scope: `ingest/NotificationParser.kt`, `ingest/Attribution.kt`, and the chat merge (`NoteRepository.mergeChats`, `ChatDao.findActive`). Plan: `docs/PLAN.md` sections 6.2 and 6.3.
Each line gives the failure, the cause, and the required behavior.

## How a file gets its chat

A WhatsApp voice note file has a name like `PTT-20261006-WA0003.opus`: the date and a counter, with no contact. The notification has the contact and no file. The match key is therefore time, length and source app. The contact is the result, not a key.

1. The source app: the folder says WhatsApp or WhatsApp Business. Only hints of the same source are candidates.
2. The time: the file time and the time when the notification was posted must be within 3 min (A20).
3. The length: the length of the file and the length in the notification text must be within 1 s, when both exist (A21).
4. The nearest hint wins. The note is `CONFIRMED` when no other chat is a close candidate (A22, A23). Else `UNCONFIRMED`: the user decides.
5. The hint gives the chat key, the title and the sender. A hint is used once (A25).

## Notification format

| ID | Failure | Required behavior |
|---|---|---|
| A1 | The text format changes with the locale or the WhatsApp version. | A message is a voice note when its text starts with a microphone emoji (U+1F3A4 or U+1F399), or when it has a known word (English, Spanish, German, French, Italian, Portuguese) and a duration `(m:ss)`. |
| A2 | The duration text is missing. | Keep the hint with no duration. The attribution then uses time only. |
| A3 | The duration has hours (`(1:02:03)`). | The duration pattern accepts an optional hours part. |
| A4 | A text message contains the microphone emoji ("karaoke 🎤"). | The emoji must be at the start of the text (or after "Name: " in the plain text form). |
| A5 | An audio file (not a voice note) has the word "audio" and a duration. | "Audio" alone is not a known word. |
| A6 | The notification has no `MessagingStyle`. | Use `android.title` and `android.text` as one message, with the notification time. |
| A7 | The group title has a count suffix (" (3 messages)", " (3 mensajes)"). | Remove a final "(number word)" part. Known limit: a group name that ends like that loses its end. |
| A8 | The user's own messages are in the chat history of the notification. | Skip messages from the `MessagingStyle` user. |
| A9 | Group summary notification ("5 new messages"). | The parser skips it (`FLAG_GROUP_SUMMARY`). |
| A10 | The chat is renamed. | The chat key is the shortcut ID (stable), else the notification tag, else the title. The scan updates the chat title and the avatar, except the title of a chat that the user renamed (`Chat.renamed`): the user name wins. The listener sets a new avatar at once (`docs/INGEST-FAILURES.md` I30). |
| A11 | The group flag is missing. | A chat is a group when `isGroupConversation` is true, or the shortcut ID ends with `@g.us`, or the channel ID starts with `group_`. |
| A12 | WhatsApp gives a new key for a known contact (no shortcut ID, then a rename changes the title key; or a new shortcut ID after a reinstall). The app shows two chats for one person. | The user merges the chats. All notes of the source chat go to the target. Their attribution does not change. The source row stays with `mergedInto` set, so its key gives the target for new notes. The target keeps its title and settings. Chat lists hide merged chats. |
| A13 | Merges make a chain or a cycle (A into B, then B into C, or B into A). | A merge also moves the chats merged into the source to the target, so each link is one level deep. A merge into a merged chat uses its target. A merge of a chat into itself does nothing. The lookup follows one link only. If the target row is missing or merged, it uses the chat of the key. |

## Matching

| ID | Failure | Required behavior |
|---|---|---|
| A20 | The file time and the notification time are not equal. | Accept candidates with a post time within 3 min of the file time. |
| A21 | The duration text has whole seconds only. | Accept a difference of 1 s or less. Reject a candidate when both durations are known and the difference is larger. |
| A22 | Two chats send a voice note in the same second. | Take the candidate nearest in time. `CONFIRMED` only if the next candidate is 30 s or more farther. Else `UNCONFIRMED`. |
| A28 | Two chats send voice notes of the same length close together, and the first file is attributed before the second notification arrives. The scan runs at once (`docs/INGEST-FAILURES.md` I20), so A22 does not see the second hint. | After each look, mark `CONFIRMED` notes of the last 3 min as `UNCONFIRMED` when the note also fits the hint of an other chat or sender (A21) and the two hints waited for a file at the same time. A hint waits from 5 s before its post time to the time of its file. This marks the two notes, also when the second file comes later. A `MANUAL` note does not change. |
| A23 | Two voice notes of the same chat (and sender) arrive close together. | The chat is the same for both candidates. Mark `CONFIRMED`. |
| A24 | No candidate. | No chat. `UNCONFIRMED`. The scan decides if the note is a sent note (`docs/INGEST-FAILURES.md` I40). |
| A25 | One hint matches two files. | The scan handles files oldest first. It marks the hint as used in the same transaction as the note insert. A used hint is not a candidate again. |
| A26 | The user has WhatsApp notifications off. | No hints. Same as listener access off when the app cannot know: see `docs/INGEST-FAILURES.md` I41 and I42. |
| A27 | A sent note takes the unused hint of a received note in the same window. | Oldest first and the duration check make this rare. The user can change the chat with one tap (`MANUAL`). |
