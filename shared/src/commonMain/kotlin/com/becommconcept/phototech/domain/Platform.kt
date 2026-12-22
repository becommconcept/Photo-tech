package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.AppSettings
import com.becommconcept.phototech.model.Day
import com.becommconcept.phototech.model.MediaDetails
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.model.PhotoQuality
import kotlinx.coroutines.flow.StateFlow

/** Accès à la galerie, propre à chaque système (MediaStore sur Android, PhotoKit sur iPhone…). */
interface PhotoLibrary {
    suspend fun loadPhotos(): List<Photo>

    /** Photos dans la corbeille du système (vide si le système n'en a pas). */
    suspend fun loadTrashed(): List<Photo>

    /** Empreinte exacte du fichier (MD5), ou null si illisible. */
    suspend fun contentHash(photo: Photo): String?

    /** Empreinte visuelle sur 64 bits (dHash), ou null si illisible. */
    suspend fun perceptualHash(photo: Photo): Long?

    /** Empreintes visuelles d'une vidéo à plusieurs instants fixes, ou null si elle est illisible. */
    suspend fun videoSignature(video: Photo): List<Long>?

    /**
     * Analyse du contenu d'une photo ou d'une vidéo (sur quelques images) : position GPS, nom du lieu, objets reconnus, texte lu.
     * Les résultats sont mis en cache ; renvoie null si la photo est illisible.
     */
    suspend fun insight(photo: Photo): PhotoInsight?

    /** Métadonnées détaillées (heure, lieu, appareil, réglages, codec), lues dans le fichier à la demande. */
    suspend fun details(photo: Photo): MediaDetails

    /** Netteté et luminosité de la photo, ou null si elle est illisible. */
    suspend fun quality(photo: Photo): PhotoQuality?

    /** Efface tout ce que l'analyse a mémorisé sur ces photos (texte lu, lieux, visages). */
    suspend fun forget(photos: List<Photo>)

    /** Enregistre les empreintes calculées pour ne pas les recalculer au prochain lancement. */
    suspend fun saveHashCache()

    /** Place les photos dans la corbeille du système. Renvoie true si l'utilisateur a confirmé. */
    suspend fun moveToTrash(photos: List<Photo>): Boolean
    suspend fun restore(photos: List<Photo>): Boolean
    suspend fun deleteForever(photos: List<Photo>): Boolean
}

/** Mots-clés posés par l'utilisateur sur ses photos, enregistrés sur le téléphone. */
interface TagStore {
    /** Pour chaque photo (par identifiant), ses tags. */
    val tags: StateFlow<Map<Long, Set<String>>>
    fun add(photoIds: Collection<Long>, tag: String)
    fun remove(photoIds: Collection<Long>, tag: String)
    /** Renomme un tag partout ; si le nouveau nom existe déjà, les deux tags sont fusionnés. */
    fun rename(old: String, new: String)
    fun delete(tag: String)
}

/** Noms donnés aux personnes : clé de visage → nom (vide = visage masqué). */
interface PersonStore {
    val names: StateFlow<Map<String, String>>
    fun assign(faceKeys: Collection<String>, name: String)
    fun clear(faceKeys: Collection<String>)
}

/** Albums personnels, propres à l'application : les fichiers ne sont jamais déplacés. */
interface AlbumStore {
    /** Nom de l'album → photos, dans l'ordre d'ajout. */
    val albums: StateFlow<Map<String, List<Long>>>
    fun create(name: String)
    fun rename(old: String, new: String)
    fun delete(name: String)
    fun add(name: String, photoIds: Collection<Long>)
    fun remove(name: String, photoIds: Collection<Long>)

    /** Règles automatiques : nom de l'album → tags dont les photos y sont rangées d'office. */
    val rules: StateFlow<Map<String, Set<String>>>
    fun setRule(name: String, tags: Set<String>)
}

interface SettingsStore {
    val settings: StateFlow<AppSettings>
    fun update(transform: (AppSettings) -> AppSettings)
}

/** Application vers laquelle partager directement. [key] est propre au système. */
class ShareTarget(val key: String, val label: String, val icon: androidx.compose.ui.graphics.ImageBitmap?)

/** La position GPS de ce fichier n'a pas pu être retirée. */
class LocationNotRemoved(val name: String) : Exception(name)

/** Actions qui passent par le système : permissions, réglages, rappels. */
interface PlatformActions {
    val appVersion: String
    val supportsManageMedia: Boolean
    fun nowMillis(): Long
    fun today(): Day

    /** Empêche les captures d'écran et masque l'appli dans la liste des applis récentes. */
    fun setSecure(secure: Boolean)
    fun requestPhotoAccess()
    fun openAppSettings()
    fun openManageMediaSettings()
    fun canManageMedia(): Boolean
    /** Programme (ou annule) les rappels ; demande la permission de notification si besoin. */
    fun applyReminders(settings: AppSettings)

    /**
     * Ouvre le menu de partage du système.
     * [removeLocation] : retire la position GPS et les autres métadonnées.
     * [reduced] : envoie une version allégée (2048 px de côté au plus, 720p pour une vidéo).
     * [onProgress] reçoit le numéro du fichier en préparation et son avancement, de 0 à 1.
     * Renvoie le nombre de vidéos qui n'ont pas pu être allégées et partent dans leur taille d'origine.
     * Lève [LocationNotRemoved], sans rien partager, si une position GPS ne peut pas être retirée.
     */
    suspend fun share(
        photos: List<Photo>,
        removeLocation: Boolean,
        reduced: Boolean,
        target: String? = null,
        onProgress: (Int, Float) -> Unit = { _, _ -> },
    ): Int

    /**
     * Raccourcis de partage : les applications les plus utilisées depuis Photo-tech
     * (ou, au début, les plus courantes parmi celles installées). [preferDrive] place Drive en tête.
     */
    fun shareTargets(preferDrive: Boolean, video: Boolean = false): List<ShareTarget>

    /** Enregistre un fichier texte là où l'utilisateur le choisit. [onDone] reçoit true si c'est fait. */
    fun exportText(suggestedName: String, content: String, onDone: (Boolean) -> Unit)

    /** Laisse l'utilisateur choisir un fichier texte et renvoie son contenu (null si annulé ou illisible). */
    fun importText(onResult: (String?) -> Unit)

    /** Ouvre la photo ou la vidéo dans l'application du système (lecteur vidéo par exemple). */
    fun openMedia(photo: Photo)
}
