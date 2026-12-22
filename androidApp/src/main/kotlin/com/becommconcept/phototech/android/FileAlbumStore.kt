package com.becommconcept.phototech.android

import android.content.Context
import com.becommconcept.phototech.domain.AlbumStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Albums enregistrés dans un fichier texte privé : une ligne par album, « nom<TAB>id1,id2,… ». */
class FileAlbumStore(context: Context) : AlbumStore {
    private val file = File(context.filesDir, "albums.tsv")
    private val _albums = MutableStateFlow(load())
    override val albums: StateFlow<Map<String, List<Long>>> = _albums

    /** Règles dans « album-rules.tsv » : « nom<TAB>tag1|tag2 ». */
    private val rulesFile = File(context.filesDir, "album-rules.tsv")
    private val _rules = MutableStateFlow(loadRules())
    override val rules: StateFlow<Map<String, Set<String>>> = _rules

    private fun loadRules(): Map<String, Set<String>> = runCatching {
        if (!rulesFile.exists()) return@runCatching emptyMap()
        rulesFile.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            val name = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val tags = parts.getOrNull(1).orEmpty().split('|').filter { it.isNotBlank() }.toSet()
            if (tags.isEmpty()) null else name to tags
        }.toMap()
    }.getOrDefault(emptyMap())

    @Synchronized
    override fun setRule(name: String, tags: Set<String>) = editRules {
        if (tags.isEmpty()) it.remove(name) else it[name] = tags
    }

    private fun editRules(block: (MutableMap<String, Set<String>>) -> Unit) {
        val map = LinkedHashMap(_rules.value)
        block(map)
        _rules.value = map
        runCatching {
            val tmp = File(rulesFile.parentFile, rulesFile.name + ".tmp")
            tmp.writeText(map.entries.joinToString("\n") { (n, t) -> n + "\t" + t.joinToString("|") })
            tmp.renameTo(rulesFile)
        }
    }

    private fun load(): Map<String, List<Long>> = runCatching {
        if (!file.exists()) return@runCatching emptyMap()
        file.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            val name = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            name to parts.getOrNull(1).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        }.toMap(LinkedHashMap())
    }.getOrDefault(emptyMap())

    private fun clean(name: String) = name.replace('\t', ' ').replace('\n', ' ').trim()

    @Synchronized
    override fun create(name: String) = edit { if (clean(name) !in it) it[clean(name)] = emptyList() }

    @Synchronized
    override fun rename(old: String, new: String) = edit {
        val ids = it.remove(old) ?: return@edit
        val target = clean(new)
        it[target] = (it[target].orEmpty() + ids).distinct()
        _rules.value[old]?.let { tags ->
            editRules { r -> r.remove(old); r[target] = r[target].orEmpty() + tags }
        }
    }

    @Synchronized
    override fun delete(name: String) {
        edit { it.remove(name) }
        editRules { it.remove(name) }
    }

    @Synchronized
    override fun add(name: String, photoIds: Collection<Long>) = edit {
        val n = clean(name)
        it[n] = (it[n].orEmpty() + photoIds).distinct()
    }

    @Synchronized
    override fun remove(name: String, photoIds: Collection<Long>) = edit {
        val set = photoIds.toSet()
        it[name]?.let { ids -> it[name] = ids.filter { id -> id !in set } }
    }

    private fun edit(block: (MutableMap<String, List<Long>>) -> Unit) {
        val map = LinkedHashMap(_albums.value)
        block(map)
        _albums.value = map
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(map.entries.joinToString("\n") { (name, ids) -> name + "\t" + ids.joinToString(",") })
            tmp.renameTo(file)
        }
    }
}
