package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.becommconcept.phototech.domain.CompressionPreview
import com.becommconcept.phototech.domain.EnrichController
import com.becommconcept.phototech.domain.FilterEngine
import com.becommconcept.phototech.domain.LumaMap
import com.becommconcept.phototech.domain.PhotoEditor
import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.sqrt

/** Filtres et compression : chaque résultat est une nouvelle photo, l'original n'est jamais réécrit. */
class AndroidPhotoEditor(private val context: Context, private val writer: MediaWriter) : PhotoEditor {

    private class Base(val key: String, val width: Int, val height: Int, val pixels: IntArray, val map: LumaMap)

    /** Dernières photos décodées pour l'aperçu, pour que le curseur d'intensité réagisse vite. */
    private val bases = object : LinkedHashMap<String, Base>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Base>?) = size > 2
    }

    private val videoCompressor = VideoCompressor(context)
    private val workDir get() = File(context.cacheDir, "work").apply { mkdirs() }
    init {
        // Restes d'une opération interrompue par la fermeture de l'appli.
        File(context.cacheDir, "work").deleteRecursively()
    }

    private val shareDir get() = File(context.cacheDir, "edited").apply { mkdirs() }

    override suspend fun preview(photo: Photo, filter: PhotoFilter?, intensity: Float, maxSide: Int): ImageBitmap? =
        withContext(Dispatchers.Default) {
            attempt {
                val base = base(photo, maxSide)
                val pixels = base.pixels.copyOf()
                if (filter != null) FilterEngine.apply(filter, intensity, pixels, base.width, base.height, base.map)
                Bitmap.createBitmap(pixels, base.width, base.height, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
        }

    private fun base(photo: Photo, maxSide: Int): Base {
        val key = "${photo.uri}:${photo.dateModifiedSeconds}:$maxSide"
        synchronized(bases) { bases[key] }?.let { return it }
        val uri = Uri.parse(photo.uri)
        val bitmap = if (photo.isVideo) VideoFrames(context).at(uri, listOf(PREVIEW_POSITION), maxSide).first() else decode(uri, maxSide)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val base = Base(key, bitmap.width, bitmap.height, pixels, lumaMap(bitmap))
        bitmap.recycle()
        synchronized(bases) { bases[key] = base }
        return base
    }

    override suspend fun saveFiltered(photo: Photo, filter: PhotoFilter, intensity: Float, onProgress: (Float) -> Unit): Long? =
        withContext(Dispatchers.IO) {
            attempt {
                withTempFile { file ->
                    render(photo, filter, intensity, file, onProgress)
                    insert(photo, filteredName(photo, filter), file, filteredType(photo))
                }
            }
        }

    private fun filteredName(photo: Photo, filter: PhotoFilter) =
        baseName(photo) + "_" + filter.name.lowercase() + if (photo.isVideo) ".mp4" else ".jpg"

    private fun filteredType(photo: Photo) = if (photo.isVideo) "video/mp4" else "image/jpeg"

    private suspend fun render(photo: Photo, filter: PhotoFilter, intensity: Float, target: File, onProgress: (Float) -> Unit) {
        if (photo.isVideo) check(videoCompressor.filter(photo, filter, intensity, target, onProgress)) { "réencodage impossible" }
        else renderFiltered(photo, filter, intensity, target)
    }

    override suspend fun filteredForSharing(
        photo: Photo, filter: PhotoFilter, intensity: Float, onProgress: (Float) -> Unit,
    ): Photo? =
        withContext(Dispatchers.IO) {
            attempt {
                val old = System.currentTimeMillis() - 60 * 60 * 1000
                shareDir.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
                val name = filteredName(photo, filter)
                val file = File(shareDir, UUID.randomUUID().toString().take(8) + "_" + name)
                render(photo, filter, intensity, file, onProgress)
                photo.copy(uri = Uri.fromFile(file).toString(), name = name, mimeType = filteredType(photo), sizeBytes = file.length())
            }
        }

    private suspend fun renderFiltered(photo: Photo, filter: PhotoFilter, intensity: Float, target: File) {
        val source = Uri.parse(photo.uri)
        val bitmap = decode(source, Int.MAX_VALUE)
        try {
            val map = lumaMap(bitmap)
            // Bande par bande : une photo de 50 Mpx ne tient pas en mémoire sous forme de tableau.
            val strip = 128
            val pixels = IntArray(bitmap.width * strip)
            var y = 0
            while (y < bitmap.height) {
                kotlin.coroutines.coroutineContext.ensureActive()
                val rows = minOf(strip, bitmap.height - y)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, rows)
                FilterEngine.apply(filter, intensity, pixels, bitmap.width, bitmap.height, map, firstRow = y, rows = rows)
                bitmap.setPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, rows)
                y += rows
            }
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        } finally {
            bitmap.recycle()
        }
        writer.copyMetadata(source, target)
    }

    private fun lumaMap(bitmap: Bitmap): LumaMap {
        val scale = FilterEngine.MAP_SIZE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()
        return FilterEngine.lumaMap(pixels, w, h)
    }

    override suspend fun compressionPreview(photo: Photo, level: CompressionLevel): CompressionPreview? =
        withContext(Dispatchers.IO) {
            attempt {
                withTempFile { file ->
                    renderCompressed(photo, level, file)
                    CompressionPreview(
                        before = decode(Uri.parse(photo.uri), PREVIEW_SIDE).asImageBitmap(),
                        after = decode(Uri.fromFile(file), PREVIEW_SIDE).asImageBitmap(),
                        beforeBytes = photo.sizeBytes,
                        afterBytes = file.length(),
                    )
                }
            }
        }

    override suspend fun saveCompressed(photo: Photo, level: CompressionLevel, onProgress: (Float) -> Unit): Long? = withContext(Dispatchers.IO) {
        attempt {
            if (photo.isVideo) return@attempt withTempFile { file ->
                if (!videoCompressor.compress(photo, level, file, onProgress = onProgress) || file.length() * 5 > photo.sizeBytes * 4) null
                else insert(photo, baseName(photo) + EnrichController.COMPRESSED_SUFFIX + ".mp4", file, "video/mp4")
            }
            withTempFile { file ->
                renderCompressed(photo, level, file)
                // Moins de 20 % de gain : cela ne vaut pas la perte de qualité.
                if (file.length() * 5 > photo.sizeBytes * 4) return@withTempFile null
                val check = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, check)
                if (check.outWidth <= 0) return@withTempFile null
                insert(photo, baseName(photo) + EnrichController.COMPRESSED_SUFFIX + ".jpg", file)
            }
        }
    }

    private fun renderCompressed(photo: Photo, level: CompressionLevel, target: File) {
        val source = Uri.parse(photo.uri)
        val bitmap = decode(source, level.maxSide, keepColors = true)
        try {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, level.quality, it)) }
        } finally {
            bitmap.recycle()
        }
        writer.copyMetadata(source, target)
    }

    override suspend fun discard(photoIds: List<Long>) = withContext(Dispatchers.IO) { writer.delete(photoIds) }

    private fun insert(photo: Photo, name: String, file: File, mimeType: String = "image/jpeg"): Long? =
        writer.insert(name, mimeType, photo.folder, photo.dateTakenMillis) { out -> file.inputStream().use { it.copyTo(out) } }

    private fun baseName(photo: Photo) = photo.name.substringBeforeLast('.').ifEmpty { "photo" }

    private inline fun <T> withTempFile(block: (File) -> T): T {
        val file = File(workDir, UUID.randomUUID().toString() + ".tmp")
        try {
            return block(file)
        } finally {
            file.delete()
        }
    }

    /** Renvoie null en cas d'échec (photo illisible, mémoire insuffisante) mais laisse passer l'annulation. */
    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun decode(uri: Uri, maxSide: Int, keepColors: Boolean = false): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(
                1.0,
                maxSide.toDouble() / maxOf(w, h),
                sqrt(MAX_PIXELS / (w.toDouble() * h)),
            )
            if (scale < 1.0) d.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.isMutableRequired = true
            if (!keepColors) d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }

    private companion object {
        const val PREVIEW_SIDE = 2048
        /** Instant de la vidéo montré dans l'aperçu d'un filtre, de 0 (début) à 1 (fin). */
        const val PREVIEW_POSITION = 0.3f
        const val MAX_PIXELS = 50_000_000.0
    }
}
