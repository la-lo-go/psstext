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
private data class CatalogFile(val version: Int, val models: List<CatalogModel>)

class Catalog(context: Context) {
    val models: List<CatalogModel> =
        context.assets.open("catalog.json").use { Json { ignoreUnknownKeys = true }.decodeFromString<CatalogFile>(it.readBytes().decodeToString()).models }

    fun get(id: String?): CatalogModel? = models.firstOrNull { it.id == id }

    val suggested: CatalogModel? get() = models.firstOrNull { it.suggested }
}
