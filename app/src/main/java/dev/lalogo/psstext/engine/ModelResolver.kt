package dev.lalogo.psstext.engine

/**
 * Result of the model resolution of docs/PLAN.md 6.4.
 * [language] is the language to give the engine (null: the model detects it). [neededLanguage] is set when no model fits.
 */
data class Resolution(val model: CatalogModel?, val language: String?, val fallback: Boolean, val neededLanguage: String? = null)

/**
 * [language] is the chat language lock, else the global language, else null (unknown).
 * An unknown language accepts a model that detects the language. A model that needs the language gets the phone language (6.5).
 */
fun resolveModel(
    catalog: List<CatalogModel>,
    installed: Set<String>,
    defaultId: String,
    chatModelLock: String?,
    language: String?,
    measuredRtf: Map<String, Double?>,
    phone: String = phoneLanguage(),
): Resolution {
    val available = catalog.filter { it.bundled || it.id in installed }

    fun languageFor(m: CatalogModel): Result<String?> = when {
        language != null -> if (m.supports(language)) Result.success(language) else Result.failure(NoSuchElementException())
        m.detectsLanguage -> Result.success(null)
        m.supports(phone) -> Result.success(phone)
        else -> Result.failure(NoSuchElementException())
    }

    available.firstOrNull { it.id == chatModelLock }?.let { return Resolution(it, languageFor(it).getOrNull(), fallback = false) }
    available.firstOrNull { it.id == defaultId }?.let { m -> languageFor(m).onSuccess { return Resolution(m, it, fallback = false) } }
    val ranked = available.sortedWith(compareByDescending<CatalogModel> { it.quality }.thenBy { measuredRtf[it.id] ?: Double.MAX_VALUE })
    ranked.forEach { m -> languageFor(m).onSuccess { return Resolution(m, it, fallback = true) } }
    return Resolution(null, null, fallback = false, neededLanguage = language ?: phone)
}

/** The model to offer for download when no installed model supports [language]: the smallest download that supports it. */
fun offerFor(catalog: List<CatalogModel>, installed: Set<String>, language: String): CatalogModel? =
    catalog.filter { !it.bundled && it.id !in installed && it.supports(language) }.minByOrNull { it.downloadBytes }
