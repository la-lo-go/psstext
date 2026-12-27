package dev.lalogo.psstext.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class BatteryMode { NOW, NOT_LOW, CHARGING }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How much of the transcript a notification shows. Copy and Share always use the full text (docs/NOTIFY-FAILURES.md N15). */
enum class NotifyText { START, FULL }

/** Palette styles of the color generator. Used only when [Appearance.dynamicColor] is off. */
enum class ColorStyle { TONAL_SPOT, VIBRANT, EXPRESSIVE, RAINBOW, FRUIT_SALAD, CONTENT, FIDELITY, NEUTRAL, MONOCHROME }

/** [accent] null is the brand color. Dynamic colors win while [dynamicColor] is on; the stored accent stays for later. */
data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accent: Long? = null,
    val style: ColorStyle = ColorStyle.TONAL_SPOT,
    val amoled: Boolean = false,
)

/**
 * A persisted SAF tree grant. The scan ignores files older than [since]: the first grant must not transcribe the full history.
 * [failedAt]: the first of the scans in a row that could not read the folder (docs/INGEST-FAILURES.md I2).
 */
data class SourceGrant(val treeUri: String, val since: Long, val failedAt: Long? = null)

data class AppSettings(
    val onboardingDone: Boolean = false,
    val defaultModelId: String = BUNDLED_MODEL_ID,
    val globalLanguage: String? = null,
    val translateTarget: String? = null,
    val batteryMode: BatteryMode = BatteryMode.NOT_LOW,
    val wifiOnly: Boolean = true,
    val appLock: Boolean = false,
    val notifyText: NotifyText = NotifyText.FULL,
    val playbackSpeed: Float = 1f,
    val autoDeleteDays: Int = 0,
    val appearance: Appearance = Appearance(),
    val grants: Map<String, SourceGrant> = emptyMap(),
    /** The preset categories were made once. A user who deletes them does not get them back (docs/CLASSIFY-FAILURES.md K33). */
    val presetsDone: Boolean = false,
    /** Gemini Nano checks unclear notes when the app opens (K40 to K45). */
    val nanoCheck: Boolean = true,
    /** Gemini Nano writes the text of the grouped notification of a chat (docs/NOTIFY-FAILURES.md N30). */
    val nanoSummary: Boolean = false,
)

const val BUNDLED_MODEL_ID = "whistle"

