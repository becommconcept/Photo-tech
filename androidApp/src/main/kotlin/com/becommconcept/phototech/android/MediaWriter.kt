package com.becommconcept.phototech.android

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Ajoute des photos et des vidéos à la galerie. */
class MediaWriter(private val context: Context) {
    private val resolver get() = context.contentResolver
    private val images: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val videos: Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** Crée une photo ou une vidéo dans [folder] et renvoie son identifiant ; ne laisse rien derrière en cas d'échec. */
    fun insert(name: String, mimeType: String, folder: String, dateTakenMillis: Long, write: (OutputStream) -> Unit): Long? {
        val video = mimeType.startsWith("video/")
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, allowedFolder(folder, video))
            put(MediaStore.Images.Media.DATE_TAKEN, dateTakenMillis)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(if (video) videos else images, values) }.getOrNull() ?: return null
        return try {
            (resolver.openOutputStream(uri, "w") ?: error("écriture impossible")).use(write)
            keepDate(uri, dateTakenMillis)
            val published = resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            check(published > 0) { "publication impossible" }
            ContentUris.parseId(uri)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    /** Sans date dans ses métadonnées, une photo est classée à la date du fichier : on garde celle d'origine. */
    private fun keepDate(uri: Uri, millis: Long) {
        if (millis <= 0) return
        runCatching {
            @Suppress("DEPRECATION")
            resolver.query(uri, arrayOf(MediaStore.Images.Media.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { File(it).setLastModified(millis) }
            }
        }
    }

    fun delete(photoIds: List<Long>) = photoIds.forEach { id ->
        // Un identifiant ne désigne qu'un seul fichier : l'une des deux demandes ne trouve rien.
        runCatching { resolver.delete(ContentUris.withAppendedId(images, id), null, null) }
        runCatching { resolver.delete(ContentUris.withAppendedId(videos, id), null, null) }
    }

    /** Ouvre le fichier d'origine avec sa position GPS si l'autorisation a été donnée. */
    fun openOriginal(uri: Uri): InputStream? =
        runCatching { resolver.openInputStream(MediaStore.setRequireOriginal(uri)) }.getOrNull()
            ?: resolver.openInputStream(uri)

    /** Recopie date, lieu et réglages de prise de vue. L'orientation est déjà appliquée aux pixels. */
    fun copyMetadata(source: Uri, target: File) {
        runCatching {
            val from = openOriginal(source)?.use { ExifInterface(it) } ?: return
            val to = ExifInterface(target)
            TAGS.forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
            to.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            to.saveAttributes()
        }
    }

    companion object {
        /** Android n'accepte de nouveaux fichiers que dans DCIM, Pictures et, pour les vidéos, Movies. */
        fun allowedFolder(folder: String, video: Boolean = false): String {
            val root = folder.substringBefore('/')
            return when {
                root == "DCIM" || root == "Pictures" || (video && root == "Movies") -> folder
                video -> "Movies/Photo-tech/"
                else -> "Pictures/Photo-tech/"
            }
        }

        private val TAGS = listOf(
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT,
            ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_APERTURE_VALUE, ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_SHUTTER_SPEED_VALUE, ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_EXPOSURE_PROGRAM,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_FLASH, ExifInterface.TAG_METERING_MODE, ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_SCENE_CAPTURE_TYPE,
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        )
    }
}
