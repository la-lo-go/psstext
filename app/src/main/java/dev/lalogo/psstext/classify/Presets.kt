package dev.lalogo.psstext.classify

import android.content.Context
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.room.withTransaction
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagExample

/** The preset categories: made once, when the category pack is installed, in the UI language (docs/CLASSIFY-FAILURES.md K33). */
object Presets {
    private class Preset(@StringRes val name: Int, @StringRes val description: Int, @ArrayRes val examples: Int, val alert: Boolean, val hide: Boolean)

    private val all = listOf(
        Preset(R.string.preset_urgent, R.string.preset_urgent_description, R.array.preset_urgent_examples, alert = true, hide = false),
        Preset(R.string.preset_sensitive, R.string.preset_sensitive_description, R.array.preset_sensitive_examples, alert = false, hide = true),
        Preset(R.string.preset_sad, R.string.preset_sad_description, R.array.preset_sad_examples, alert = false, hide = false),
    )

    suspend fun ensure(context: Context, db: AppDatabase, settings: SettingsRepository) {
        if (settings.current().presetsDone) return
        val res = context.resources
        db.withTransaction {
            all.forEach { p ->
                val name = res.getString(p.name)
                // K33: a user tag with the same name becomes the category. Its user tags stay.
                val existing = db.tags().find(name)
                val tag = Tag(id = existing?.id ?: 0, name = existing?.name ?: name, auto = true, description = res.getString(p.description), alert = p.alert, hide = p.hide)
                val id = if (existing != null) existing.id.also { db.tags().update(tag) } else db.tags().insert(tag)
                res.getStringArray(p.examples).forEach { db.tags().insertExample(TagExample(tagId = id, text = it, positive = true)) }
            }
        }
        settings.setPresetsDone()
    }
}
