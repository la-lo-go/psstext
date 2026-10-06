package dev.lalogo.psstext.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.ChatCount
import dev.lalogo.psstext.ui.settings.SubScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val statsModule = module {
    viewModelOf(::StatsViewModel)
}

/** [savedMs] is the audio time minus the reading time of the same text (docs/PLAN.md section 10). */
data class StatsUiState(
    val audioMs: Long = 0,
    val notes: Int = 0,
    val savedMs: Long = 0,
    val chats: List<ChatCount> = emptyList(),
)

class StatsViewModel(db: AppDatabase) : ViewModel() {
    val state: StateFlow<StatsUiState> = combine(
        db.notes().observeDoneDuration(),
        db.notes().observeDoneCount(),
        db.notes().observeWordCount(),
        db.chats().observeCounts(),
    ) { audioMs, notes, words, chats ->
        StatsUiState(audioMs, notes, (audioMs - words * MS_PER_WORD).coerceAtLeast(0), chats)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), StatsUiState())

    private companion object {
        /** Reading speed 250 words per minute. */
        const val MS_PER_WORD = 60_000L / 250
        const val STOP_MS = 5_000L
    }
}

@Composable
fun StatsScreen(onBack: () -> Unit) {
    val vm: StatsViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val max = state.chats.maxOfOrNull { it.notes }?.coerceAtLeast(1) ?: 1
    SubScreen(title = stringResource(R.string.stats_title), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Figure(stringResource(R.string.stats_minutes), duration(state.audioMs), Modifier.testTag("stats_minutes")) }
            item { Figure(stringResource(R.string.stats_notes), state.notes.toString(), Modifier.testTag("stats_notes")) }
            item { Figure(stringResource(R.string.stats_saved), duration(state.savedMs), Modifier.testTag("stats_saved"), stringResource(R.string.stats_saved_body)) }
            item {
                Text(stringResource(R.string.stats_per_chat), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            }
            if (state.chats.isEmpty()) item { Text(stringResource(R.string.stats_empty)) }
            items(state.chats) { ChatBar(it, max) }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, valueModifier: Modifier, body: String? = null) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary, modifier = valueModifier)
            body?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ChatBar(count: ChatCount, max: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(count.title ?: stringResource(R.string.no_chat), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(count.notes.toString(), style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(count.notes.toFloat() / max).height(8.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun duration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) {
        stringResource(R.string.stats_value_minutes, minutes)
    } else {
        stringResource(R.string.stats_value_hours, minutes / 60, minutes % 60)
    }
}
