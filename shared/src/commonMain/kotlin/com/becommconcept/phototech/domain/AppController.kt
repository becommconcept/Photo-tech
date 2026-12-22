package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.AccessState
import com.becommconcept.phototech.model.DuplicateGroup
import com.becommconcept.phototech.model.Face
import com.becommconcept.phototech.model.Person
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.model.PhotoQuality
import com.becommconcept.phototech.model.TagSuggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val photos: List<Photo> = emptyList(),
    /** Progression de l'analyse des doublons, de 0 à 1, ou null quand elle est finie. */
    val analysisProgress: Float? = null,
    val exactGroups: List<DuplicateGroup> = emptyList(),
    val similarGroups: List<DuplicateGroup> = emptyList(),
    val trashed: List<Photo> = emptyList(),
    /** Résultats de l'analyse du contenu (lieux, objets, texte), par photo. */
    val insights: Map<Long, PhotoInsight> = emptyMap(),
    /** Progression de l'analyse du contenu, de 0 à 1, ou null quand elle est finie. */
    val insightProgress: Float? = null,
    /** Personnes reconnues (visages regroupés). */
    val people: List<Person> = emptyList(),
    /** Mesures de qualité (netteté, luminosité), par photo. */
    val quality: Map<Long, PhotoQuality> = emptyMap(),
    val message: String? = null,
) {
    val totalBytes: Long get() = photos.sumOf { it.sizeBytes }
    val byId: Map<Long, Photo> by lazy { photos.associateBy { it.id } }
}

/** Décision prise sur une photo pendant le tri rapide. */
/** Un tag, son nombre de photos et sa photo la plus récente. */
data class TagStat(val tag: String, val count: Int, val latest: Photo)

enum class TagOrder(val label: String) { RECENT("Récents"), COUNT("Plus utilisés"), NAME("Nom") }

fun List<TagStat>.sortedBy(order: TagOrder): List<TagStat> = when (order) {
    TagOrder.RECENT -> sortedByDescending { it.latest.dateTakenMillis }
    TagOrder.COUNT -> sortedWith(compareByDescending<TagStat> { it.count }.thenBy { it.tag })
    TagOrder.NAME -> sortedBy { it.tag }
}

data class SortDecision(val photo: Photo, val delete: Boolean)

data class SortSession(
    val decisions: List<SortDecision> = emptyList(),
) {
    val pendingDelete: List<Photo> get() = decisions.filter { it.delete }.map { it.photo }
}

/**
 * État de l'application, partagé par tous les écrans.
 * Indépendant d'Android : les accès au système passent par [PhotoLibrary], [SettingsStore] et [PlatformActions].
 */
