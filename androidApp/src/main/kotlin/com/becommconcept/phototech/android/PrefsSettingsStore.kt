package com.becommconcept.phototech.android

import android.content.Context
import com.becommconcept.phototech.domain.SettingsStore
import com.becommconcept.phototech.model.AppSettings
import com.becommconcept.phototech.model.PhotoFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

class PrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    /** Liste des photos déjà triées, à part car elle peut être longue. */
    private val reviewedFile = File(context.filesDir, "reviewed.txt")

    private val _settings = MutableStateFlow(load())
    override val settings: StateFlow<AppSettings> = _settings

    private fun load(): AppSettings {
        val d = AppSettings()
        val reviewed = runCatching {
            if (reviewedFile.exists()) reviewedFile.readLines().mapNotNull { it.toLongOrNull() }.toSet() else emptySet()
        }.getOrDefault(emptySet())
        return AppSettings(
            themeMode = enumOr(prefs.getString("theme", null), d.themeMode),
            accentIndex = prefs.getInt("accent", d.accentIndex),
            reminder = enumOr(prefs.getString("reminder", null), d.reminder),
            screenshotAgeDays = prefs.getInt("screenshotAge", d.screenshotAgeDays),
            similarity = enumOr(prefs.getString("similarity", null), d.similarity),
            freedBytes = prefs.getLong("freed", d.freedBytes),
            reviewedIds = reviewed,
            dismissedSuggestions = prefs.getStringSet("dismissed", emptySet()).orEmpty().toSet(),
            snoozedSimilar = prefs.getStringSet("snoozed", emptySet()).orEmpty().mapNotNull { e ->
                val (id, until) = e.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                (id.toLongOrNull() ?: return@mapNotNull null) to (until.toLongOrNull() ?: return@mapNotNull null)
            }.toMap(),
            keptFailed = prefs.getStringSet("keptFailed", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
            favoriteFilters = prefs.getStringSet("favoriteFilters", emptySet()).orEmpty()
                .mapNotNull { n -> PhotoFilter.entries.firstOrNull { it.name == n } }.toSet(),
        )
    }

    override fun update(transform: (AppSettings) -> AppSettings) {
        val before = _settings.value
        _settings.update(transform)
        val s = _settings.value
        prefs.edit()
            .putString("theme", s.themeMode.name)
            .putInt("accent", s.accentIndex)
            .putString("reminder", s.reminder.name)
            .putInt("screenshotAge", s.screenshotAgeDays)
            .putString("similarity", s.similarity.name)
            .putLong("freed", s.freedBytes)
            .putStringSet("dismissed", s.dismissedSuggestions)
            .putStringSet("snoozed", s.snoozedSimilar.map { (id, until) -> "$id:$until" }.toSet())
            .putStringSet("keptFailed", s.keptFailed.map { it.toString() }.toSet())
            .putStringSet("favoriteFilters", s.favoriteFilters.map { it.name }.toSet())
            .apply()
        if (s.reviewedIds != before.reviewedIds) {
            runCatching { reviewedFile.writeText(s.reviewedIds.joinToString("\n")) }
        }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

}