/** The values of "Delete old notes" in days. 0 is off (docs/RETENTION-FAILURES.md). */
val AUTO_DELETE_DAYS = listOf(0, 30, 90, 180, 365)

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
        val notifyText = stringPreferencesKey("notify_text")
        val playbackSpeed = floatPreferencesKey("playback_speed")
        val autoDeleteDays = intPreferencesKey("auto_delete_days")
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val accent = longPreferencesKey("accent")
        val style = stringPreferencesKey("color_style")
        val amoled = booleanPreferencesKey("amoled")
        val presetsDone = booleanPreferencesKey("presets_done")
        val nanoCheck = booleanPreferencesKey("nano_check")
        val nanoSummary = booleanPreferencesKey("nano_summary")
        fun grantUri(source: String) = stringPreferencesKey("grant_uri_$source")
        fun grantSince(source: String) = longPreferencesKey("grant_since_$source")
        fun grantFailed(source: String) = longPreferencesKey("grant_failed_$source")
    }

    val settings: Flow<AppSettings> = context.store.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    private fun read(p: Preferences) = readBase(p).copy(
        presetsDone = p[Keys.presetsDone] ?: false,
        nanoCheck = p[Keys.nanoCheck] ?: true,
        nanoSummary = p[Keys.nanoSummary] ?: false,
    )

    private fun readBase(p: Preferences) = AppSettings(
        onboardingDone = p[Keys.onboarding] ?: false,
        defaultModelId = p[Keys.defaultModel] ?: BUNDLED_MODEL_ID,
        globalLanguage = p[Keys.language],
        translateTarget = p[Keys.target],
        batteryMode = p[Keys.battery]?.let { runCatching { BatteryMode.valueOf(it) }.getOrNull() } ?: BatteryMode.NOT_LOW,
        wifiOnly = p[Keys.wifiOnly] ?: true,
        appLock = p[Keys.appLock] ?: false,
        notifyText = p[Keys.notifyText]?.let { runCatching { NotifyText.valueOf(it) }.getOrNull() } ?: NotifyText.FULL,
        playbackSpeed = p[Keys.playbackSpeed] ?: 1f,
        autoDeleteDays = p[Keys.autoDeleteDays] ?: 0,
        appearance = readAppearance(p),
        grants = Sources.scanned.mapNotNull { s -> p[Keys.grantUri(s.id)]?.let { s.id to SourceGrant(it, p[Keys.grantSince(s.id)] ?: 0L, p[Keys.grantFailed(s.id)]) } }.toMap(),
    )

    private fun readAppearance(p: Preferences) = Appearance(
        mode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
        dynamicColor = p[Keys.dynamicColor] ?: true,
        accent = p[Keys.accent],
        style = p[Keys.style]?.let { runCatching { ColorStyle.valueOf(it) }.getOrNull() } ?: ColorStyle.TONAL_SPOT,
        amoled = p[Keys.amoled] ?: false,
    )

    suspend fun setOnboardingDone(done: Boolean) = context.store.edit { it[Keys.onboarding] = done }
    suspend fun setPresetsDone() = context.store.edit { it[Keys.presetsDone] = true }
    suspend fun setNanoCheck(on: Boolean) = context.store.edit { it[Keys.nanoCheck] = on }
    suspend fun setNanoSummary(on: Boolean) = context.store.edit { it[Keys.nanoSummary] = on }
    suspend fun setDefaultModel(id: String) = context.store.edit { it[Keys.defaultModel] = id }
    suspend fun setGlobalLanguage(lang: String?) = context.store.edit { p -> lang?.let { p[Keys.language] = it } ?: p.remove(Keys.language) }
    suspend fun setTranslateTarget(lang: String?) = context.store.edit { p -> lang?.let { p[Keys.target] = it } ?: p.remove(Keys.target) }
    suspend fun setBatteryMode(mode: BatteryMode) = context.store.edit { it[Keys.battery] = mode.name }
    suspend fun setWifiOnly(on: Boolean) = context.store.edit { it[Keys.wifiOnly] = on }
    suspend fun setAppLock(on: Boolean) = context.store.edit { it[Keys.appLock] = on }
    suspend fun setNotifyText(mode: NotifyText) = context.store.edit { it[Keys.notifyText] = mode.name }
    suspend fun setPlaybackSpeed(speed: Float) = context.store.edit { it[Keys.playbackSpeed] = speed }
    suspend fun setAutoDeleteDays(days: Int) = context.store.edit { it[Keys.autoDeleteDays] = days }
    suspend fun setTheme(mode: ThemeMode) = context.store.edit { it[Keys.theme] = mode.name }
    suspend fun setDynamicColor(on: Boolean) = context.store.edit { it[Keys.dynamicColor] = on }
    suspend fun setAccent(argb: Long?) = context.store.edit { p -> argb?.let { p[Keys.accent] = it } ?: p.remove(Keys.accent) }
    suspend fun setColorStyle(style: ColorStyle) = context.store.edit { it[Keys.style] = style.name }
    suspend fun setAmoled(on: Boolean) = context.store.edit { it[Keys.amoled] = on }

    suspend fun setGrantFailed(source: String, at: Long?) = context.store.edit { p -> at?.let { p[Keys.grantFailed(source)] = it } ?: p.remove(Keys.grantFailed(source)) }

    suspend fun setGrant(source: String, grant: SourceGrant?) = context.store.edit { p ->
        p.remove(Keys.grantFailed(source))
        if (grant == null) {
            p.remove(Keys.grantUri(source))
            p.remove(Keys.grantSince(source))
        } else {
            p[Keys.grantUri(source)] = grant.treeUri
            p[Keys.grantSince(source)] = grant.since
        }
    }
}
