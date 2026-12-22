package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.becommconcept.phototech.domain.FaceClusterer
import com.becommconcept.phototech.model.Face
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.tensorflow.lite.Interpreter
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Détection des visages (ML Kit) et calcul de leur empreinte (GhostFaceNet, TensorFlow Lite),
 * entièrement sur le téléphone. Les vignettes des visages sont gardées dans les fichiers privés de l'appli.
 */
class FaceAnalyzer(private val context: Context) {
    private val thumbDir = File(context.filesDir, "faces").apply { mkdirs() }
    // faces2.bin : ajoute l'état des yeux ; l'ancien fichier (sans yeux) est abandonné.
    private val cache = FaceCache(File(context.filesDir, "faces2.bin")).also { File(context.filesDir, "faces.bin").delete() }
    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.08f)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build(),
        )
    }
    private val interpreter by lazy {
        val fd = context.assets.openFd("ghostfacenet.tflite")
        val buffer = FileInputStream(fd.fileDescriptor).channel
            .map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        Interpreter(buffer, Interpreter.Options().setNumThreads(2))
    }

    /** Visages en cache pour cette photo, ou null s'il faut l'analyser. */
    fun cached(photoId: Long, modified: Long): List<Face>? = cache.get(photoId, modified)?.let { list ->
        list.mapIndexed { i, (e, eyes) -> Face(photoId, i, thumbFile(photoId, i).toURI().toString(), e, eyes) }
    }

    /** [images] : la photo, ou plusieurs images d'une même vidéo ; une personne vue sur plusieurs images n'est gardée qu'une fois. */
    suspend fun analyze(photoId: Long, modified: Long, images: List<Bitmap>): List<Face> {
        val faces = ArrayList<Face>()
        images.forEach { detect(photoId, it, faces, video = images.size > 1) }
        cache.put(photoId, modified, faces.map { it.embedding to it.eyesClosed })
        return faces
    }

    private suspend fun detect(photoId: Long, bitmap: Bitmap, faces: MutableList<Face>, video: Boolean) {
        val detected = runCatching { detector.process(InputImage.fromBitmap(bitmap, 0)).await() }.getOrDefault(emptyList())
        detected
            .filter { it.boundingBox.width() >= 48 && it.boundingBox.height() >= 48 }
            .take(MAX_FACES - faces.size)
            .forEach { f ->
                val crop = alignedCrop(bitmap, f.boundingBox.exactCenterX(), f.boundingBox.exactCenterY(),
                    max(f.boundingBox.width(), f.boundingBox.height()).toFloat(), f.headEulerAngleZ) ?: return@forEach
                val emb = runCatching { embed(crop) }.getOrNull()
                val l = f.leftEyeOpenProbability
                val r = f.rightEyeOpenProbability
                // Un clignement pendant une vidéo ne veut rien dire.
                val eyes = if (video || l == null || r == null) null else (l < 0.35f && r < 0.35f)
                if (emb != null && !(video && faces.any { similarity(it.embedding, emb) > FaceClusterer.THRESHOLD })) {
                    val i = faces.size
                    val thumb = Bitmap.createScaledBitmap(crop, 128, 128, true)
                    runCatching { thumbFile(photoId, i).outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
                    if (thumb !== crop) thumb.recycle()
                    faces += Face(photoId, i, thumbFile(photoId, i).toURI().toString(), emb, eyes)
                }
                crop.recycle()
            }
    }

    private fun similarity(a: ByteArray, b: ByteArray): Float {
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s / (127f * 127f)
    }

    fun save() = cache.save()

    fun forget(photoIds: List<Long>) = photoIds.forEach { id ->
        cache.remove(id).let { count -> repeat(count) { thumbFile(id, it).delete() } }
    }

    private fun thumbFile(photoId: Long, index: Int) = File(thumbDir, "${photoId}_$index.jpg")

    /** Carré centré sur le visage, redressé selon l'inclinaison de la tête, en 112 × 112. */
    private fun alignedCrop(src: Bitmap, cx: Float, cy: Float, size: Float, roll: Float): Bitmap? {
        val side = (size * 1.15f).roundToInt().coerceAtLeast(32)
        val out = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
        val m = Matrix()
        m.postTranslate(-cx, -cy)
        m.postRotate(-roll)
        m.postScale(112f / side, 112f / side)
        m.postTranslate(56f, 56f)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun embed(face: Bitmap): ByteArray {
        val input = ByteBuffer.allocateDirect(112 * 112 * 3 * 4).order(ByteOrder.nativeOrder())
        val px = IntArray(112 * 112)
        face.getPixels(px, 0, 112, 0, 0, 112, 112)
        for (p in px) {
            input.putFloat((((p shr 16) and 0xFF) - 127.5f) / 128f)
            input.putFloat((((p shr 8) and 0xFF) - 127.5f) / 128f)
            input.putFloat(((p and 0xFF) - 127.5f) / 128f)
        }
        input.rewind()
        val output = Array(1) { FloatArray(512) }
        interpreter.run(input, output)
        val v = output[0]
        var n = 0f
        for (x in v) n += x * x
        val inv = if (n > 0) 1f / sqrt(n) else 0f
        return ByteArray(512) { (v[it] * inv * 127f).roundToInt().coerceIn(-127, 127).toByte() }
    }

    private companion object {
        const val MAX_FACES = 12
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWith(Result.failure(it)) }
}

/**
 * Empreintes des visages par photo, dans un fichier binaire : id, date de modif, nombre,
 * puis pour chaque visage 512 octets et l'état des yeux (0 ouverts, 1 fermés, 2 inconnu).
 */
private class FaceCache(private val file: File) {
    private val entries = HashMap<Long, Pair<Long, List<Pair<ByteArray, Boolean?>>>>()
    private var loaded = false
    private var dirty = false

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        runCatching {
            DataInputStream(file.inputStream().buffered()).use { inp ->
                while (inp.available() > 0) {
                    val id = inp.readLong()
                    val modified = inp.readLong()
                    val count = inp.readInt()
                    val list = List(count) {
                        val b = ByteArray(512).also { inp.readFully(it) }
                        val eyes = when (inp.readByte().toInt()) { 0 -> false; 1 -> true; else -> null }
                        b to eyes
                    }
                    entries[id] = modified to list
                }
            }
        }
    }

    @Synchronized
    fun get(id: Long, modified: Long): List<Pair<ByteArray, Boolean?>>? {
        ensureLoaded()
        val (m, list) = entries[id] ?: return null
        return list.takeIf { m == modified }
    }

    /** Oublie une photo et renvoie le nombre de visages qu'elle avait. */
    @Synchronized
    fun remove(id: Long): Int {
        ensureLoaded()
        val old = entries.remove(id) ?: return 0
        dirty = true
        return old.second.size
    }

    @Synchronized
    fun put(id: Long, modified: Long, list: List<Pair<ByteArray, Boolean?>>) {
        ensureLoaded()
        entries[id] = modified to list
        dirty = true
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        DataOutputStream(tmp.outputStream().buffered()).use { out ->
            entries.forEach { (id, pair) ->
                out.writeLong(id)
                out.writeLong(pair.first)
                out.writeInt(pair.second.size)
                pair.second.forEach { (emb, eyes) ->
                    out.write(emb)
                    out.writeByte(when (eyes) { false -> 0; true -> 1; null -> 2 })
                }
            }
        }
        tmp.renameTo(file)
        dirty = false
    }
}
