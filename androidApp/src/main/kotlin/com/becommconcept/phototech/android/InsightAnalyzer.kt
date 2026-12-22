package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.location.Geocoder
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.model.Place
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToLong

/**
 * Analyse du contenu des photos, et des vidéos sur quelques images :
 * - position GPS lue dans les métadonnées (nécessite ACCESS_MEDIA_LOCATION) ;
 * - nom du lieu par le géocodeur d'Android (service Google, coordonnées envoyées) ;
 * - objets et texte reconnus par ML Kit, sur le téléphone.
 */
class InsightAnalyzer(private val context: Context) {
    private val cache = InsightCache(File(context.filesDir, "insights.tsv"))
    private val placeCache = PlaceCache(File(context.filesDir, "places.tsv"))
    private val labeler by lazy {
        ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.75f).build())
    }
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val geocoder by lazy { if (Geocoder.isPresent()) Geocoder(context, Locale.FRENCH) else null }

    private val faceAnalyzer = FaceAnalyzer(context)
    private val videoFrames = VideoFrames(context)

    suspend fun analyze(photo: Photo, uri: Uri): PhotoInsight? {
        val cached = cache.get(photo)
        var faces = faceAnalyzer.cached(photo.id, photo.dateModifiedSeconds)
        var images: List<Bitmap> = emptyList()
        if (cached == null || faces == null) {
            images = if (photo.isVideo) videoFrames.at(uri, VIDEO_POSITIONS, MAX_SIDE)
            else listOfNotNull(runCatching { loadSmall(uri) }.getOrNull())
            if (images.isEmpty()) return null
        }
        val base = cached ?: run {
            val location = if (photo.isVideo) videoFrames.location(uri) else readLocation(uri)
            val labels = images.flatMap { runCatching { labels(it) }.getOrDefault(emptyList()) }.distinct()
            val text = images.map { runCatching { text(it) }.getOrDefault("") }
                .filter { it.isNotEmpty() }.distinct().joinToString(" ").take(MAX_TEXT)
            PhotoInsight(location = location, labels = labels, text = text).also { cache.put(photo, it) }
        }
        if (faces == null) {
            faces = runCatching { faceAnalyzer.analyze(photo.id, photo.dateModifiedSeconds, images) }.getOrDefault(emptyList())
        }
        images.forEach { it.recycle() }
        val place = base.location?.let { placeOf(it) }
        return base.copy(place = place, faces = faces)
    }

    /** Efface le texte lu, la position et les visages de ces photos. */
    fun forget(photoIds: List<Long>) {
        cache.remove(photoIds)
        faceAnalyzer.forget(photoIds)
        save()
    }

    fun save() {
        cache.save()
        placeCache.save()
        faceAnalyzer.save()
    }

    private fun readLocation(uri: Uri): GeoPoint? = runCatching {
        val original = MediaStore.setRequireOriginal(uri)
        context.contentResolver.openInputStream(original)?.use { input ->
            ExifInterface(input).latLong?.let { (lat, lon) ->
                if (lat == 0.0 && lon == 0.0) null else GeoPoint(lat, lon)
            }
        }
    }.getOrNull()

    private fun loadSmall(uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            val max = MAX_SIDE
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1.0, max.toDouble() / maxOf(w, h))
            if (scale < 1.0) d.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    private suspend fun labels(bitmap: Bitmap): List<String> =
        labeler.process(InputImage.fromBitmap(bitmap, 0)).await()
            .mapNotNull { Labels.french(it.text) }
            .distinct()

    private suspend fun text(bitmap: Bitmap): String =
        recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text
            .replace(Regex("\\s+"), " ").trim().lowercase().take(MAX_TEXT)

    /** Nom du lieu, mis en cache par zone d'environ 1 km. */
    private fun placeOf(point: GeoPoint): Place? {
        val key = "${(point.lat * 100).roundToLong()},${(point.lon * 100).roundToLong()}"
        placeCache.get(key)?.let { return it }
        val g = geocoder ?: return null
        @Suppress("DEPRECATION")
        val address = runCatching { g.getFromLocation(point.lat, point.lon, 1)?.firstOrNull() }.getOrNull() ?: return null
        val place = Place(
            city = address.locality ?: address.subAdminArea ?: address.adminArea,
            country = address.countryName,
        )
        placeCache.put(key, place)
        return place
    }

    private companion object {
        const val MAX_SIDE = 1024
        const val MAX_TEXT = 2000
        /** Instants analysés dans une vidéo, de 0 (début) à 1 (fin). */
        val VIDEO_POSITIONS = listOf(0.15f, 0.5f, 0.85f)
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWith(Result.failure(it)) }
}

/** Résultats d'analyse par photo : « id, date de modif, lat, lon, objets, texte ». */
private class InsightCache(private val file: File) {
    private val entries = HashMap<Long, Pair<Long, PhotoInsight>>()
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
                if (f.size == 6) {
                    val loc = if (f[2].isNotEmpty()) GeoPoint(f[2].toDouble(), f[3].toDouble()) else null
                    entries[f[0].toLong()] = f[1].toLong() to PhotoInsight(
                        location = loc,
                        labels = f[4].split('|').filter { it.isNotBlank() },
                        text = f[5],
                    )
                }
            }
        }
    }

    @Synchronized
    fun get(photo: Photo): PhotoInsight? {
        ensureLoaded()
        val (modified, insight) = entries[photo.id] ?: return null
        return insight.takeIf { modified == photo.dateModifiedSeconds }
    }

    @Synchronized
    fun remove(ids: List<Long>) {
        ensureLoaded()
        ids.forEach { if (entries.remove(it) != null) dirty = true }
    }

    @Synchronized
    fun put(photo: Photo, insight: PhotoInsight) {
        ensureLoaded()
        entries[photo.id] = photo.dateModifiedSeconds to insight
        dirty = true
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { w ->
            entries.forEach { (id, pair) ->
                val (modified, i) = pair
                w.write(
                    "$id\t$modified\t${i.location?.lat ?: ""}\t${i.location?.lon ?: ""}\t" +
                        i.labels.joinToString("|") + "\t" + i.text.replace('\t', ' ').replace('\n', ' ') + "\n",
                )
            }
        }
        tmp.renameTo(file)
        dirty = false
    }
}

private class PlaceCache(private val file: File) {
    private val entries = HashMap<String, Place>()
    private var loaded = false
    private var dirty = false

    @Synchronized
    fun get(key: String): Place? {
        if (!loaded) {
            loaded = true
            runCatching {
                if (file.exists()) file.forEachLine { line ->
                    val f = line.split('\t')
                    if (f.size == 3) entries[f[0]] = Place(f[1].ifEmpty { null }, f[2].ifEmpty { null })
                }
            }
        }
        return entries[key]
    }

    @Synchronized
    fun put(key: String, place: Place) {
        get(key)
        entries[key] = place
        dirty = true
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(entries.entries.joinToString("\n") { (k, p) -> "$k\t${p.city.orEmpty()}\t${p.country.orEmpty()}" })
        tmp.renameTo(file)
        dirty = false
    }
}
