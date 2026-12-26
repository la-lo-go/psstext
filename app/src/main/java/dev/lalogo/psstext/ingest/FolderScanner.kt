package dev.lalogo.psstext.ingest

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import androidx.core.net.toUri
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.SourceGrant
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.shareDocumentId
import java.io.FileInputStream

/** WhatsApp voice-note file names: PTT-YYYYMMDD-WAnnnn.opus. */
val VOICE_NOTE_NAME = Regex("""PTT-.*\.opus""", RegexOption.IGNORE_CASE)

/** One voice-note file in a granted tree. [shareKey] finds the same file imported by share before (docs/INGEST-FAILURES.md I13). */
data class FoundFile(val source: Source, val tree: Uri, val documentId: String, val name: String, val size: Long, val lastModified: Long) {
    val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
    val shareKey: String get() = shareDocumentId(name, size)
}

/** [youngFiles]: some files are possibly not complete and were skipped (docs/INGEST-FAILURES.md I7). */
data class ScanResult(val files: List<FoundFile>, val youngFiles: Boolean)

/** Lists the voice-note files of each granted tree with DocumentsContract queries. Failure list: docs/INGEST-FAILURES.md. */
class FolderScanner(private val context: Context, private val settings: SettingsRepository) {
    private class Doc(val id: String, val name: String, val isDir: Boolean, val size: Long, val lastModified: Long)

    suspend fun scan(now: Long): ScanResult {
        val results = settings.current().grants.mapNotNull { (id, grant) -> Sources.byId(id)?.let { scanSource(it, grant, now) } }
        return ScanResult(results.flatMap { it.files }.sortedBy { it.lastModified }, results.any { it.youngFiles })
    }

    private suspend fun scanSource(source: Source, grant: SourceGrant, now: Long): ScanResult {
        val tree = grant.treeUri.toUri()
        val granted = context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        val docs = if (granted) (if (source.isCalls) listCalls(tree) else listTree(tree)) else null
        if (docs == null) {
            Log.w(TAG, "grant lost for ${source.id}")
            settings.setGrant(source.id, null)
            return ScanResult(emptyList(), false)
        }
        val voice = docs.filter { (if (source.isCalls) isCallAudio(it.name) else VOICE_NOTE_NAME.matches(it.name)) && it.size > 0 && it.lastModified >= grant.since }
            .let { if (source.isCalls) it.sortedByDescending(Doc::lastModified).take(MAX_CALL_FILES) else it }
        val (young, ready) = voice.partition { isYoung(source, tree, it, now) }
        return ScanResult(ready.map { FoundFile(source, tree, it.id, it.name, it.size, it.lastModified) }, young.isNotEmpty())
    }

    /** True when the file is possibly not complete (docs/INGEST-FAILURES.md I7, C2). */
    private fun isYoung(source: Source, tree: Uri, doc: Doc, now: Long) =
        now - doc.lastModified < WRITE_SETTLE_MS && (source.isCalls || !isWritten(tree, doc, now))

    /** True when the end of a young voice note shows that WhatsApp finished it (docs/INGEST-FAILURES.md I7). */
    private fun isWritten(tree: Uri, doc: Doc, now: Long): Boolean = runCatching {
        when (oggEnd(readTail(DocumentsContract.buildDocumentUriUsingTree(tree, doc.id), doc.size))) {
            OggEnd.STREAM -> true
            OggEnd.PAGE -> now - doc.lastModified >= PAGE_SETTLE_MS
            OggEnd.CUT -> false
        }
    }.getOrDefault(false)

    /** Fails when the file changed after the folder list: the listed time and size are then too old. */
    private fun readTail(uri: Uri, listedSize: Long): ByteArray = context.contentResolver.openFileDescriptor(uri, "r")!!.use { pfd ->
        FileInputStream(pfd.fileDescriptor).use { input ->
            check(input.channel.size() == listedSize)
            input.channel.position((input.channel.size() - OGG_PAGE_MAX).coerceAtLeast(0))
            input.readBytes()
        }
    }

    /**
     * The tree is the voice notes folder (children are week folders) or one week folder (children are files).
     * Null means a revoked grant (I1) or a missing folder (I2).
     */
    private fun listTree(tree: Uri): List<Doc>? = try {
        children(tree, DocumentsContract.getTreeDocumentId(tree))?.let { top ->
            val weeks = top.filter { it.isDir && WEEK.matches(it.name) }.sortedByDescending { it.name }.take(WEEKS)
            top.filterNot { it.isDir } + weeks.flatMap { children(tree, it.id).orEmpty() }
        }
    } catch (e: SecurityException) {
        Log.w(TAG, "tree not readable", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "tree not found", e)
        null
    }

    /** A call recorder writes to a folder, often with subfolders by month or contact: read [CALL_DEPTH] levels (docs/INGEST-FAILURES.md C4). */
    private fun listCalls(tree: Uri): List<Doc>? = try {
        collect(tree, DocumentsContract.getTreeDocumentId(tree), CALL_DEPTH)
    } catch (e: SecurityException) {
        Log.w(TAG, "tree not readable", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "tree not found", e)
        null
    }

    private fun collect(tree: Uri, parentId: String, depth: Int): List<Doc>? {
        val docs = children(tree, parentId) ?: return null
        val deeper = if (depth > 0) docs.filter { it.isDir }.flatMap { collect(tree, it.id, depth - 1).orEmpty() } else emptyList()
        return docs.filterNot { it.isDir } + deeper
    }

    private fun isCallAudio(name: String) = name.substringAfterLast('.', "").lowercase() in CALL_EXTENSIONS

    /** DocumentsProvider gives a null cursor when the document does not exist. */
    private fun children(tree: Uri, parentId: String): List<Doc>? =
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId), PROJECTION, null, null, null)?.use { c ->
            List(c.count) {
                c.moveToPosition(it)
                Doc(
                    id = c.getString(0),
                    name = c.getString(1).orEmpty(),
                    isDir = c.getString(2) == Document.MIME_TYPE_DIR,
                    size = if (c.isNull(3)) 0L else c.getLong(3),
                    lastModified = if (c.isNull(4)) 0L else c.getLong(4),
                )
            }
        }

    private companion object {
        const val TAG = "FolderScanner"
        const val WEEKS = 2
        const val CALL_DEPTH = 2
        const val MAX_CALL_FILES = 500
        val CALL_EXTENSIONS = setOf("amr", "awb", "m4a", "mp3", "aac", "wav", "flac", "ogg", "oga", "opus", "3gp", "3ga", "mka")
        const val WRITE_SETTLE_MS = 3_000L
        const val PAGE_SETTLE_MS = 1_000L
        val WEEK = Regex("""\d{6}""")
        val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
    }
}
