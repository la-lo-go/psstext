# Player failures

Scope: `ui/chat/NotePlayer.kt` (`ChatPlayer`, `PlayerBar`) and `playback/NotePlaybackService.kt`. Plan: `docs/PLAN.md` section 10.

| ID | Failure | Required behavior |
|---|---|---|
| P1 | `MediaPlayer.setPlaybackParams` with a speed above zero starts the playback when the player is prepared. A speed change on a paused note would start it. | Keep the speed in the player. Apply it right after `start()`. A change while the note plays applies at once. A change while the note is paused applies at the next start. |
| P2 | The device does not support the speed (the call throws `IllegalArgumentException` or `IllegalStateException`). | Catch it. Go back to 1x, keep the playback, save 1x. |
| P3 | The word highlight drifts at a speed other than 1x. | The position uses the media clock and its rate (`heardMs`). The rate already includes the speed. No extra rule. |
| P4 | A note ends, then plays again. | The speed is applied at each start, not once at the creation of the player. |
| P5 | The user opens a note of an other chat or note. | The speed is a global setting. A new player starts at the saved speed. |
| P6 | The pitch rises with the speed. | Set the pitch to 1.0: the voice keeps its tone. |
| P7 | The speeds above 2x are hard to hear. | Known limit: the values are 1x, 1.5x, 2x, 2.5x and 3x. The user cycles through them with one tap. |
| P8 | In the first Ogg page of a note, the media clock stays at the seek position until the sound starts. Then it jumps ahead (to 1127 ms on a Galaxy S24 Ultra while the sound starts at 0 ms) and keeps that lead to the end. The highlight is ahead of the voice. A tap on a later word has no jump. | Each start seeks. The first clock value after the clock moves gives the jump. A jump of more than 200 ms is subtracted from the position until the next seek. A resume starts from the corrected position, not from the clock value. |
| P9 | The current word is bold. The wider word moves the next words and can change the line breaks at each word. | The current word keeps its weight. A pill behind the word shows it. The pill slides from word to word. It jumps with no animation to the first word and to a new line. |
| P10 | The pill of a word at the start or the end of a line is cut: the box of the folded text clips at the text edge. | The text box is wider than the text by the pill room on each side, and the text pads itself by the same room. The text stays at the same x. |

## Playback from the notification

The transcription notification has the action Play. A foreground service of type `mediaPlayback` plays the note. E2E-NOTIFY-PLAY checks the items with a star.

| ID | Failure | Required behavior |
|---|---|---|
| P20 | A note plays from the notification and the user starts a note in the app, or the opposite. The two notes play at the same time. | Only one player can be active. A start of one pauses the other, with the setting of P21 on or off. |
| P21 | Music plays in an other app. | Setting "Pause other audio", off by default. Off: the note plays over the music, and the start of other audio does not pause the note. On: a transient focus request pauses the music, which continues after the note. Other audio that starts pauses the note. A short sound (duck) does not. |
| P22 | A phone call is active or starts. | The notification player does not start during a call. The chat player starts, because the user is on the screen. A call that starts pauses the two players: the audio mode shows it also with the setting of P21 off. |
| P23 | The notification goes away between the tap and the start of the service. | The service calls `startForeground` with a placeholder, removes it, and stops. Without that call the system stops the app. |
| P24 | App lock on, or a category hides the note. | The notification has no Play action. A notification from before the app lock still has it: the service reads the setting and does not play. |
| P25 | WhatsApp deleted the file, or the folder grant ended. | Show "Audio no longer available". The action goes back to Play. |
| P26 | The user dismisses the notification while the note plays (Android 14 and later). | The playback stops. The notification does not come back. |
| P27* | The user pauses, and the system then stops the process. | The Play action keeps the position. The service ends at each pause. A resume starts 1.2 s before the pause, because the media clock can be ahead of the sound (P8). |
| P28* | The note ends. | The service stops. The action goes back to Play, from the start. |
| P29 | The user disconnects the headphones. | Pause. A private note must not continue on the speaker. |
| P30 | The user taps Play on a second notification. | The first note pauses and its action goes back to Play. The second note plays. |
| P31 | The screen goes off. | The player holds a partial wake lock while it plays. |
| P32 | The user transcribes the note again while it plays. | Known limit: the new notification shows Play while the note plays. A tap starts the note again. |

## Phone at the ear

Scope: `playback/EarSwitch.kt`, for the chat player and the notification player.

| ID | Failure | Required behavior |
|---|---|---|
| P40 | The user puts the phone to the ear while a note plays. The loudspeaker continues. | The note continues on the earpiece only, with the call volume. The player opens the note again with the voice usage, because `MediaPlayer` cannot change its attributes after `prepare`. Away from the ear, the note pauses: a private note must not continue on the loudspeaker. The next Play uses the loudspeaker, from the same position. |
| P41 | The cheek touches the screen. | The screen is off while the phone is at the ear. |
| P42 | Headphones are connected and something covers the sensor. | No change: the sound stays in the headphones and the screen stays on. |
| P43 | The device has no earpiece or no proximity sensor (tablet). | No change of the speaker. |
| P44 | The note ends or pauses at the ear. The screen comes on against the cheek. | The screen stays off until the phone moves away. |
| P45 | The next note starts after a note that ended at the ear. | Each start listens to the sensor again and selects the speaker again. |
| P46 | The sensor uses battery when no note plays. | Listen only while a note plays. |
| P47 | The phone is in a pocket or face down while a note plays. | Known limit: the sensor cannot tell it from an ear, so the note goes to the earpiece. |
