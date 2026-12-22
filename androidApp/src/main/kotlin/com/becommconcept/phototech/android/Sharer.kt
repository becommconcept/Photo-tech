package com.becommconcept.phototech.android

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ComponentName
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.becommconcept.phototech.domain.ShareTarget
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.becommconcept.phototech.domain.LocationNotRemoved
import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.coroutineContext

/** Prépare les fichiers à partager puis ouvre le menu de partage d'Android. */
class Sharer(private val context: Context) {
    private val dir get() = File(context.cacheDir, "share")

    private val prefs get() = context.getSharedPreferences("share_targets", Context.MODE_PRIVATE)

    /** Renvoie le nombre de vidéos parties en taille d'origine faute d'avoir pu être réduites. */
    suspend fun share(
        photos: List<Photo>, removeLocation: Boolean, reduced: Boolean, target: String?, onProgress: (Int, Float) -> Unit,
    ): Int {
        var notReduced = 0
        val uris = withContext(Dispatchers.IO) {
            dir.deleteRecursively()
            dir.mkdirs()
            photos.mapIndexed { i, p ->
                coroutineContext.ensureActive()
                onProgress(i, 0f)
                if (!p.isVideo) return@mapIndexed prepare(p, i, removeLocation, reduced)
                val reducible = reduced && !isLight(p)
                val small = if (reducible) reduceVideo(p, i, removeLocation) { onProgress(i, it) } else null
                if (reducible && small == null) notReduced++
                small ?: prepareVideo(p, i, removeLocation) { onProgress(i, it) }
            }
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
        if (target != null) {
            ComponentName.unflattenFromString(target)?.let { component ->
                record(component)
                intent.component = component
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                withContext(Dispatchers.Main) { context.startActivity(intent) }
                return notReduced
            }
        }
        // Le choix fait dans le menu système nous revient par ShareChosenReceiver, pour les raccourcis.
        val callback = PendingIntent.getBroadcast(
            context, 0, Intent(context, ShareChosenReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val chooser = Intent.createChooser(intent, "Partager avec", callback.intentSender)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        withContext(Dispatchers.Main) { context.startActivity(chooser) }
        return notReduced
    }

    /** Vidéo déjà aussi légère que sa version réduite, ou assez petite pour toutes les messageries. */
    private fun isLight(video: Photo) =
        video.sizeBytes <= maxOf(SMALL_VIDEO, video.durationMs / 1000 * CompressionLevel.STRONG.videoBitrate / 8)

    /** Version 720p, ou null si la vidéo n'a pas pu être réencodée ou si elle n'y gagne rien. */
    private suspend fun reduceVideo(video: Photo, index: Int, removeLocation: Boolean, onProgress: (Float) -> Unit): Uri? {
        val out = File(dir, "${index}_" + baseName(video) + ".mp4")
        val done = VideoCompressor(context).compress(video, CompressionLevel.STRONG, out, keepPlace = !removeLocation, onProgress)
        if (done && out.length() < video.sizeBytes) return fileUri(out)
        out.delete()
        return null
    }

    /** Vidéo en qualité d'origine ; si sa position doit être retirée, c'est une copie sans les étiquettes GPS qui part. */
    private suspend fun prepareVideo(video: Photo, index: Int, removeLocation: Boolean, onProgress: (Float) -> Unit): Uri {
        val source = Uri.parse(video.uri)
        val own = source.scheme == "file"
        val untouched = if (own) fileUri(File(source.path!!)) else source
        if (!removeLocation) return untouched

        // Sans l'autorisation de voir les positions, Android nous les cache : on ne peut pas savoir s'il y en a une.
        val original = if (own) source else runCatching { MediaStore.setRequireOriginal(source) }.getOrDefault(source)
        val found = runCatching {
            context.contentResolver.openFileDescriptor(original, "r")!!.use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use { Mp4Location.find(it) }
            }
        }.getOrNull()
        when (found) {
            Mp4Location.Found.NONE -> return untouched
            Mp4Location.Found.TRACK -> throw LocationNotRemoved(video.name)
            Mp4Location.Found.UNKNOWN_FORMAT -> {
                if (VideoFrames(context).location(source) == null) return untouched
                throw LocationNotRemoved(video.name)
            }
            Mp4Location.Found.TAGS, null -> Unit
        }
        val extension = video.name.substringAfterLast('.', "mp4")
        val out = File(dir, "${index}_" + baseName(video) + "." + extension)
        val watch = CopyWatch(coroutineContext.job, video.sizeBytes, onProgress)
        context.contentResolver.openInputStream(source)!!.use { input ->
            out.outputStream().use { watch.reading(input).copyTo(it, 256 * 1024) }
        }
        if (!Mp4Location.strip(out)) throw LocationNotRemoved(video.name)
        return fileUri(out)
    }

    private fun baseName(photo: Photo) = photo.name.substringBeforeLast('.').ifEmpty { if (photo.isVideo) "video" else "photo" }.take(60)

    /** Compte un partage vers cette application. */
    fun record(component: ComponentName) {
        val key = component.flattenToString()
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    /** Jusqu'à 5 raccourcis : les plus utilisés, complétés par les applications courantes installées. */
    fun targets(preferDrive: Boolean, video: Boolean): List<ShareTarget> {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_SEND).setType(if (video) "video/mp4" else "image/jpeg")
        val available = pm.queryIntentActivities(probe, 0).associateBy {
            ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString()
        }
        val used = prefs.all.entries
            .mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }
            .filter { it.first in available }
            .sortedByDescending { it.second }
            .map { it.first }
        val common = COMMON_PACKAGES.mapNotNull { pkg ->
            available.keys.firstOrNull { ComponentName.unflattenFromString(it)?.packageName == pkg }
        }
        var keys = (used + common).distinctBy { ComponentName.unflattenFromString(it)?.packageName }
        if (preferDrive) {
            val drive = available.keys.firstOrNull { ComponentName.unflattenFromString(it)?.packageName == DRIVE }
            if (drive != null) keys = listOf(drive) + keys.filter { it != drive }
        }
        return keys.take(5).mapNotNull { key ->
            val info = available[key] ?: return@mapNotNull null
            val icon = runCatching { info.loadIcon(pm).toImage(96) }.getOrNull()
            ShareTarget(key, info.loadLabel(pm).toString(), icon)
        }
    }

    private fun Drawable.toImage(size: Int): ImageBitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, size, size)
        draw(canvas)
        return bmp.asImageBitmap()
    }

    private fun prepare(photo: Photo, index: Int, removeLocation: Boolean, reduced: Boolean): Uri {
        val source = Uri.parse(photo.uri)
        if (!removeLocation && !reduced) {
            // Une photo filtrée non enregistrée est un fichier privé : il faut le prêter à l'autre appli.
            return if (source.scheme == "file") fileUri(File(source.path!!)) else source
        }

        val base = baseName(photo)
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
        private const val SMALL_VIDEO = 5L * 1024 * 1024
        const val DRIVE = "com.google.android.apps.docs"
        private val COMMON_PACKAGES = listOf(
            "com.whatsapp", "com.google.android.apps.messaging", DRIVE, "org.telegram.messenger",
            "com.facebook.orca", "com.instagram.android", "com.google.android.gm",
        )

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

/** Reçoit l'application choisie dans le menu de partage d'Android, pour proposer des raccourcis. */
class ShareChosenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        @Suppress("DEPRECATION")
        val component = intent.getParcelableExtra<ComponentName>(Intent.EXTRA_CHOSEN_COMPONENT) ?: return
        Sharer(context.applicationContext).record(component)
    }
}
