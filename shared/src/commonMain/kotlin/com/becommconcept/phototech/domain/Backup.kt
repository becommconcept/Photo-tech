package com.becommconcept.phototech.domain

import com.becommconcept.phototech.model.Photo

/**
 * Sauvegarde des tags, albums et règles dans un fichier texte (une ligne par donnée, champs séparés par des tabulations).
 * Chaque photo est décrite par son identifiant et par « nom, date, taille », pour la retrouver sur un autre téléphone.
 */
object Backup {
    private const val HEADER = "# Photo-tech sauvegarde v1"

    fun write(
        photos: List<Photo>,
        tags: Map<Long, Set<String>>,
        albums: Map<String, List<Long>>,
        rules: Map<String, Set<String>>,
    ): String {
        val used = tags.keys + albums.values.flatten()
        val sb = StringBuilder(HEADER).append('\n')
        photos.filter { it.id in used }.forEach { p ->
            sb.append("P\t").append(p.id).append('\t').append(clean(p.name)).append('\t')
                .append(p.dateTakenMillis).append('\t').append(p.sizeBytes).append('\n')
        }
        tags.forEach { (id, set) -> set.forEach { sb.append("T\t").append(id).append('\t').append(clean(it)).append('\n') } }
        albums.forEach { (name, ids) ->
            sb.append("A\t").append(clean(name)).append('\t').append(ids.joinToString(",")).append('\n')
        }
        rules.forEach { (name, set) ->
            sb.append("R\t").append(clean(name)).append('\t').append(set.joinToString("|") { clean(it) }).append('\n')
        }
        return sb.toString()
    }

    class Content(
        val tags: Map<Long, Set<String>>,
        val albums: Map<String, List<Long>>,
        val rules: Map<String, Set<String>>,
        val unmatched: Int,
    )

    /** Lit une sauvegarde et rapporte les identifiants sur les photos de ce téléphone ; null si le fichier n'en est pas une. */
    fun read(text: String, photos: List<Photo>): Content? {
        val lines = text.lineSequence().toList()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        val byId = photos.associateBy { it.id }
        val byKey = photos.associateBy { key(it.name, it.dateTakenMillis, it.sizeBytes) }
        val idMap = HashMap<Long, Long?>()
        lines.forEach { line ->
            val f = line.split('\t')
            if (f.size >= 5 && f[0] == "P") {
                val oldId = f[1].toLongOrNull() ?: return@forEach
                val k = key(f[2], f[3].toLongOrNull() ?: 0, f[4].toLongOrNull() ?: 0)
                val local = byId[oldId]
                idMap[oldId] = when {
                    local != null && key(local.name, local.dateTakenMillis, local.sizeBytes) == k -> oldId
                    else -> byKey[k]?.id
                }
            }
        }
        fun map(id: Long): Long? = if (id in idMap) idMap[id] else id.takeIf { it in byId }
        val tags = HashMap<Long, MutableSet<String>>()
        val albums = LinkedHashMap<String, List<Long>>()
        val rules = HashMap<String, Set<String>>()
        lines.forEach { line ->
            val f = line.split('\t')
            when (f.getOrNull(0)) {
                "T" -> if (f.size >= 3) f[1].toLongOrNull()?.let(::map)?.let { tags.getOrPut(it) { mutableSetOf() } += f[2] }
                "A" -> if (f.size >= 2) albums[f[1]] = f.getOrNull(2).orEmpty().split(',').mapNotNull { it.toLongOrNull()?.let(::map) }
                "R" -> if (f.size >= 3) rules[f[1]] = f[2].split('|').filter { it.isNotBlank() }.toSet()
            }
        }
        return Content(tags, albums, rules, idMap.values.count { it == null })
    }

    private fun key(name: String, date: Long, size: Long) = "${clean(name)}|$date|$size"

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}
