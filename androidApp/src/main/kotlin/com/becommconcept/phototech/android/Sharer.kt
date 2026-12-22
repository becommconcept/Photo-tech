package com.becommconcept.phototech.android

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.becommconcept.phototech.model.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Prépare les fichiers à partager puis ouvre le menu de partage d'Android. */
class Sharer(private val context: Context) {
    private val dir get() = File(context.cacheDir, "share")

    suspend fun share(photos: List<Photo>, removeLocation: Boolean, reduced: Boolean) {
        val uris = withContext(Dispatchers.IO) {
            dir.deleteRecursively()
            dir.mkdirs()
            photos.mapIndexed { i, p -> prepare(p, i, removeLocation, reduced) }
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = when {
            photos.all { it.mimeType == photos[0].mimeType } && photos[0].mimeType.isNotEmpty() && !reduced -> photos[0].mimeType
            photos.all { it.isVideo } -> "video/*"
            photos.any { it.isVideo } -> "*/*"
            else -> "image/*"
        }
        intent.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, "Partager avec")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        withContext(Dispatchers.Main) { context.startActivity(chooser) }
    }

    private fun prepare(photo: Photo, index: Int, removeLocation: Boolean, reduced: Boolean): Uri {
        val source = Uri.parse(photo.uri)
        // Les vidéos partent telles quelles (pas de ré-encodage sur le téléphone).
        if (photo.isVideo || (!removeLocation && !reduced)) return source

        val base = photo.name.substringBeforeLast('.').ifEmpty { "photo" }.take(60)
        if (reduced || photo.mimeType != "image/jpeg") {
            // Ré-encodage : le nouveau fichier ne contient aucune métadonnée (ni GPS ni appareil).
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source)) { d, info, _ ->
                val max = if (reduced) 2048 else Int.MAX_VALUE
                val w = info.size.width
                val h = info.size.height
                val scale = minOf(1.0, max.toDouble() / maxOf(w, h))
                if (scale < 1.0) d.setTargetSize((w * scale).toInt(), (h * scale).toInt())
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val out = File(dir, "${index}_$base.jpg")
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, if (reduced) 82 else 95, it) }
            bitmap.recycle()
            return fileUri(out)
        }
        // JPEG en qualité originale : copie à l'identique puis effacement des balises GPS.
        val out = File(dir, "${index}_$base.jpg")
        context.contentResolver.openInputStream(source)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
        val exif = ExifInterface(out)
        GPS_TAGS.forEach { exif.setAttribute(it, null) }
        exif.saveAttributes()
        return fileUri(out)
    }

    private fun fileUri(file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".share", file)

    companion object {
        private val GPS_TAGS = listOf(
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION,
            ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
            ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
            ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
            ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
            ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF,
            ExifInterface.TAG_GPS_VERSION_ID, ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
        )
    }
}
