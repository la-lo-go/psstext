package dev.lalogo.psstext.ui.chat

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.export.ExportFormat
import dev.lalogo.psstext.export.Exporter
import dev.lalogo.psstext.ui.components.PsstextDialog
import dev.lalogo.psstext.ui.components.PsstextTextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Export of a chat ([noteId] null) or of one note (docs/EXPORT-FAILURES.md). The user picks the format, then the system
 * file picker asks for the place. [onResult] gets true or false when a write ended, and null when the user cancelled (X10).
 */
@Composable
fun ChatExport(chatTitle: String, notes: List<NoteItem>, noteId: Long?, onResult: (Boolean?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember(notes, noteId) { if (noteId == null) notes else notes.filter { it.note.id == noteId } }
    val label: (Int) -> String = { context.getString(R.string.speaker_label, it + 1) }
    val subtitles = noteId != null && items.firstOrNull()?.let { Exporter.cues(it, label).isNotEmpty() } == true
    val formats = listOf(ExportFormat.TXT, ExportFormat.MARKDOWN) + if (subtitles) listOf(ExportFormat.SRT, ExportFormat.VTT) else emptyList()
    val hasTranslation = items.any { it.transcript?.translation != null }
    var translation by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<ExportFormat?>(null) }
    val launchers = ExportFormat.entries.associateWith { format ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri ->
            if (uri == null) {
                onResult(null)
            } else {
                scope.launch { onResult(write(context, uri, build(chatTitle, items, noteId, format, translation, label))) }
            }
        }
    }
    PsstextDialog(
        onDismiss = { onResult(null) },
        title = stringResource(R.string.chat_export_title),
        confirmButton = { PsstextTextButton(onClick = { onResult(null) }) { Text(stringResource(R.string.cancel)) } },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            formats.forEach { format ->
                ListItem(
                    headlineContent = { Text(stringResource(format.label())) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth().clickable {
                        picked = format
                        launchers.getValue(format).launch(Exporter.fileName(chatTitle, format))
                    }.testTag("export_${format.name}"),
                )
            }
            if (hasTranslation) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.chat_export_translation)) },
                    trailingContent = { Switch(checked = translation, onCheckedChange = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clickable { translation = !translation }.testTag("export_translation"),
                )
            }
        }
    }
}

private fun ExportFormat.label(): Int = when (this) {
    ExportFormat.TXT -> R.string.chat_export_txt
    ExportFormat.MARKDOWN -> R.string.chat_export_md
    ExportFormat.SRT -> R.string.chat_export_srt
    ExportFormat.VTT -> R.string.chat_export_vtt
}

private fun build(title: String, items: List<NoteItem>, noteId: Long?, format: ExportFormat, translation: Boolean, label: (Int) -> String): String {
    val zone = ZoneId.systemDefault()
    return if (noteId == null) Exporter.chat(title, items, format, zone, translation, label) else Exporter.note(items.first(), format, zone, translation, label)
}

/** X11: a failed write gives false and no crash. The write runs off the main thread (X14). */
private suspend fun write(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
}
