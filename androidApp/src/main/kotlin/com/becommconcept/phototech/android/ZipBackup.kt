package com.becommconcept.phototech.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.becommconcept.phototech.domain.BackupResult
import com.becommconcept.phototech.domain.BackupTool
import com.becommconcept.phototech.model.Photo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

/** Copie les originaux dans une archive ZIP, à l'endroit choisi par l'utilisateur. */
class ZipBackup(
    private val context: Context,
    private val bridge: ActivityBridge,
    private val writer: MediaWriter,
) : BackupTool {

    override suspend fun backup(photos: List<Photo>, onProgress: (Int) -> Unit): BackupResult {
        val date = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.FRANCE).format(Date())
        val target = bridge.createDocument("Photo-tech_$date.zip") ?: return BackupResult.Cancelled
        return withContext(Dispatchers.IO) {
            try {
                val entries = photos.map { Entry(it.folder + it.name, it.dateTakenMillis, it) }
                val bytes = (context.contentResolver.openOutputStream(target, "w") ?: error("emplacement inaccessible")).use { out ->
                    write(out, entries, { writer.openOriginal(Uri.parse(it.uri)) }, onProgress)
                }
                // Relecture complète avant de permettre la suppression, sauf dans le cloud (il faudrait tout retélécharger).
                if (target.authority in LOCAL_AUTHORITIES) {
                    val count = (context.contentResolver.openInputStream(target) ?: error("archive illisible")).use { verify(it) }
                    check(count == photos.size) { "l'archive est incomplète" }
                }
                BackupResult.Done(photos.size, bytes)
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
                if (e is CancellationException) throw e
                BackupResult.Failed(e.message?.takeIf { it.isNotBlank() } ?: "erreur d'écriture")
            }
        }
    }

    class Entry<T>(val path: String, val timeMillis: Long, val source: T)

    companion object {
        private val LOCAL_AUTHORITIES = setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents")

        /** Écrit l'archive et renvoie le nombre d'octets copiés. Échoue si une seule photo est illisible. */
        suspend fun <T> write(
            out: OutputStream,
            entries: List<Entry<T>>,
            open: (T) -> InputStream?,
            onProgress: (Int) -> Unit,
        ): Long {
            var total = 0L
            val used = HashSet<String>()
            ZipOutputStream(out.buffered()).use { zip ->
                // Les photos sont déjà compressées : on les range telles quelles.
                zip.setLevel(Deflater.NO_COMPRESSION)
                entries.forEachIndexed { i, e ->
                    onProgress(i)
                    coroutineContext.ensureActive()
                    val entry = ZipEntry(uniqueName(e.path.trimStart('/').ifEmpty { "photo" }, used))
                    if (e.timeMillis > 0) entry.time = e.timeMillis
                    zip.putNextEntry(entry)
                    total += (open(e.source) ?: error("une photo est illisible")).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            return total
        }

        /** Relit toute l'archive (les sommes de contrôle sont vérifiées) et renvoie le nombre de photos. */
        fun verify(input: InputStream): Int {
            var count = 0
            val buffer = ByteArray(64 * 1024)
            ZipInputStream(input.buffered()).use { zip ->
                while (zip.nextEntry != null) {
                    while (zip.read(buffer) >= 0) Unit
                    count++
                }
            }
            return count
        }

        private fun uniqueName(path: String, used: MutableSet<String>): String {
            var name = path
            var n = 2
            while (!used.add(name.lowercase())) {
                val dot = path.lastIndexOf('.').takeIf { it > path.lastIndexOf('/') } ?: path.length
                name = path.substring(0, dot) + " ($n)" + path.substring(dot)
                n++
            }
            return name
        }
    }
}
