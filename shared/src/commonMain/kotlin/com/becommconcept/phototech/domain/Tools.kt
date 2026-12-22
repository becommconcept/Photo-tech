package com.becommconcept.phototech.domain

import androidx.compose.ui.graphics.ImageBitmap
import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoFilter
import com.becommconcept.phototech.model.UnlockResult
import com.becommconcept.phototech.model.VaultItem
import com.becommconcept.phototech.model.VaultStatus
import kotlinx.coroutines.flow.StateFlow

/** Comparaison avant / après une compression. */
class CompressionPreview(val before: ImageBitmap, val after: ImageBitmap, val beforeBytes: Long, val afterBytes: Long)

/** Création de nouvelles versions des photos. Les originaux ne sont jamais modifiés. */
interface PhotoEditor {
    /** Photo réduite à [maxSide] pixels, avec le filtre appliqué (null = sans filtre). */
    suspend fun preview(photo: Photo, filter: PhotoFilter?, intensity: Float, maxSide: Int): ImageBitmap?

    /** Enregistre une copie filtrée dans le dossier de l'original et renvoie son identifiant, ou null en cas d'échec. */
    suspend fun saveFiltered(photo: Photo, filter: PhotoFilter, intensity: Float): Long?

    /** Prépare une version filtrée temporaire, à partager sans l'enregistrer dans la galerie. */
    suspend fun filteredForSharing(photo: Photo, filter: PhotoFilter, intensity: Float): Photo?

    suspend fun compressionPreview(photo: Photo, level: CompressionLevel): CompressionPreview?

    /** Crée une version allégée à côté de l'original ; null si le gain est trop faible ou en cas d'échec. */
    suspend fun saveCompressed(photo: Photo, level: CompressionLevel): Long?

    /** Efface des copies que l'appli vient de créer. */
    suspend fun discard(photoIds: List<Long>)
}

sealed interface BackupResult {
    data class Done(val count: Int, val bytes: Long) : BackupResult
    data object Cancelled : BackupResult
    data class Failed(val reason: String) : BackupResult
}

interface BackupTool {
    /** Demande où enregistrer l'archive (téléphone, clé USB, Google Drive…), puis y copie les photos. */
    suspend fun backup(photos: List<Photo>, onProgress: (Int) -> Unit): BackupResult
}

/** Coffre privé : photos chiffrées, lisibles seulement après un code ou une empreinte. */
interface VaultStore {
    val status: StateFlow<VaultStatus>
    /** Contenu du coffre ; vide tant qu'il est verrouillé. */
    val items: StateFlow<List<VaultItem>>
    val biometricEnabled: StateFlow<Boolean>
    fun biometricAvailable(): Boolean

    suspend fun create(code: String): Boolean
    suspend fun unlock(code: String): UnlockResult
    suspend fun unlockWithBiometric(): Boolean
    suspend fun setBiometric(enabled: Boolean): Boolean
    suspend fun changeCode(code: String): Boolean
    fun lock()

    /** Chiffre une copie de la photo et vérifie qu'elle est relisible. Renvoie son identifiant, ou null. */
    suspend fun add(photo: Photo, tags: Set<String>, albums: List<String>): String?
    suspend fun remove(ids: Collection<String>)
    suspend fun thumbnail(id: String): ByteArray?
    suspend fun content(id: String): ByteArray?
    /** Remet la photo dans la galerie et renvoie son nouvel identifiant. Le coffre garde sa copie. */
    suspend fun export(id: String): Long?
}
