# Player failures

Scope: `ui/chat/NotePlayer.kt` (`ChatPlayer`, `PlayerBar`). Plan: `docs/PLAN.md` section 10.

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
