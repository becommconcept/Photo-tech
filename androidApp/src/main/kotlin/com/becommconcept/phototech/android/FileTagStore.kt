package com.becommconcept.phototech.android

import android.content.Context
import com.becommconcept.phototech.domain.TagStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Tags enregistrés dans un fichier texte privé de l'appli : une ligne par photo, « id<TAB>tag1|tag2 ». */
class FileTagStore(context: Context) : TagStore {
    private val file = File(context.filesDir, "tags.tsv")
    private val _tags = MutableStateFlow(load())
    override val tags: StateFlow<Map<Long, Set<String>>> = _tags

    private fun load(): Map<Long, Set<String>> = runCatching {
        if (!file.exists()) return@runCatching emptyMap()
        file.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            val id = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val set = parts.getOrNull(1).orEmpty().split('|').filter { it.isNotBlank() }.toSet()
            if (set.isEmpty()) null else id to set
        }.toMap()
    }.getOrDefault(emptyMap())

    @Synchronized
    override fun add(photoIds: Collection<Long>, tag: String) = change(photoIds) { it + clean(tag) }

    @Synchronized
    override fun remove(photoIds: Collection<Long>, tag: String) = change(photoIds) { it - tag }

    @Synchronized
    override fun rename(old: String, new: String) {
        val ids = _tags.value.filterValues { old in it }.keys
        change(ids) { it - old + clean(new) }
    }

    @Synchronized
    override fun delete(tag: String) {
        val ids = _tags.value.filterValues { tag in it }.keys
        change(ids) { it - tag }
    }

    private fun clean(tag: String) = tag.replace('\t', ' ').replace('|', ' ').trim()

    private fun change(ids: Collection<Long>, transform: (Set<String>) -> Set<String>) {
        val map = _tags.value.toMutableMap()
        ids.forEach { id ->
            val next = transform(map[id].orEmpty())
            if (next.isEmpty()) map.remove(id) else map[id] = next
        }
        _tags.value = map
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(map.entries.joinToString("\n") { (id, set) -> "$id\t" + set.joinToString("|") })
            tmp.renameTo(file)
        }
    }
}
