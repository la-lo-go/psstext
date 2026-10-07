package dev.lalogo.psstext.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.models.DownloadState
import dev.lalogo.psstext.models.ModelManager
import dev.lalogo.psstext.ui.settings.languageName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val modelsModule = module {
    viewModelOf(::ModelsViewModel)
}

/** Model tags of docs/PLAN.md section 3. A chip filters by one tag. */
enum class ModelFlag { DETECTS, PUNCTUATION, TIMESTAMPS, TRANSLATION, INSTALLED }

/** Download size buckets. Bundled models have no download and count as small. */
enum class SizeBucket(val maxBytes: Long) { SMALL(250_000_000), MEDIUM(700_000_000), LARGE(Long.MAX_VALUE) }

fun CatalogModel.sizeBucket(): SizeBucket = SizeBucket.entries.first { downloadBytes < it.maxBytes }

data class ModelCard(
    val model: CatalogModel,
    val installed: Boolean,
    val rtf: Double?,
    val isDefault: Boolean,
    val download: DownloadState?,
) {
    fun has(flag: ModelFlag): Boolean = when (flag) {
        ModelFlag.DETECTS -> model.detectsLanguage
        ModelFlag.PUNCTUATION -> model.punctuation
        ModelFlag.TIMESTAMPS -> model.wordTimestamps
        ModelFlag.TRANSLATION -> model.translates.isNotEmpty()
        ModelFlag.INSTALLED -> installed
    }
}

/** All selected flags must match. Size buckets match any selected bucket. */
data class ModelFilter(val language: String? = null, val flags: Set<ModelFlag> = emptySet(), val sizes: Set<SizeBucket> = emptySet()) {
    fun matches(card: ModelCard): Boolean =
        (language == null || card.model.supports(language)) && flags.all(card::has) && (sizes.isEmpty() || card.model.sizeBucket() in sizes)
}

data class ModelsUiState(
    val cards: List<ModelCard> = emptyList(),
    /** The add-on packs (speaker separation, note categories). They have no default and no filter tags. */
    val packs: List<ModelCard> = emptyList(),
    val languages: List<String> = emptyList(),
    val filter: ModelFilter = ModelFilter(),
    val wifiOnly: Boolean = true,
    val confirmDelete: CatalogModel? = null,
    /** Wi-Fi only is on and the phone has no Wi-Fi: ask before the download. */
    val askMetered: CatalogModel? = null,
)

sealed interface ModelsAction {
    data class SetLanguage(val code: String?) : ModelsAction
    data class ToggleFlag(val flag: ModelFlag) : ModelsAction
    data class ToggleSize(val size: SizeBucket) : ModelsAction
    data class Download(val id: String) : ModelsAction

    /** D3 of docs/DOWNLOAD-FAILURES.md: true downloads on mobile data now, false waits for Wi-Fi. */
    data class AnswerMetered(val allowMetered: Boolean) : ModelsAction
    data object DismissMetered : ModelsAction
    data class Cancel(val id: String) : ModelsAction
    data class SetDefault(val id: String) : ModelsAction
    data class AskDelete(val id: String) : ModelsAction
    data object ConfirmDelete : ModelsAction
    data object DismissDelete : ModelsAction
}

class ModelsViewModel(
    private val catalog: Catalog,
    private val manager: ModelManager,
    private val settings: SettingsRepository,
    db: AppDatabase,
) : ViewModel() {
    private val filter = MutableStateFlow(ModelFilter())
    private val confirm = MutableStateFlow<CatalogModel?>(null)
    private val metered = MutableStateFlow<CatalogModel?>(null)
    private val languages = catalog.models.flatMap { it.languages }.distinct().sortedBy(::languageName)

    private val dialogs = combine(confirm, metered) { c, m -> c to m }

    val state: StateFlow<ModelsUiState> = combine(filter, dialogs, settings.settings, db.models().observe(), manager.observe()) { f, (c, m), s, installed, downloads ->
        val rows = installed.associateBy { it.modelId }
        val cards = catalog.models.map { model ->
            ModelCard(model, model.bundled || model.id in rows, rows[model.id]?.measuredRtf, model.id == s.defaultModelId, downloads[model.id])
        }
        // The default model is first. sortedByDescending is stable, so the catalog order stays for the others.
        val packs = listOf(catalog.speaker, catalog.classifier).map { ModelCard(it, it.id in rows, null, false, downloads[it.id]) }
        ModelsUiState(cards.filter(f::matches).sortedByDescending { it.isDefault }, packs, languages, f, s.wifiOnly, c, m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), ModelsUiState(languages = languages))

    fun onAction(action: ModelsAction) {
        when (action) {
            is ModelsAction.SetLanguage -> filter.update { it.copy(language = action.code) }
            is ModelsAction.ToggleFlag -> filter.update { it.copy(flags = it.flags.toggle(action.flag)) }
            is ModelsAction.ToggleSize -> filter.update { it.copy(sizes = it.sizes.toggle(action.size)) }
            is ModelsAction.Download -> download(action.id)
            is ModelsAction.AnswerMetered -> answerMetered(action.allowMetered)
            ModelsAction.DismissMetered -> metered.value = null
            is ModelsAction.Cancel -> manager.cancel(action.id)
            is ModelsAction.SetDefault -> viewModelScope.launch { settings.setDefaultModel(action.id) }
            is ModelsAction.AskDelete -> confirm.value = catalog.get(action.id)?.takeIf { !it.bundled }
            ModelsAction.ConfirmDelete -> confirmDelete()
            ModelsAction.DismissDelete -> confirm.value = null
        }
    }

    private fun download(id: String) {
        viewModelScope.launch {
            if (!settings.current().wifiOnly || manager.isUnmetered()) {
                manager.download(id, allowMetered = false)
            } else {
                metered.value = catalog.get(id)
            }
        }
    }

    private fun answerMetered(allowMetered: Boolean) {
        val model = metered.value ?: return
        metered.value = null
        viewModelScope.launch { manager.download(model.id, allowMetered) }
    }

    private fun confirmDelete() {
        val model = confirm.value ?: return
        confirm.value = null
        viewModelScope.launch { manager.delete(model.id) }
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item
