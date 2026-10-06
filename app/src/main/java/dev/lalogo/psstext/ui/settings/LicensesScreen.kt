package dev.lalogo.psstext.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.lalogo.psstext.R

/** [license] is an SPDX ID. [licenseText] replaces it when the terms have no SPDX ID. */
private data class Notice(val name: String, val holder: String, val license: String? = null, @param:StringRes val licenseText: Int? = null)

private val notices = listOf(
    Notice("Psstext", "Lalo", "Apache-2.0"),
    Notice("Whistle, Needle", "Cactus Compute", "Apache-2.0"),
    Notice("sherpa-onnx", "Xiaomi Corporation, k2-fsa", "Apache-2.0"),
    Notice("ONNX Runtime", "Microsoft Corporation", "MIT"),
    Notice("Silero VAD", "Silero Team", "MIT"),
    Notice("NVIDIA Canary, NVIDIA Parakeet", "NVIDIA Corporation", "CC-BY-4.0"),
    Notice("OpenAI Whisper", "OpenAI", "MIT"),
    Notice("FLEURS (speed test clip)", "Google", "CC-BY-4.0"),
    Notice("Material Symbols", "Google", "Apache-2.0"),
    Notice("AndroidX, Jetpack Compose, Room, WorkManager, DataStore", "The Android Open Source Project", "Apache-2.0"),
    Notice("MaterialKolor", "Jordon de Hoog", "MIT"),
    Notice("Koin", "Kotzilla, Koin contributors", "Apache-2.0"),
    Notice("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains s.r.o.", "Apache-2.0"),
    Notice("ML Kit", "Google", licenseText = R.string.licenses_mlkit_terms),
)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    SubScreen(title = stringResource(R.string.licenses_title), onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(notices) { n ->
                val license = n.licenseText?.let { stringResource(it) } ?: n.license.orEmpty()
                ListItem(
                    headlineContent = { Text(n.name) },
                    supportingContent = { Text(stringResource(R.string.licenses_entry, n.holder, license)) },
                )
            }
        }
    }
}
