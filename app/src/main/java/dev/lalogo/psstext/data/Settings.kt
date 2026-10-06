package dev.lalogo.psstext.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class BatteryMode { NOW, NOT_LOW, CHARGING }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** A persisted SAF tree grant. The scan ignores files older than [since]: the first grant must not transcribe the full history. */
data class SourceGrant(val treeUri: String, val since: Long)

data class AppSettings(
    val onboardingDone: Boolean = false,
    val defaultModelId: String = BUNDLED_MODEL_ID,
    val globalLanguage: String? = null,
    val translateTarget: String? = null,
    val batteryMode: BatteryMode = BatteryMode.NOT_LOW,
    val wifiOnly: Boolean = true,
    val appLock: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val grants: Map<String, SourceGrant> = emptyMap(),
)

const val BUNDLED_MODEL_ID = "whistle"

private val Context.store by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val onboarding = booleanPreferencesKey("onboarding_done")
        val defaultModel = stringPreferencesKey("default_model")
        val language = stringPreferencesKey("global_language")
        val target = stringPreferencesKey("translate_target")
        val battery = stringPreferencesKey("battery_mode")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val appLock = booleanPreferencesKey("app_lock")
        val theme = stringPreferencesKey("theme")
        fun grantUri(source: String) = stringPreferencesKey("grant_uri_$source")
        fun grantSince(source: String) = longPreferencesKey("grant_since_$source")
    }

    val settings: Flow<AppSettings> = context.store.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    private fun read(p: Preferences) = AppSettings(
        onboardingDone = p[Keys.onboarding] ?: false,
        defaultModelId = p[Keys.defaultModel] ?: BUNDLED_MODEL_ID,
        globalLanguage = p[Keys.language],
        translateTarget = p[Keys.target],
        batteryMode = p[Keys.battery]?.let { runCatching { BatteryMode.valueOf(it) }.getOrNull() } ?: BatteryMode.NOT_LOW,
        wifiOnly = p[Keys.wifiOnly] ?: true,
        appLock = p[Keys.appLock] ?: false,
        theme = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
        grants = Sources.all.mapNotNull { s -> p[Keys.grantUri(s.id)]?.let { s.id to SourceGrant(it, p[Keys.grantSince(s.id)] ?: 0L) } }.toMap(),
    )

    suspend fun setOnboardingDone(done: Boolean) = context.store.edit { it[Keys.onboarding] = done }
    suspend fun setDefaultModel(id: String) = context.store.edit { it[Keys.defaultModel] = id }
    suspend fun setGlobalLanguage(lang: String?) = context.store.edit { p -> lang?.let { p[Keys.language] = it } ?: p.remove(Keys.language) }
    suspend fun setTranslateTarget(lang: String?) = context.store.edit { p -> lang?.let { p[Keys.target] = it } ?: p.remove(Keys.target) }
    suspend fun setBatteryMode(mode: BatteryMode) = context.store.edit { it[Keys.battery] = mode.name }
    suspend fun setWifiOnly(on: Boolean) = context.store.edit { it[Keys.wifiOnly] = on }
    suspend fun setAppLock(on: Boolean) = context.store.edit { it[Keys.appLock] = on }
    suspend fun setTheme(mode: ThemeMode) = context.store.edit { it[Keys.theme] = mode.name }

    suspend fun setGrant(source: String, grant: SourceGrant?) = context.store.edit { p ->
        if (grant == null) {
            p.remove(Keys.grantUri(source))
            p.remove(Keys.grantSince(source))
        } else {
            p[Keys.grantUri(source)] = grant.treeUri
            p[Keys.grantSince(source)] = grant.since
        }
    }
}
