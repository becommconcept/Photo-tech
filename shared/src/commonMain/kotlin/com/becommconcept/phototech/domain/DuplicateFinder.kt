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
        val parent = IntArray(items.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }
        for (i in items.indices) {
            var j = i + 1
            while (j < items.size &&
                items[j].key.dateTakenMillis - items[i].key.dateTakenMillis <= windowMillis
            ) {
                if (hamming(items[i].value, items[j].value) <= maxDistance) {
                    parent[find(j)] = find(i)
                }
                j++
            }
        }
        return items.indices
            .groupBy { find(it) }
            .values
            .filter { it.size > 1 }
            .map { idx ->
                val group = idx.map { items[it].key }
                DuplicateGroup(group, bestOf(group), exact = false)
            }
            .sortedByDescending { it.reclaimableBytes }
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
