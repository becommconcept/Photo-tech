package com.becommconcept.phototech.android

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import com.becommconcept.phototech.domain.DuplicateFinder
import com.becommconcept.phototech.domain.PhotoLibrary
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.model.PhotoQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Calendar

/** Accès à la galerie Android par MediaStore. Les suppressions passent par la corbeille du système. */
class AndroidPhotoLibrary(
    private val context: Context,
    private val requester: MediaRequester,
) : PhotoLibrary {

    private val resolver: ContentResolver get() = context.contentResolver
    private val images: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    private val videos: Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    /** Photos et vidéos partagent les mêmes identifiants dans la table « files ». */
    private val files: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
    private val cache = HashCache(File(context.filesDir, "hashes.tsv"))
    private val analyzer = InsightAnalyzer(context)
    private val qualityAnalyzer = QualityAnalyzer(context)

    override suspend fun loadPhotos(): List<Photo> = withContext(Dispatchers.IO) { query(trashed = false) }

    override suspend fun loadTrashed(): List<Photo> = withContext(Dispatchers.IO) { query(trashed = true) }

    private fun query(trashed: Boolean): List<Photo> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
        )
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})",
            )
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_ADDED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val result = ArrayList<Photo>()
        val calendar = Calendar.getInstance()
        resolver.query(files, projection, args, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val modCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val durCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val typeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val video = c.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                calendar.timeInMillis = taken
                val mime = c.getString(mimeCol) ?: ""
                result += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(if (video) videos else images, id).toString(),
                    name = c.getString(nameCol) ?: "",
                    sizeBytes = c.getLong(sizeCol),
                    dateTakenMillis = taken,
                    dateModifiedSeconds = c.getLong(modCol),
                    year = calendar.get(Calendar.YEAR),
                    month = calendar.get(Calendar.MONTH) + 1,
                    day = calendar.get(Calendar.DAY_OF_MONTH),
                    width = c.getInt(wCol),
                    height = c.getInt(hCol),
                    folder = c.getString(pathCol) ?: "",
                    mimeType = if (video && !mime.startsWith("video/")) "video/mp4" else mime,
                    durationMs = if (video) c.getLong(durCol) else 0,
                )
            }
        }
        return result.sortedByDescending { it.dateTakenMillis }
    }

    private fun uriOf(photo: Photo): Uri = ContentUris.withAppendedId(if (photo.isVideo) videos else images, photo.id)

    override suspend fun contentHash(photo: Photo): String? = withContext(Dispatchers.IO) {
        cache.get(photo)?.md5?.let { return@withContext it }
        val md5 = runCatching {
            val digest = MessageDigest.getInstance("MD5")
            resolver.openInputStream(uriOf(photo))?.use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            } ?: return@runCatching null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
        if (md5 != null) cache.put(photo, md5 = md5)
        md5
    }

    override suspend fun perceptualHash(photo: Photo): Long? = withContext(Dispatchers.IO) {
        cache.get(photo)?.dhash?.let { return@withContext it }
        val hash = runCatching {
            val thumb = resolver.loadThumbnail(uriOf(photo), Size(96, 96), null)
            val small = Bitmap.createScaledBitmap(thumb, 9, 8, true)
            val gray = IntArray(72)
            for (y in 0 until 8) for (x in 0 until 9) {
                val p = small.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                gray[y * 9 + x] = (r * 299 + g * 587 + b * 114) / 1000
            }
            if (small !== thumb) small.recycle()
            thumb.recycle()
            DuplicateFinder.dHash(gray)
        }.getOrNull()
        if (hash != null) cache.put(photo, dhash = hash)
        hash
    }

    override suspend fun insight(photo: Photo): PhotoInsight? = withContext(Dispatchers.IO) {
        if (photo.isVideo) return@withContext null
        runCatching { analyzer.analyze(photo, uriOf(photo)) }.getOrNull()
    }

    override suspend fun quality(photo: Photo): PhotoQuality? = withContext(Dispatchers.IO) {
        runCatching { qualityAnalyzer.analyze(photo, uriOf(photo)) }.getOrNull()
    }

    override suspend fun forget(photos: List<Photo>) = withContext(Dispatchers.IO) {
        analyzer.forget(photos.map { it.id })
    }

    override suspend fun saveHashCache() = withContext(Dispatchers.IO) {
        cache.save()
        analyzer.save()
        qualityAnalyzer.save()
    }

    override suspend fun moveToTrash(photos: List<Photo>): Boolean =
        requester.request(MediaStore.createTrashRequest(resolver, photos.map(::uriOf), true))

    override suspend fun restore(photos: List<Photo>): Boolean =
        requester.request(MediaStore.createTrashRequest(resolver, photos.map(::uriOf), false))

    override suspend fun deleteForever(photos: List<Photo>): Boolean =
        requester.request(MediaStore.createDeleteRequest(resolver, photos.map(::uriOf)))
}

/** Empreintes déjà calculées, invalidées si le fichier a changé (date de modification ou taille). */
private class HashCache(private val file: File) {
    data class Entry(val modified: Long, val size: Long, val md5: String?, val dhash: Long?)

    private val entries = HashMap<Long, Entry>()
    private var loaded = false
    private var dirty = false

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        runCatching {
            file.forEachLine { line ->
                val f = line.split('\t')
                if (f.size == 5) {
                    entries[f[0].toLong()] = Entry(
                        f[1].toLong(), f[2].toLong(),
                        f[3].ifEmpty { null }, f[4].ifEmpty { null }?.toLong(),
                    )
                }
            }
        }
    }

    @Synchronized
    fun get(photo: Photo): Entry? {
        ensureLoaded()
        val e = entries[photo.id] ?: return null
        return e.takeIf { it.modified == photo.dateModifiedSeconds && it.size == photo.sizeBytes }
    }

    @Synchronized
    fun put(photo: Photo, md5: String? = null, dhash: Long? = null) {
        ensureLoaded()
        val old = get(photo)
        entries[photo.id] = Entry(
            photo.dateModifiedSeconds, photo.sizeBytes,
            md5 ?: old?.md5, dhash ?: old?.dhash,
        )
        dirty = true
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { w ->
            entries.forEach { (id, e) ->
                w.write("$id\t${e.modified}\t${e.size}\t${e.md5 ?: ""}\t${e.dhash ?: ""}\n")
            }
        }
        tmp.renameTo(file)
        dirty = false
    }
}
