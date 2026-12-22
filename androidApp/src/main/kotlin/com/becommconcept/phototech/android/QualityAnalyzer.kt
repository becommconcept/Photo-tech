package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import com.becommconcept.phototech.domain.QualityJudge
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoQuality
import java.io.File
import kotlin.math.roundToInt

/** Mesure la netteté et la luminosité des photos sur leur miniature, des vidéos sur quelques images ; résultats gardés en cache. */
class QualityAnalyzer(private val context: Context) {
    private val cache = QualityCache(File(context.filesDir, "quality.tsv"))

    fun analyze(photo: Photo, uri: Uri): PhotoQuality? {
        cache.get(photo)?.let { return it }
        val side = QualityJudge.MEASURE_SIZE
        if (photo.isVideo) {
            val frames = VideoFrames(context).at(uri, listOf(0.1f, 0.5f, 0.9f), side)
            // La meilleure image compte : une vidéo qui s'ouvre sur un fondu au noir n'est pas ratée.
            val best = frames.mapNotNull { f -> measure(f).also { f.recycle() } }.maxByOrNull { it.contrast }
            if (best != null) cache.put(photo, best)
            return best
        }
        val thumb = runCatching { context.contentResolver.loadThumbnail(uri, Size(side, side), null) }.getOrNull() ?: return null
        val quality = measure(thumb)
        thumb.recycle()
        if (quality != null) cache.put(photo, quality)
        return quality
    }

    private fun measure(source: Bitmap): PhotoQuality? {
        val scale = QualityJudge.MEASURE_SIZE.toFloat() / maxOf(source.width, source.height)
        val small = if (scale < 0.95f) Bitmap.createScaledBitmap(
            source, (source.width * scale).roundToInt().coerceAtLeast(1), (source.height * scale).roundToInt().coerceAtLeast(1), true,
        ) else source
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        return QualityJudge.measure(pixels, small.width, small.height).also { if (small !== source) small.recycle() }
    }

    fun save() = cache.save()
}

/** Une ligne par photo : « id, date de modif, taille, netteté, luminosité, contraste, sombre, clair ». */
private class QualityCache(private val file: File) {
    private class Entry(val modified: Long, val size: Long, val quality: PhotoQuality)

    private val entries = HashMap<Long, Entry>()
    private var loaded = false
    private var dirty = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        file.forEachLine { line ->
            val f = line.split('\t')
            if (f.size == 8) runCatching {
                entries[f[0].toLong()] = Entry(
                    f[1].toLong(), f[2].toLong(),
                    PhotoQuality(f[3].toFloat(), f[4].toFloat(), f[5].toFloat(), f[6].toInt(), f[7].toInt()),
                )
            }
        }
    }

    @Synchronized
    fun get(photo: Photo): PhotoQuality? {
        ensureLoaded()
        return entries[photo.id]?.takeIf { it.modified == photo.dateModifiedSeconds && it.size == photo.sizeBytes }?.quality
    }

    @Synchronized
    fun put(photo: Photo, quality: PhotoQuality) {
        ensureLoaded()
        entries[photo.id] = Entry(photo.dateModifiedSeconds, photo.sizeBytes, quality)
        dirty = true
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { w ->
            entries.forEach { (id, e) ->
                val q = e.quality
                w.write("$id\t${e.modified}\t${e.size}\t${q.sharpness}\t${q.brightness}\t${q.contrast}\t${q.low}\t${q.high}\n")
            }
        }
        tmp.renameTo(file)
        dirty = false
    }
}
