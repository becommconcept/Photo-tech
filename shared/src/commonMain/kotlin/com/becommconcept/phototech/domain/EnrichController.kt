package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Day
import com.becommconcept.phototech.model.Flaw
import com.becommconcept.phototech.model.Memory
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoFilter
import com.becommconcept.phototech.model.VaultStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Opération longue en cours, affichée par-dessus l'écran. */
data class Busy(val label: String, val done: Int, val total: Int)

/** Photo ancienne qui gagnerait à être allégée, avec le gain estimé. */
data class CompressionCandidate(val photo: Photo, val gain: Long)

/** Fonctions de l'étape « enrichir » : photos ratées, souvenirs, filtres, compression, sauvegarde, coffre. */
class EnrichController(
    private val app: AppController,
    private val scope: CoroutineScope,
    val editor: PhotoEditor,
    private val backupTool: BackupTool,
    val vault: VaultStore,
) {
    private val _busy = MutableStateFlow<Busy?>(null)
    val busy: StateFlow<Busy?> = _busy
    private var job: Job? = null

    /** Une seule opération longue à la fois. */
    private fun run(label: String, total: Int, block: suspend (step: (Int) -> Unit) -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                block { done -> _busy.value = Busy(label, done, total) }
            } finally {
                _busy.value = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    // ---- Photos ratées ----

    /** Photos ratées avec leur défaut, les plus lourdes d'abord. */
    fun failedPhotos(state: LibraryState): List<Pair<Photo, Flaw>> {
        val kept = app.settingsStore.settings.value.keptFailed
        return state.photos.mapNotNull { p ->
            if (p.id in kept) return@mapNotNull null
            state.quality[p.id]?.let { QualityJudge.flaw(p, it) }?.let { p to it }
        }.sortedByDescending { it.first.sizeBytes }
    }

    /** L'utilisateur garde ces photos : elles ne seront plus proposées. */
    fun keepFailed(photos: Collection<Photo>) {
        app.settingsStore.update { it.copy(keptFailed = it.keptFailed + photos.map { p -> p.id }) }
        app.say(Format.count(photos.size, "photo gardée", "photos gardées"))
    }

    // ---- Souvenirs ----

    fun memories(state: LibraryState, today: Day): List<Memory> =
        MemoryMaker.make(state.photos, state.insights, state.quality, state.similarGroups, today)

    fun saveMemoryAsAlbum(memory: Memory) {
        app.createAlbum(memory.title)?.let { app.addToAlbum(it, memory.photos) }
    }

    // ---- Filtres ----

    fun toggleFavorite(filter: PhotoFilter) = app.settingsStore.update {
        it.copy(favoriteFilters = if (filter in it.favoriteFilters) it.favoriteFilters - filter else it.favoriteFilters + filter)
    }

    fun saveFiltered(photos: List<Photo>, filter: PhotoFilter, intensity: Float, onDone: () -> Unit) =
        run("Application du filtre ${filter.label}…", photos.size) { step ->
            var saved = 0
            try {
                photos.forEachIndexed { i, p ->
                    step(i)
                    coroutineContext.ensureActive()
                    editor.saveFiltered(p, filter, intensity)?.let {
                        inherit(p, it)
                        saved++
                    }
                }
                val failed = photos.size - saved
                app.say(
                    Format.count(saved, "copie enregistrée", "copies enregistrées") +
                        if (failed > 0) ", " + Format.count(failed, "échec") else "",
                )
                onDone()
            } finally {
                if (saved > 0) app.refresh()
            }
        }

    fun prepareFilteredShare(photos: List<Photo>, filter: PhotoFilter, intensity: Float, onReady: (List<Photo>) -> Unit) =
        run("Préparation du partage…", photos.size) { step ->
            val ready = photos.mapIndexedNotNull { i, p ->
                step(i)
                coroutineContext.ensureActive()
                editor.filteredForSharing(p, filter, intensity)
            }
            if (ready.isEmpty()) app.say("La préparation a échoué") else onReady(ready)
        }

    /** La copie reprend les tags et les albums de l'original. */
    private fun inherit(original: Photo, copyId: Long) = inherit(
        app.tagStore.tags.value[original.id].orEmpty(),
        app.albumStore.albums.value.filterValues { original.id in it }.keys,
        copyId,
    )

    private fun inherit(tags: Collection<String>, albums: Collection<String>, copyId: Long) {
        tags.forEach { app.tagStore.add(listOf(copyId), it) }
        albums.forEach { app.albumStore.add(it, listOf(copyId)) }
    }

    // ---- Compression ----

    /** Photos et vidéos de plus de [ageDays] jours dont la version allégée ferait gagner au moins un quart du poids. */
    fun compressionCandidates(state: LibraryState, level: CompressionLevel, ageDays: Int): List<CompressionCandidate> {
        val limit = app.platform.nowMillis() - ageDays * AppController.DAY_MS
        return state.photos.mapNotNull { p ->
            if (p.dateTakenMillis > limit || p.isScreenshot || p.pixels == 0L) return@mapNotNull null
            if (p.mimeType !in COMPRESSIBLE && !(p.isVideo && p.durationMs > 0)) return@mapNotNull null
            if (COMPRESSED_SUFFIX in p.name) return@mapNotNull null
            val gain = p.sizeBytes - estimatedSize(p, level)
            if (gain * 4 >= p.sizeBytes && gain > 200_000) CompressionCandidate(p, gain) else null
        }.sortedByDescending { it.gain }
    }

    private fun estimatedSize(p: Photo, level: CompressionLevel): Long {
        if (p.isVideo) return p.durationMs / 1000 * (level.videoBitrate + AUDIO_BITRATE) / 8
        val scale = (level.maxSide.toDouble() / maxOf(p.width, p.height)).coerceAtMost(1.0)
        return (p.pixels * scale * scale * BYTES_PER_PIXEL).toLong()
    }

    /**
     * Crée les versions allégées puis met les originaux à la corbeille, où ils restent récupérables 30 jours.
     * Si l'utilisateur refuse la mise à la corbeille, les versions allégées sont effacées.
     */
    fun compress(photos: List<Photo>, level: CompressionLevel) =
        run("Compression…", photos.size) { step ->
            val copies = LinkedHashMap<Photo, Long>()
            var settled = false
            try {
                photos.forEachIndexed { i, p ->
                    step(i)
                    coroutineContext.ensureActive()
                    editor.saveCompressed(p, level)?.let { copies[p] = it }
                }
                if (copies.isEmpty()) {
                    app.say("Rien à alléger ici : aucun fichier n'a été changé")
                    return@run
                }
                val originals = copies.keys.toList()
                val accepted = runCatching { app.library.moveToTrash(originals) }.getOrDefault(false)
                if (accepted) {
                    settled = true
                    val before = originals.sumOf { it.sizeBytes }
                    copies.forEach { (p, id) -> inherit(p, id) }
                    app.removeFromState(originals)
                    app.refresh { after ->
                        val ids = copies.values.toSet()
                        val gained = before - after.filter { it.id in ids }.sumOf { it.sizeBytes }
                        if (gained > 0) app.settingsStore.update { it.copy(freedBytes = it.freedBytes + gained) }
                        val skipped = photos.size - copies.size
                        app.say(
                            Format.count(copies.size, "fichier allégé", "fichiers allégés") + ", " +
                                Format.bytes(gained.coerceAtLeast(0)) + " gagnés quand la corbeille sera vidée" +
                                if (skipped > 0) " ($skipped laissés tels quels)" else "",
                        )
                    }
                } else {
                    app.say("Compression annulée : rien n'a changé")
                }
            } finally {
                if (!settled && copies.isNotEmpty()) withContext(NonCancellable) { editor.discard(copies.values.toList()) }
            }
        }

    // ---- Sauvegarde ----

    fun backup(photos: List<Photo>, thenTrash: Boolean, onDone: (Boolean) -> Unit = {}) {
        if (photos.isEmpty()) return
        run("Sauvegarde des photos…", photos.size) { step ->
            when (val r = backupTool.backup(photos, step)) {
                is BackupResult.Done -> {
                    app.say(Format.count(r.count, "photo sauvegardée", "photos sauvegardées") + " (" + Format.bytes(r.bytes) + ")")
                    if (thenTrash) app.trash(photos, onDone) else onDone(true)
                }
                BackupResult.Cancelled -> onDone(false)
                is BackupResult.Failed -> {
                    app.say("Sauvegarde impossible : ${r.reason}. Aucune photo n'a été supprimée")
                    onDone(false)
                }
            }
        }
    }

    // ---- Coffre ----

    private val _pending = MutableStateFlow<List<Photo>>(emptyList())
    /** Photos à ranger dès que le coffre sera ouvert. */
    val pendingForVault: StateFlow<List<Photo>> = _pending

    /** Demande de rangement : ouvre l'écran du coffre, qui se charge du code si besoin. */
    fun requestVault(photos: List<Photo>) {
        val accepted = photos.filter { !it.isVideo }
        if (accepted.isEmpty()) {
            app.say("Le coffre accepte seulement les photos pour l'instant")
            return
        }
        _pending.value = accepted
        app.navigator.push(Screen.Vault)
    }

    fun forgetPending() {
        _pending.value = emptyList()
    }

    /** Chiffre ces photos, puis efface les originaux de la galerie (sans passer par la corbeille). */
    fun moveToVault(photos: List<Photo>) {
        if (photos.isEmpty() || vault.status.value != VaultStatus.UNLOCKED) return
        _pending.value = emptyList()
        run("Chiffrement des photos…", photos.size) { step ->
            val stored = LinkedHashMap<Photo, String>()
            var settled = false
            try {
                val tags = app.tagStore.tags.value
                val albums = app.albumStore.albums.value
                photos.forEachIndexed { i, p ->
                    step(i)
                    coroutineContext.ensureActive()
                    vault.add(p, tags[p.id].orEmpty(), albums.filterValues { p.id in it }.keys.toList())?.let { stored[p] = it }
                }
                if (stored.isEmpty()) {
                    app.say("Ces photos n'ont pas pu être chiffrées : elles restent dans la galerie")
                    return@run
                }
                val originals = stored.keys.toList()
                if (runCatching { app.library.deleteForever(originals) }.getOrDefault(false)) {
                    settled = true
                    withContext(NonCancellable) {
                        val ids = originals.map { it.id }
                        // Plus aucune trace lisible : texte lu, visages, tags et albums.
                        app.library.forget(originals)
                        ids.forEach { id -> tags[id].orEmpty().forEach { app.tagStore.remove(listOf(id), it) } }
                        albums.keys.forEach { app.albumStore.remove(it, ids) }
                        app.removeFromState(originals)
                    }
                    val failed = photos.size - stored.size
                    app.say(
                        Format.count(stored.size, "photo rangée", "photos rangées") + " dans le coffre" +
                            if (failed > 0) ", " + Format.count(failed, "échec") else "",
                    )
                } else {
                    app.say("Annulé : les photos restent dans la galerie")
                }
            } finally {
                if (!settled && stored.isNotEmpty()) withContext(NonCancellable) { vault.remove(stored.values) }
            }
        }
    }

    /** Remet des photos du coffre dans la galerie, avec leurs tags et leurs albums. */
    fun takeOutOfVault(ids: Collection<String>) {
        val chosen = vault.items.value.filter { it.id in ids }
        run("Sortie du coffre…", chosen.size) { step ->
            var out = 0
            try {
                chosen.forEachIndexed { i, item ->
                    step(i)
                    coroutineContext.ensureActive()
                    vault.export(item.id)?.let { newId ->
                        withContext(NonCancellable) {
                            inherit(item.tags, item.albums, newId)
                            vault.remove(listOf(item.id))
                        }
                        out++
                    }
                }
                app.say(
                    if (out == chosen.size) Format.count(out, "photo remise", "photos remises") + " dans la galerie"
                    else "$out sur ${chosen.size} remises dans la galerie ; les autres restent dans le coffre",
                )
            } finally {
                if (out > 0) app.refresh()
            }
        }
    }

    fun deleteFromVault(ids: Collection<String>) {
        scope.launch {
            vault.remove(ids)
            app.say(Format.count(ids.size, "photo supprimée", "photos supprimées") + " du coffre")
        }
    }

    companion object {
        const val COMPRESSED_SUFFIX = "_allegee"
        private val COMPRESSIBLE = setOf("image/jpeg", "image/heic", "image/heif")

        /** Poids moyen d'un pixel dans un JPEG de qualité 80. */
        private const val BYTES_PER_PIXEL = 0.24
        private const val AUDIO_BITRATE = 128_000
    }
}
