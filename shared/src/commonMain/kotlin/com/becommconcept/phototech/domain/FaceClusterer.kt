package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.Face
import com.becommconcept.phototech.model.Person
import kotlin.math.sqrt

/**
 * Regroupe les visages en personnes.
 * Les visages nommés par l'utilisateur servent de points de départ ; chaque autre visage rejoint
 * la personne la plus ressemblante si la ressemblance dépasse le seuil, sinon il en crée une nouvelle.
 */
object FaceClusterer {
    const val HIDDEN = ""

    /** Seuil de ressemblance (cosinus) au-delà duquel deux visages sont la même personne. */
    const val THRESHOLD = 0.42f

    private class Cluster(val name: String?) {
        val faces = ArrayList<Face>()
        val sum = FloatArray(512)
        var norm = FloatArray(512)

        fun add(f: Face) {
            faces += f
            for (i in 0 until 512) sum[i] += f.embedding[i] / 127f
            var n = 0f
            for (i in 0 until 512) n += sum[i] * sum[i]
            val inv = if (n > 0) 1f / sqrt(n) else 0f
            norm = FloatArray(512) { sum[it] * inv }
        }

        fun similarity(f: Face): Float {
            var s = 0f
            for (i in 0 until 512) s += norm[i] * (f.embedding[i] / 127f)
            return s
        }
    }

    /**
     * [names] : clé de visage → nom donné par l'utilisateur ([HIDDEN] = visage masqué).
     * Renvoie les personnes d'au moins [minPhotos] photos (toujours les personnes nommées), les plus présentes d'abord.
     */
    fun cluster(faces: List<Face>, names: Map<String, String>, minPhotos: Int = 3): List<Person> {
        val clusters = ArrayList<Cluster>()
        val byName = HashMap<String, Cluster>()
        faces.forEach { f ->
            val n = names[f.key] ?: return@forEach
            byName.getOrPut(n) { Cluster(n).also { clusters += it } }.add(f)
        }
        faces.forEach { f ->
            if (f.key in names) return@forEach
            var best: Cluster? = null
            var bestSim = THRESHOLD
            for (c in clusters) {
                val s = c.similarity(f)
                if (s > bestSim) { bestSim = s; best = c }
            }
            (best ?: Cluster(null).also { clusters += it }).add(f)
        }
        return clusters
            .filter { it.name != HIDDEN }
            .filter { it.name != null || it.faces.map { f -> f.photoId }.distinct().size >= minPhotos }
            .map { c -> Person(c.name ?: ("?" + c.faces.first().key), c.name, c.faces.toList()) }
            .sortedWith(compareBy<Person> { it.name == null }.thenByDescending { it.photoIds.size })
    }
}
