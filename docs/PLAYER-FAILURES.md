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
