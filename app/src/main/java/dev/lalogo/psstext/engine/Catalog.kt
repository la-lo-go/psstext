package dev.lalogo.psstext.engine

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ModelFile(val path: String, val url: String, val sha256: String, val bytes: Long)

/** One entry of assets/catalog.json (docs/PLAN.md section 7). [quality] orders fallback models: higher is better. */
@Serializable
data class CatalogModel(
    val id: String,
    val name: String,
    val engine: String,
    val kind: String,
    val files: List<ModelFile> = emptyList(),
    val ramMb: Int,
    val languages: List<String>,
    val detectsLanguage: Boolean,
    val punctuation: Boolean,
    val wordTimestamps: Boolean,
    val translates: List<String> = emptyList(),
    val license: String,
    val maxChunkSec: Int,
    val quality: Int,
    val bundled: Boolean = false,
    val suggested: Boolean = false,
) {
    val downloadBytes: Long get() = files.sumOf { it.bytes }

    fun supports(language: String): Boolean = language in languages
}

@Serializable
private data class CatalogFile(val version: Int, val models: List<CatalogModel>, val speaker: CatalogModel? = null, val classifier: CatalogModel? = null)

/** The id of the speaker model pack (docs/DIARIZATION.md section 3). It is not a speech model: the resolver never sees it. */
const val SPEAKER_PACK_ID = "speaker-separation"

/** The id of the note category pack (docs/CLASSIFY-FAILURES.md K2). It is not a speech model: the resolver never sees it. */
const val CLASSIFIER_PACK_ID = "classifier-e5"

class Catalog(context: Context) {
    private val file: CatalogFile =
        context.assets.open("catalog.json").use { Json { ignoreUnknownKeys = true }.decodeFromString<CatalogFile>(it.readBytes().decodeToString()) }

    /** The speech models. */
    val models: List<CatalogModel> = file.models

    /** The speaker model pack: two small files for speaker separation. */
    val speaker: CatalogModel = file.speaker ?: error("catalog.json has no speaker pack")

    /** The note category pack: the multilingual-e5-small embedding model and its tokenizer. */
    val classifier: CatalogModel = file.classifier ?: error("catalog.json has no classifier pack")

    fun get(id: String?): CatalogModel? = models.firstOrNull { it.id == id } ?: listOf(speaker, classifier).firstOrNull { it.id == id }

    val suggested: CatalogModel? get() = models.firstOrNull { it.suggested }
}
