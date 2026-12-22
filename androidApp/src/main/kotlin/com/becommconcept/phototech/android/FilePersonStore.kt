package com.becommconcept.phototech.android

import android.content.Context
import com.becommconcept.phototech.domain.PersonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Noms des personnes : une ligne par visage, « clé<TAB>nom » (nom vide = visage masqué). */
class FilePersonStore(context: Context) : PersonStore {
    private val file = File(context.filesDir, "people.tsv")
    private val _names = MutableStateFlow(load())
    override val names: StateFlow<Map<String, String>> = _names

    private fun load(): Map<String, String> = runCatching {
        if (!file.exists()) return@runCatching emptyMap()
        file.readLines().mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()
    }.getOrDefault(emptyMap())

    @Synchronized
    override fun assign(faceKeys: Collection<String>, name: String) =
        save(_names.value + faceKeys.associateWith { name.replace('\t', ' ').replace('\n', ' ') })

    @Synchronized
    override fun clear(faceKeys: Collection<String>) = save(_names.value - faceKeys.toSet())

    private fun save(map: Map<String, String>) {
        _names.value = map
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(map.entries.joinToString("\n") { (k, v) -> "$k\t$v" })
            tmp.renameTo(file)
        }
    }
}
