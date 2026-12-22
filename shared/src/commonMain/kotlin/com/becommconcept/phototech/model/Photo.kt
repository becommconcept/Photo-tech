package com.becommconcept.phototech.model

/** Une photo de la galerie, telle que lue par la plateforme (MediaStore sur Android). */
data class Photo(
    val id: Long,
    /** Adresse lisible par le chargeur d'images (content://… sur Android). */
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    /** Date de prise de vue en millisecondes, ou date d'ajout à défaut. */
    val dateTakenMillis: Long,
    val dateModifiedSeconds: Long,
    val year: Int,
    /** Mois de 1 à 12. */
    val month: Int,
    val day: Int,
    val width: Int,
    val height: Int,
    /** Dossier relatif, par exemple « DCIM/Camera/ » ou « Pictures/Screenshots/ ». */
    val folder: String,
    val mimeType: String,
    /** Durée en millisecondes pour une vidéo, 0 pour une photo. */
    val durationMs: Long = 0,
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")

    val pixels: Long get() = width.toLong() * height.toLong()

    val folderName: String
        get() = folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder }

    val isScreenshot: Boolean
        get() {
            val f = folder.lowercase()
            val n = name.lowercase()
            return "screenshot" in f || "capture" in f || "screenshot" in n || n.startsWith("capture d")
        }

    /** Application de messagerie d'où vient l'image, ou null. */
    val messagingSource: String?
        get() {
            val f = folder.lowercase()
            return MESSAGING_APPS.firstOrNull { (key, _) -> key in f }?.second
        }

    companion object {
        private val MESSAGING_APPS = listOf(
            "whatsapp" to "WhatsApp",
            "telegram" to "Telegram",
            "messenger" to "Messenger",
            "signal" to "Signal",
            "viber" to "Viber",
            "snapchat" to "Snapchat",
            "instagram" to "Instagram",
            "facebook" to "Facebook",
        )
    }
}

/** Groupe de photos identiques ou très ressemblantes. */
data class DuplicateGroup(
    val photos: List<Photo>,
    /** Photo conseillée à garder. */
    val keep: Photo,
    val exact: Boolean,
) {
    val others: List<Photo> get() = photos.filter { it.id != keep.id }
    val reclaimableBytes: Long get() = others.sumOf { it.sizeBytes }
}

enum class AccessState { NONE, PARTIAL, FULL }
