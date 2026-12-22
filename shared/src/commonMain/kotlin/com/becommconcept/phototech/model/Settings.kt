package com.becommconcept.phototech.model

enum class ThemeMode(val label: String) { LIGHT("Clair"), DARK("Sombre"), SYSTEM("Système") }

enum class ReminderFrequency(val label: String, val days: Int) {
    OFF("Désactivés", 0),
    DAILY("Chaque jour", 1),
    WEEKLY("Chaque semaine", 7),
    MONTHLY("Chaque mois", 30),
}

enum class SimilarityLevel(val label: String, val maxDistance: Int) {
    STRICT("Strict", 4),
    NORMAL("Normal", 8),
    WIDE("Large", 12),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentIndex: Int = 0,
    val reminder: ReminderFrequency = ReminderFrequency.WEEKLY,
    /** Les captures d'écran plus anciennes que ce nombre de jours sont proposées à la suppression. */
    val screenshotAgeDays: Int = 30,
    val similarity: SimilarityLevel = SimilarityLevel.NORMAL,
    /** Espace libéré depuis l'installation, en octets. */
    val freedBytes: Long = 0,
    /** Photos déjà passées en revue dans le tri rapide. */
    val reviewedIds: Set<Long> = emptySet(),
    /** Suggestions de tags refusées (clé « TYPE:tag »). */
    val dismissedSuggestions: Set<String> = emptySet(),
    /** Photos similaires masquées : identifiant → date (ms) jusqu'à laquelle elles ne ressortent pas. */
    val snoozedSimilar: Map<Long, Long> = emptyMap(),
    /** Photos signalées comme ratées que l'utilisateur a choisi de garder. */
    val keptFailed: Set<Long> = emptySet(),
    val favoriteFilters: Set<PhotoFilter> = emptySet(),
)
