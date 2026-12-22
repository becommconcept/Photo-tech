package com.becommconcept.phototech.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.container.Mp4TimestampData
import androidx.media3.inspector.MetadataRetriever
import com.becommconcept.phototech.model.GeoPoint
import com.becommconcept.phototech.model.LocalMoment
import com.becommconcept.phototech.model.MediaDetails
import com.becommconcept.phototech.model.Photo
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Lit les métadonnées détaillées d'une photo (EXIF) ou d'une vidéo, à la demande et sans rien mémoriser. */
class DetailsReader(private val context: Context) {
    private val videoFrames = VideoFrames(context)

    fun read(photo: Photo, uri: Uri): MediaDetails {
        // Un fichier illisible garde au moins ce que la galerie sait de lui.
        val found = runCatching { if (photo.isVideo) video(uri) else image(uri) }.getOrDefault(MediaDetails())
        return found.copy(
            galleryDate = photo.dateTakenMillis.takeIf { it > 0 }?.let(::localMoment),
            locationAllowed = context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    private fun image(uri: Uri): MediaDetails {
        val exif = (MediaWriter(context).openOriginal(uri) ?: error("illisible")).use { ExifInterface(it) }
        fun text(tag: String) = exif.getAttribute(tag)?.trim { it <= ' ' }?.ifEmpty { null }
        fun number(tag: String) = exif.getAttributeDouble(tag, 0.0).takeIf { it > 0 && it.isFinite() }
        fun integer(tag: String) = exif.getAttributeInt(tag, 0).takeIf { it > 0 }
        return MediaDetails(
            takenAt = text(ExifInterface.TAG_DATETIME_ORIGINAL)?.let(::parseExifDate),
            location = exif.latLong?.let { (lat, lon) -> GeoPoint(lat, lon) }?.takeIf { it.lat != 0.0 || it.lon != 0.0 },
            make = text(ExifInterface.TAG_MAKE),
            model = text(ExifInterface.TAG_MODEL),
            lens = text(ExifInterface.TAG_LENS_MODEL),
            aperture = number(ExifInterface.TAG_F_NUMBER),
            exposureSeconds = number(ExifInterface.TAG_EXPOSURE_TIME),
            iso = integer(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
            focalMm = number(ExifInterface.TAG_FOCAL_LENGTH),
            focal35Mm = integer(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM),
            // Le premier bit indique si le flash s'est déclenché.
            flashFired = exif.getAttributeInt(ExifInterface.TAG_FLASH, -1).takeIf { it >= 0 }?.let { it and 1 == 1 },
        )
    }

    @OptIn(UnstableApi::class)
    private fun video(uri: Uri): MediaDetails {
        val location = videoFrames.location(uri)
        val formats = runCatching { formats(uri) }.getOrDefault(emptyList())
        val image = formats.firstOrNull { it.sampleMimeType?.startsWith("video/") == true }
        val sound = formats.firstOrNull { it.sampleMimeType?.startsWith("audio/") == true }
        val entries = formats.mapNotNull { it.metadata }.flatMap { m -> (0 until m.length()).map(m::get) }
        fun tag(vararg keys: String) = entries.filterIsInstance<MdtaMetadataEntry>()
            .firstOrNull { it.key in keys && it.typeIndicator == MdtaMetadataEntry.TYPE_INDICATOR_STRING }
            ?.value?.decodeToString()?.trim { it <= ' ' }?.ifEmpty { null }
        val created = entries.filterIsInstance<Mp4TimestampData>().firstOrNull()?.creationTimestampSeconds
            // Beaucoup d'applications laissent cette date à zéro, c'est-à-dire en 1904.
            ?.minus(SECONDS_1904_TO_1970)?.takeIf { it > 0 }
        return MediaDetails(
            // Les iPhone inscrivent aussi l'heure lue sur place.
            takenAt = tag("com.apple.quicktime.creationdate")?.let(::parseExifDate) ?: created?.let { localMoment(it * 1000) },
            location = location,
            make = tag("com.apple.quicktime.make", "com.android.manufacturer"),
            model = tag("com.apple.quicktime.model", "com.android.model"),
            videoCodec = image?.sampleMimeType,
            hdr = image?.colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_HLG || it == C.COLOR_TRANSFER_ST2084 },
            framesPerSecond = image?.frameRate?.takeIf { it > 0 }?.toDouble(),
            audioCodec = sound?.sampleMimeType,
            audioChannels = sound?.channelCount?.takeIf { it > 0 },
        )
    }

    @OptIn(UnstableApi::class)
    private fun formats(uri: Uri): List<Format> =
        MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use { reader ->
            val groups = reader.retrieveTrackGroups().get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            (0 until groups.length).map { groups[it].getFormat(0) }
        }

    companion object {
        private const val TIMEOUT_SECONDS = 15L
        /** Les fichiers MP4 comptent les secondes depuis 1904. */
        private const val SECONDS_1904_TO_1970 = 2_082_844_800L

        private fun localMoment(millis: Long): LocalMoment = Calendar.getInstance().run {
            timeInMillis = millis
            LocalMoment(
                get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH),
                get(Calendar.HOUR_OF_DAY), get(Calendar.MINUTE),
            )
        }

        /** « 2025:06:01 14:32:10 » (photo) ou « 2025-06-01T14:32:10+0200 » (iPhone) : l'heure affichée sur place, à garder telle quelle. */
        fun parseExifDate(text: String): LocalMoment? {
            val parts = Regex("(\\d{4})[:-](\\d{2})[:-](\\d{2})[ T](\\d{2}):(\\d{2})").find(text) ?: return null
            val (year, month, day, hour, minute) = parts.destructured.toList().map(String::toInt)
            return LocalMoment(year, month, day, hour, minute)
                .takeIf { year > 0 && month in 1..12 && day in 1..31 && hour < 24 && minute < 60 }
        }
    }
}
