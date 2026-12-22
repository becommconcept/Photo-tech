package com.becommconcept.phototech.model

enum class VaultStatus { NOT_CREATED, LOCKED, UNLOCKED }

/** Une photo ou une vidéo rangée dans le coffre. Ces informations sont chiffrées elles aussi. */
data class VaultItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val folder: String,
    val dateTakenMillis: Long,
    val sizeBytes: Long,
    val tags: Set<String>,
    val albums: List<String>,
    /** Durée en millisecondes pour une vidéo, 0 pour une photo. */
    val durationMs: Long = 0,
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
}

sealed interface UnlockResult {
    data object Ok : UnlockResult
    data class WrongCode(val triesLeft: Int) : UnlockResult
    /** Trop d'essais : il faut attendre ce nombre de secondes. */
    data class Wait(val seconds: Long) : UnlockResult
    data object Failed : UnlockResult
}

/** Force de la compression. */
enum class CompressionLevel(
    val label: String,
    val detail: String,
    /** Photos : plus grand côté et qualité JPEG. */
    val maxSide: Int,
    val quality: Int,
    /** Vidéos : hauteur maximale (petit côté) et débit en bits par seconde. */
    val videoHeight: Int,
    val videoBitrate: Int,
) {
    LIGHT(
        "Légère", "Photos : même définition, différence presque invisible. Vidéos : 1080p.",
        8192, 80, 1080, 8_000_000,
    ),
    STRONG(
        "Forte", "Photos : 2560 px, suffisant pour l'écran et les tirages 10 × 15. Vidéos : 720p.",
        2560, 80, 720, 3_500_000,
    ),
}
