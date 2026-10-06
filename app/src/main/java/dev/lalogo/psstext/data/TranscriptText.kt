package dev.lalogo.psstext.data

import android.content.Context
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Transcript
import dev.lalogo.psstext.engine.decodeTurns
import dev.lalogo.psstext.engine.labeled

/** The label of a speaker in text that leaves the app: "Speaker 1" (docs/DIARIZATION.md S24). */
fun Context.speakerLabel(speaker: Int): String = getString(R.string.speaker_label, speaker + 1)

/** The text for copy, share, the notification and the edit field: the translation, else the turns with labels, else the plain text. */
fun Transcript.displayText(label: (Int) -> String): String = translation ?: ownText(label)

/** The text in the language of the audio: the turns with labels, else the plain text. */
fun Transcript.ownText(label: (Int) -> String): String = decodeTurns(turnsJson)?.labeled(label) ?: text

fun Transcript.displayText(context: Context): String = displayText(context::speakerLabel)
