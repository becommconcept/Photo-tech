package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.DuplicateGroup
import com.becommconcept.phototech.model.Photo

object DuplicateFinder {

    /**
     * Photo conseillée : le moins de visages aux yeux fermés, puis la plus nette,
     * puis la plus grande définition, le fichier le plus lourd et enfin la plus ancienne.
     * [closedEyes] et [sharpness] renvoient null quand l'information n'est pas encore connue.
     */
    fun bestOf(
        photos: List<Photo>,
        closedEyes: (Photo) -> Int? = { null },
        sharpness: (Photo) -> Double? = { null },
    ): Photo {
        // Netteté comparée seulement si elle est connue pour tout le groupe, et à 15 % près
        // pour ne pas préférer une photo plus petite pour une différence infime.
        val sharp = photos.map(sharpness)
        val useSharp = sharp.all { it != null }
        val maxSharp = if (useSharp) sharp.maxOf { it!! } else 0.0
        return photos.sortedWith(
            compareBy<Photo> { closedEyes(it) ?: 0 }
                .thenByDescending { if (useSharp && maxSharp > 0) (sharpness(it)!! / maxSharp >= 0.85) else true }
                .thenByDescending { it.pixels }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.dateTakenMillis }
                .thenBy { it.id },
        ).first()
    }

    /** Recalcule la photo conseillée de chaque groupe (après l'analyse des visages par exemple). */
    fun rekey(
        groups: List<DuplicateGroup>,
        closedEyes: (Photo) -> Int?,
        sharpness: (Photo) -> Double? = { null },
    ): List<DuplicateGroup> = groups.map { it.copy(keep = bestOf(it.photos, closedEyes, sharpness)) }

    /** Candidats aux doublons exacts : seuls les fichiers de même taille peuvent être identiques. */
    fun sameSizeCandidates(photos: List<Photo>): List<Photo> =
        photos.groupBy { it.sizeBytes }.values.filter { it.size > 1 }.flatten()

    fun exactGroups(hashes: Map<Photo, String>): List<DuplicateGroup> =
        hashes.entries
            .groupBy({ it.value }, { it.key })
            .values
            .filter { it.size > 1 }
            .map { group -> DuplicateGroup(group, bestOf(group), exact = true) }
            .sortedByDescending { it.reclaimableBytes }

    /**
     * Quasi-doublons : photos prises à moins de [windowMillis] d'intervalle
     * dont les empreintes visuelles diffèrent d'au plus [maxDistance] bits.
     * Les photos déjà dans un groupe exact sont ignorées.
     */
    fun similarGroups(
        hashes: Map<Photo, Long>,
        maxDistance: Int,
        exclude: Set<Long> = emptySet(),
        windowMillis: Long = 10 * 60 * 1000L,
    ): List<DuplicateGroup> {
        val items = hashes.entries
            .filter { it.key.id !in exclude }
            .sortedBy { it.key.dateTakenMillis }
        val sets = Sets(items.size)
        for (i in items.indices) {
            var j = i + 1
            while (j < items.size &&
                items[j].key.dateTakenMillis - items[i].key.dateTakenMillis <= windowMillis
            ) {
                if (hamming(items[i].value, items[j].value) <= maxDistance) {
                    sets.join(i, j)
                }
                j++
            }
        }
        return sets.groups(items.map { it.key })
    }

    /** Ensembles d'éléments reliés de proche en proche. */
    private class Sets(size: Int) {
        private val parent = IntArray(size) { it }

        private fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }

        fun join(i: Int, j: Int) {
            parent[find(j)] = find(i)
        }

        fun groups(items: List<Photo>): List<DuplicateGroup> = items.indices
            .groupBy { find(it) }
            .values
            .filter { it.size > 1 }
            .map { idx ->
                val group = idx.map { items[it] }
                DuplicateGroup(group, bestOf(group), exact = false)
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    // ---- Vidéos ----

    /** Écart de durée toléré entre deux versions d'une même vidéo (une messagerie la recoupe à quelques images près). */
    private const val SAME_DURATION_MS = 500L
    private const val MIN_VIDEO_MS = 1000L
    private const val MAX_VIDEO_DISTANCE = 6

    /** Vidéos dont la durée est presque celle d'une autre : les seules qui puissent en être une autre version. */
    fun sameDurationCandidates(photos: List<Photo>, exclude: Set<Long> = emptySet()): List<Photo> {
        val videos = photos.filter { it.isVideo && it.durationMs >= MIN_VIDEO_MS && it.id !in exclude }.sortedBy { it.durationMs }
        return videos.filterIndexed { i, v ->
            (i > 0 && v.durationMs - videos[i - 1].durationMs <= SAME_DURATION_MS) ||
                (i < videos.lastIndex && videos[i + 1].durationMs - v.durationMs <= SAME_DURATION_MS)
        }
    }

    /**
     * Versions d'une même vidéo (reçue par messagerie, réencodée…) : même durée et mêmes images aux mêmes instants.
     * La date ne compte pas, car une copie reçue porte celle de sa réception. Deux prises différentes
     * d'une même scène ne sont pas regroupées, d'où un seuil plus strict que pour les photos.
     */
    fun similarVideos(signatures: Map<Photo, List<Long>>, maxDistance: Int): List<DuplicateGroup> {
        val limit = maxDistance.coerceAtMost(MAX_VIDEO_DISTANCE)
        // Des images unies (noir, écran vide) se ressemblent toutes : elles ne prouvent rien.
        val items = signatures.entries
            .filter { (_, s) -> s.isNotEmpty() && s.count { it.countOneBits() in 6..58 } * 2 > s.size }
            .sortedBy { it.key.durationMs }
        val sets = Sets(items.size)
        for (i in items.indices) {
            var j = i + 1
            while (j < items.size && items[j].key.durationMs - items[i].key.durationMs <= SAME_DURATION_MS) {
                val a = items[i].value
                val b = items[j].value
                if (a.size == b.size && a.indices.all { hamming(a[it], b[it]) <= limit }) sets.join(i, j)
                j++
            }
        }
        return sets.groups(items.map { it.key })
    }

    fun hamming(a: Long, b: Long): Int = (a xor b).countOneBits()

    /** dHash à partir d'une image 9×8 en niveaux de gris (72 valeurs, ligne par ligne). */
    fun dHash(gray9x8: IntArray): Long {
        require(gray9x8.size == 72)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                if (gray9x8[y * 9 + x] > gray9x8[y * 9 + x + 1]) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    /** Retire des groupes les photos supprimées et supprime les groupes devenus inutiles. */
    fun prune(groups: List<DuplicateGroup>, removed: Set<Long>): List<DuplicateGroup> =
        groups.mapNotNull { g ->
            val left = g.photos.filter { it.id !in removed }
            when {
                left.size < 2 -> null
                left.size == g.photos.size -> g
                else -> DuplicateGroup(left, if (g.keep.id in removed) bestOf(left) else g.keep, g.exact)
            }
        }
}
