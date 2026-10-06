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
    val languages: List<String> = emptyList(),
    val filter: ModelFilter = ModelFilter(),
    val wifiOnly: Boolean = true,
    val confirmDelete: CatalogModel? = null,
)

sealed interface ModelsAction {
    data class SetLanguage(val code: String?) : ModelsAction
    data class ToggleFlag(val flag: ModelFlag) : ModelsAction
    data class ToggleSize(val size: SizeBucket) : ModelsAction
    data class Download(val id: String, val allowMetered: Boolean) : ModelsAction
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
    private val languages = catalog.models.flatMap { it.languages }.distinct().sortedBy(::languageName)

    val state: StateFlow<ModelsUiState> = combine(filter, confirm, settings.settings, db.models().observe(), manager.observe()) { f, c, s, installed, downloads ->
        val rows = installed.associateBy { it.modelId }
        val cards = catalog.models.map { m ->
            ModelCard(m, m.bundled || m.id in rows, rows[m.id]?.measuredRtf, m.id == s.defaultModelId, downloads[m.id])
        }
        ModelsUiState(cards.filter(f::matches), languages, f, s.wifiOnly, c)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), ModelsUiState(languages = languages))

    fun onAction(action: ModelsAction) {
        when (action) {
            is ModelsAction.SetLanguage -> filter.update { it.copy(language = action.code) }
            is ModelsAction.ToggleFlag -> filter.update { it.copy(flags = it.flags.toggle(action.flag)) }
            is ModelsAction.ToggleSize -> filter.update { it.copy(sizes = it.sizes.toggle(action.size)) }
            is ModelsAction.Download -> viewModelScope.launch { manager.download(action.id, action.allowMetered) }
            is ModelsAction.Cancel -> manager.cancel(action.id)
            is ModelsAction.SetDefault -> viewModelScope.launch { settings.setDefaultModel(action.id) }
            is ModelsAction.AskDelete -> confirm.value = catalog.get(action.id)?.takeIf { !it.bundled }
            ModelsAction.ConfirmDelete -> {
                val model = confirm.value ?: return
                confirm.value = null
                viewModelScope.launch { manager.delete(model.id) }
            }
            ModelsAction.DismissDelete -> confirm.value = null
        }
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item
