package com.becommconcept.phototech.android

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.becommconcept.phototech.model.GeoPoint
import java.io.File
import java.io.FileNotFoundException

/** Prélève des images et la position GPS dans une vidéo. */
class VideoFrames(private val context: Context) {

    /**
     * Images prises aux [positions] (de 0 à 1) de la vidéo, réduites à [maxSide] pixels.
     * [precise] : image exacte, plus lente à obtenir ; sinon l'image clé la plus proche.
     * Les images illisibles sont omises.
     */
    fun at(uri: Uri, positions: List<Float>, maxSide: Int, precise: Boolean = false): List<Bitmap> =
        withRetriever(uri) { r ->
            val millis = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val option = if (precise) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            positions.mapNotNull { p ->
                runCatching { r.getScaledFrameAtTime((millis * 1000 * p).toLong(), option, maxSide, maxSide) }.getOrNull()
                    ?.let(::readable)
            }
        }.orEmpty()

    fun first(uri: Uri, maxSide: Int): Bitmap? = at(uri, listOf(0f), maxSide).firstOrNull()

    /** Position GPS enregistrée dans la vidéo, ou null. Demande ACCESS_MEDIA_LOCATION. */
    fun location(uri: Uri): GeoPoint? = withRetriever(uri) { r ->
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let(::parseLocation)
    }

    /** L'analyse lit les pixels un à un, ce que les images en mémoire graphique interdisent. */
    private fun readable(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false).also { b.recycle() }

    private fun <T> withRetriever(uri: Uri, block: (MediaMetadataRetriever) -> T?): T? = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            openOriginal(context, uri).use { reader.setDataSource(it.fileDescriptor) }
            block(reader)
        } finally {
            reader.release()
        }
    }.getOrNull()

    companion object {
        /** Ouvre un fichier de la galerie avec sa position GPS si l'autorisation a été donnée, ou un fichier de l'appli. */
        fun openOriginal(context: Context, uri: Uri): ParcelFileDescriptor {
            if (uri.scheme == "file") return ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
            val resolver = context.contentResolver
            return runCatching { resolver.openFileDescriptor(MediaStore.setRequireOriginal(uri), "r") }.getOrNull()
                ?: resolver.openFileDescriptor(uri, "r")
                ?: throw FileNotFoundException(uri.toString())
        }

        /** Position au format ISO 6709, par exemple « +48.8584+002.2945/ » ; (0, 0) signifie « inconnue ». */
        fun parseLocation(text: String): GeoPoint? {
            val (lat, lon) = Regex("([+-][0-9.]+)([+-][0-9.]+)").find(text)?.destructured ?: return null
            val point = GeoPoint(lat.toDoubleOrNull() ?: return null, lon.toDoubleOrNull() ?: return null)
            return point.takeIf { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && (it.lat != 0.0 || it.lon != 0.0) }
        }
    }
}