class AppController(
    val library: PhotoLibrary,
    val settingsStore: SettingsStore,
    val tagStore: TagStore,
    val albumStore: AlbumStore,
    val personStore: PersonStore,
    val platform: PlatformActions,
    editor: PhotoEditor,
    backupTool: BackupTool,
    vault: VaultStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val navigator = Navigator()

    /** Photos ratées, souvenirs, filtres, compression, sauvegarde et coffre. */
    val enrich = EnrichController(this, scope, editor, backupTool, vault)

    private val _access = MutableStateFlow(AccessState.NONE)
    val access: StateFlow<AccessState> = _access

    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state

    private val _sort = MutableStateFlow(SortSession())
    val sort: StateFlow<SortSession> = _sort

    private var loadJob: Job? = null

    private val _videoAccess = MutableStateFlow(true)
    /** Faux quand l'utilisateur a autorisé les photos mais pas les vidéos : elles sont alors invisibles pour l'appli. */
    val videoAccess: StateFlow<Boolean> = _videoAccess

    fun onAccessChanged(access: AccessState, videos: Boolean = true) {
        val previous = _access.value
        val videosBefore = _videoAccess.value
        _access.value = access
        _videoAccess.value = videos
        val changed = previous != access || videosBefore != videos
        if (access != AccessState.NONE && (changed || !_state.value.loaded)) refresh()
    }

    private var lastAnalysisMillis = 0L

    /**
     * Analyse en arrière-plan (appelée par le système, appli fermée) : attend l'analyse en cours,
     * ou en lance une si la dernière date de plus de [maxAgeMillis].
     */
    suspend fun ensureAnalyzed(maxAgeMillis: Long = 6 * 60 * 60 * 1000L) {
        if (_access.value == AccessState.NONE) _access.value = AccessState.FULL
        val running = loadJob?.takeIf { it.isActive }
        when {
            running != null -> running.join()
            !_state.value.loaded || platform.nowMillis() - lastAnalysisMillis > maxAgeMillis -> {
                refresh()
                loadJob?.join()
            }
        }
    }

    /** Arrête l'analyse (fin du temps accordé par le système) ; les résultats déjà calculés sont gardés. */
    fun stopAnalysis() {
        loadJob?.cancel()
    }

    val analysisRunning: Boolean get() = loadJob?.isActive == true

    /** Relit la galerie puis relance l'analyse. [onLoaded] reçoit la nouvelle liste de photos. */
    fun refresh(onLoaded: (List<Photo>) -> Unit = {}) {
        loadJob?.cancel()
        loadJob = scope.launch {
            _state.update { it.copy(loading = true) }
            val photos = runCatching { library.loadPhotos() }.getOrElse { emptyList() }
            _state.update {
                it.copy(loading = false, loaded = true, photos = photos, analysisProgress = 0f)
            }
            onLoaded(photos)
            try {
                analyze(photos)
                lastAnalysisMillis = platform.nowMillis()
            } finally {
                withContext(NonCancellable) { runCatching { library.saveHashCache() } }
            }
        }
    }

    private suspend fun analyze(photos: List<Photo>) {
        // 1. Doublons exacts : empreinte du fichier, seulement pour les photos de même taille.
        val candidates = DuplicateFinder.sameSizeCandidates(photos)
        val total = (candidates.size + photos.size).coerceAtLeast(1)
        var done = 0
        val exactHashes = HashMap<Photo, String>()
        for (p in candidates) {
            library.contentHash(p)?.let { exactHashes[p] = it }
            done++
            if (done % 500 == 0) runCatching { library.saveHashCache() }
            if (done % 20 == 0) _state.update { it.copy(analysisProgress = done.toFloat() / total) }
        }
        val exact = DuplicateFinder.exactGroups(exactHashes)
        _state.update { it.copy(exactGroups = exact) }

        // 2. Photos similaires et photos ratées : empreinte visuelle et qualité de chaque photo.
        val visual = HashMap<Photo, Long>()
        val quality = HashMap<Long, PhotoQuality>()
        for (p in photos) {
            if (!p.isVideo) library.perceptualHash(p)?.let { visual[p] = it }
            library.quality(p)?.let { quality[p.id] = it }
            done++
            if (done % 500 == 0) runCatching { library.saveHashCache() }
            if (done % 20 == 0) _state.update { it.copy(analysisProgress = done.toFloat() / total) }
        }
        runCatching { library.saveHashCache() }
        val inExact = exact.flatMap { it.photos }.map { it.id }.toSet()
        val maxDistance = settingsStore.settings.value.similarity.maxDistance
        // La netteté d'une image prélevée ne dit pas quelle version d'une vidéo est la meilleure.
        val sharpness: (Photo) -> Double? = { p -> if (p.isVideo) null else quality[p.id]?.sharpness?.toDouble() }
        val signatures = HashMap<Photo, List<Long>>()
        for (v in DuplicateFinder.sameDurationCandidates(photos, inExact)) {
            library.videoSignature(v)?.let { signatures[v] = it }
        }
        val groups = DuplicateFinder.similarGroups(visual, maxDistance, inExact) +
            DuplicateFinder.similarVideos(signatures, maxDistance)
        val similar = DuplicateFinder.rekey(groups, closedEyes = { null }, sharpness = sharpness)
            .sortedByDescending { it.reclaimableBytes }
        _state.update { it.copy(similarGroups = similar, quality = quality, analysisProgress = null) }

        // 3. Contenu : lieux, objets reconnus, texte. Les plus récentes d'abord ; les résultats sont en cache.
        val insights = HashMap<Long, PhotoInsight>()
        _state.update { it.copy(insightProgress = 0f) }
        photos.forEachIndexed { i, p ->
            library.insight(p)?.let { insights[p.id] = it }
            if (i % 50 == 49 || i == photos.lastIndex) {
                val snapshot = HashMap(insights)
                _state.update { it.copy(insights = snapshot, insightProgress = (i + 1f) / photos.size) }
            }
            if (i % 500 == 499) runCatching { library.saveHashCache() }
        }
        runCatching { library.saveHashCache() }
        _state.update { s ->
            val eyes: (Photo) -> Int? = { p -> insights[p.id]?.closedEyes }
            s.copy(
                insights = HashMap(insights),
                insightProgress = null,
                exactGroups = DuplicateFinder.rekey(s.exactGroups, eyes),
                similarGroups = DuplicateFinder.rekey(s.similarGroups, eyes, sharpness),
            )
        }
        recomputePeople()
    }

    // ---- Personnes ----

    private var peopleJob: Job? = null

    fun recomputePeople() {
        peopleJob?.cancel()
        peopleJob = scope.launch {
            val s = _state.value
            val present = s.photos.map { it.id }.toSet()
            val faces = s.insights.values.flatMap { it.faces }.filter { it.photoId in present }
            val people = FaceClusterer.cluster(faces, personStore.names.value)
            _state.update { it.copy(people = people) }
        }
    }

    fun namePerson(person: Person, raw: String) {
        val name = raw.trim().replace(Regex("\\s+"), " ")
        if (name.isEmpty()) return
        personStore.assign(person.faces.map { it.key }, name)
        _state.update { it.copy(message = "Personne nommée « $name »") }
        recomputePeople()
    }

    fun hidePerson(person: Person) {
        personStore.assign(person.faces.map { it.key }, FaceClusterer.HIDDEN)
        _state.update { it.copy(message = "Personne masquée") }
        recomputePeople()
    }

    /** Retire un visage d'une personne (erreur de regroupement). */
    fun removeFaceFromPerson(face: Face) {
        personStore.assign(listOf(face.key), FaceClusterer.HIDDEN)
        recomputePeople()
    }

    fun unnamePerson(person: Person) {
        personStore.clear(person.faces.map { it.key })
        recomputePeople()
    }

    // ---- Suggestions de tags ----

    fun suggestions(state: LibraryState, tags: Map<Long, Set<String>>): List<TagSuggestion> =
        Suggester.suggest(state.photos, state.insights, tags, settingsStore.settings.value.dismissedSuggestions)

    fun acceptSuggestion(s: TagSuggestion, tag: String = s.tag) {
        val byId = _state.value.byId
        addTag(s.photoIds.mapNotNull { byId[it] }, tag)
        if (normalizeTag(tag) != s.tag) dismissSuggestion(s)
    }

    fun dismissSuggestion(s: TagSuggestion) {
        settingsStore.update { it.copy(dismissedSuggestions = it.dismissedSuggestions + s.key) }
    }

    // ---- Catégories de nettoyage ----

    fun oldScreenshots(state: LibraryState = _state.value): List<Photo> {
        val limit = platform.nowMillis() - settingsStore.settings.value.screenshotAgeDays * DAY_MS
        return state.photos.filter { it.isScreenshot && it.dateTakenMillis < limit }
    }

    /** Groupes de photos similaires, sans ceux masqués par l'utilisateur. */
    fun visibleSimilarGroups(state: LibraryState = _state.value): List<DuplicateGroup> {
        val now = platform.nowMillis()
        val snoozed = settingsStore.settings.value.snoozedSimilar
        return state.similarGroups.filterNot { g -> g.photos.all { (snoozed[it.id] ?: 0L) > now } }
    }

    /**
     * Masque un groupe de photos similaires pendant [days] jours, ou pour toujours si [days] vaut null.
     * Le groupe ressort si une nouvelle photo ressemblante s'y ajoute.
     */
    fun snoozeSimilar(group: DuplicateGroup, days: Int? = 365) {
        val until = if (days == null) Long.MAX_VALUE else platform.nowMillis() + days * DAY_MS
        settingsStore.update { st ->
            val now = platform.nowMillis()
            st.copy(snoozedSimilar = st.snoozedSimilar.filterValues { it > now } + group.photos.associate { it.id to until })
        }
        val msg = if (days == null) "Ce groupe ne ressortira plus" else "Ce groupe ne ressortira pas avant un an"
        _state.update { it.copy(message = msg) }
    }

    fun messagingImages(state: LibraryState = _state.value): List<Photo> =
        state.photos.filter { it.messagingSource != null }

    /** Vidéos de plus de [HEAVY_VIDEO_BYTES], les plus lourdes d'abord. */
    fun heavyVideos(state: LibraryState = _state.value): List<Photo> =
        state.photos.filter { it.isVideo && it.sizeBytes >= HEAVY_VIDEO_BYTES }.sortedByDescending { it.sizeBytes }

    // ---- Suppression ----

    fun trash(photos: List<Photo>, onDone: (Boolean) -> Unit = {}) {
        if (photos.isEmpty()) return
        scope.launch {
            val ok = runCatching { library.moveToTrash(photos) }.getOrDefault(false)
            if (ok) {
                val freed = photos.sumOf { it.sizeBytes }
                removeFromState(photos)
                _state.update { s ->
                    s.copy(
                        message = Format.media(photos) + " dans la corbeille, " +
                            Format.bytes(freed) + " libérés",
                    )
                }
                settingsStore.update { it.copy(freedBytes = it.freedBytes + freed) }
            }
            onDone(ok)
        }
    }

    /** Retire de l'écran des photos qui ne sont plus dans la galerie. */
    internal fun removeFromState(photos: Collection<Photo>) {
        val ids = photos.map { it.id }.toSet()
        _state.update { s ->
            s.copy(
                photos = s.photos.filter { it.id !in ids },
                exactGroups = DuplicateFinder.prune(s.exactGroups, ids),
                similarGroups = DuplicateFinder.prune(s.similarGroups, ids),
                insights = s.insights - ids,
                quality = s.quality - ids,
            )
        }
    }

    /** Affiche un court message en bas de l'écran. */
    internal fun say(message: String) = _state.update { it.copy(message = message) }

    fun loadTrash() {
        scope.launch {
            val trashed = runCatching { library.loadTrashed() }.getOrElse { emptyList() }
            _state.update { it.copy(trashed = trashed) }
        }
    }

    fun restore(photos: List<Photo>) {
        scope.launch {
            if (runCatching { library.restore(photos) }.getOrDefault(false)) {
                val freed = photos.sumOf { it.sizeBytes }
                settingsStore.update { it.copy(freedBytes = (it.freedBytes - freed).coerceAtLeast(0)) }
                _state.update { it.copy(message = Format.media(photos, "restaurée")) }
                loadTrash()
                refresh()
            }
        }
    }

    fun deleteForever(photos: List<Photo>) {
        scope.launch {
            if (runCatching { library.deleteForever(photos) }.getOrDefault(false)) loadTrash()
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    // ---- Tri rapide ----

    /** Photos restant à trier, les plus récentes d'abord. */
    fun sortQueue(state: LibraryState, session: SortSession): List<Photo> {
        val reviewed = settingsStore.settings.value.reviewedIds
        val decided = session.decisions.map { it.photo.id }.toSet()
        return state.photos.filter { it.id !in reviewed && it.id !in decided }
    }

    fun decide(photo: Photo, delete: Boolean) {
        _sort.update { it.copy(decisions = it.decisions + SortDecision(photo, delete)) }
        if (!delete) settingsStore.update { it.copy(reviewedIds = it.reviewedIds + photo.id) }
    }

    /** Tri en galerie : marque des photos comme triées (gardées). */
    fun keepAll(photos: Collection<Photo>) {
        if (photos.isEmpty()) return
        settingsStore.update { it.copy(reviewedIds = it.reviewedIds + photos.map { p -> p.id }) }
        _state.update { it.copy(message = Format.media(photos, "gardée")) }
    }

    fun undoLastDecision() {
        val last = _sort.value.decisions.lastOrNull() ?: return
        _sort.update { it.copy(decisions = it.decisions.dropLast(1)) }
        if (!last.delete) settingsStore.update { it.copy(reviewedIds = it.reviewedIds - last.photo.id) }
    }

    fun commitSortDeletions() {
        val toDelete = _sort.value.pendingDelete
        if (toDelete.isEmpty()) return
        trash(toDelete) { ok ->
            if (ok) _sort.update { s -> SortSession(s.decisions.filter { !it.delete }) }
        }
    }

    fun resetReviewed() {
        settingsStore.update { it.copy(reviewedIds = emptySet()) }
        _sort.value = SortSession()
    }

    // ---- Partage ----

    fun share(photos: List<Photo>, removeLocation: Boolean, reduced: Boolean, target: String? = null) {
        if (photos.isEmpty()) return
        if (photos.any { it.isVideo }) {
            // Copier ou réencoder une vidéo peut être long : la progression est affichée.
            enrich.shareWithProgress(photos, removeLocation, reduced, target)
            return
        }
        scope.launch {
            runCatching { platform.share(photos, removeLocation, reduced, target) }
                .onFailure { _state.update { it.copy(message = "Le partage a échoué") } }
        }
    }

    // ---- Tags ----

    fun addTag(photos: Collection<Photo>, raw: String) {
        val tag = normalizeTag(raw)
        if (tag.isEmpty() || photos.isEmpty()) return
        tagStore.add(photos.map { it.id }, tag)
        val ruled = albumStore.rules.value.filterValues { tag in it }.keys
        ruled.forEach { albumStore.add(it, photos.map { p -> p.id }) }
        val extra = if (ruled.isEmpty()) "" else " (rangées dans « ${ruled.joinToString("», «")} »)"
        _state.update { it.copy(message = "Tag « $tag » ajouté à " + Format.media(photos) + extra) }
    }

    fun removeTag(photos: Collection<Photo>, tag: String) = tagStore.remove(photos.map { it.id }, tag)

    fun renameTag(old: String, raw: String) {
        val new = normalizeTag(raw)
        if (new.isEmpty() || new == old) return
        tagStore.rename(old, new)
        albumStore.rules.value.filterValues { old in it }.forEach { (album, tags) ->
            albumStore.setRule(album, tags - old + new)
        }
        _state.update { it.copy(message = "Tag renommé en « $new »") }
    }

    fun deleteTag(tag: String) {
        tagStore.delete(tag)
        albumStore.rules.value.filterValues { tag in it }.forEach { (album, tags) -> albumStore.setRule(album, tags - tag) }
        _state.update { it.copy(message = "Tag « $tag » supprimé (les photos sont conservées)") }
    }

    // ---- Albums ----

    fun createAlbum(raw: String): String? {
        val name = raw.trim().replace(Regex("\\s+"), " ")
        if (name.isEmpty()) return null
        albumStore.create(name)
        return name
    }

    fun addToAlbum(name: String, photos: Collection<Photo>) {
        if (photos.isEmpty()) return
        albumStore.add(name, photos.map { it.id })
        _state.update { it.copy(message = Format.media(photos, "rangée") + " dans « $name »") }
    }

    /**
     * Règle automatique : toutes les photos portant l'un de ces tags sont rangées dans l'album,
     * tout de suite puis à chaque nouveau tag posé.
     */
    fun setAlbumRule(name: String, tags: Set<String>) {
        albumStore.setRule(name, tags)
        if (tags.isEmpty()) {
            _state.update { it.copy(message = "Règle automatique retirée") }
            return
        }
        val present = _state.value.photos.map { it.id }.toSet()
        val ids = tagStore.tags.value.filter { (id, t) -> id in present && t.any { it in tags } }.keys
        val before = albumStore.albums.value[name].orEmpty().toSet()
        albumStore.add(name, ids)
        val added = ids.count { it !in before }
        _state.update { it.copy(message = "Règle enregistrée, " + Format.count(added, "photo ajoutée", "photos ajoutées")) }
    }

    fun removeFromAlbum(name: String, photos: Collection<Photo>) = albumStore.remove(name, photos.map { it.id })

    fun renameAlbum(old: String, raw: String) {
        val new = raw.trim()
        if (new.isEmpty() || new == old) return
        albumStore.rename(old, new)
    }

    fun deleteAlbum(name: String) {
        albumStore.delete(name)
        _state.update { it.copy(message = "Album « $name » supprimé (les photos sont conservées)") }
    }

    // ---- Sauvegarde ----

    fun exportBackup() {
        val text = Backup.write(_state.value.photos, tagStore.tags.value, albumStore.albums.value, albumStore.rules.value)
        val stamp = platform.nowMillis().let { Format.fileStamp(it) }
        platform.exportText("photo-tech-sauvegarde-$stamp.txt", text) { ok ->
            if (ok) _state.update { it.copy(message = "Tags et albums sauvegardés") }
        }
    }

    fun importBackup() {
        platform.importText { text ->
            if (text == null) return@importText
            val content = Backup.read(text, _state.value.photos)
            if (content == null) {
                _state.update { it.copy(message = "Ce fichier n'est pas une sauvegarde Photo-tech") }
                return@importText
            }
            val byTag = HashMap<String, MutableList<Long>>()
            content.tags.forEach { (id, set) -> set.forEach { byTag.getOrPut(it) { mutableListOf() } += id } }
            byTag.forEach { (tag, ids) -> tagStore.add(ids, tag) }
            content.albums.forEach { (name, ids) ->
                albumStore.create(name)
                albumStore.add(name, ids)
            }
            content.rules.forEach { (name, set) -> albumStore.setRule(name, albumStore.rules.value[name].orEmpty() + set) }
            val missing = if (content.unmatched > 0) ", " + Format.count(content.unmatched, "photo introuvable", "photos introuvables") + " sur ce téléphone" else ""
            _state.update {
                it.copy(message = "Importé : " + Format.count(byTag.size, "tag") + ", " + Format.count(content.albums.size, "album") + missing)
            }
        }
    }

    /** Statistiques par tag : nombre de photos et date de la photo la plus récente. */
    fun tagStats(tags: Map<Long, Set<String>>, photos: List<Photo>): List<TagStat> {
        val stats = HashMap<String, TagStat>()
        photos.forEach { p ->
            tags[p.id]?.forEach { t ->
                val old = stats[t]
                stats[t] = TagStat(t, (old?.count ?: 0) + 1, maxOf(old?.latest ?: p, p, compareBy { it.dateTakenMillis }))
            }
        }
        return stats.values.toList()
    }

    /** Tous les tags avec leur nombre de photos, les plus utilisés d'abord. */
    fun allTags(tags: Map<Long, Set<String>>, photos: List<Photo>): List<Pair<String, Int>> {
        val present = photos.map { it.id }.toSet()
        return tags.filterKeys { it in present }.values.flatten()
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
    }

    companion object {
        fun normalizeTag(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").lowercase()

        const val DAY_MS = 24L * 60 * 60 * 1000
        const val HEAVY_VIDEO_BYTES = 50L * 1024 * 1024
    }
}
