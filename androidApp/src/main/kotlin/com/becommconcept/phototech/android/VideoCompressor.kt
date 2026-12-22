package com.becommconcept.phototech.android

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4LocationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Photo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs

/** Réencode une vidéo sur le téléphone, avec un débit et une définition plus faibles. */
@OptIn(UnstableApi::class)
class VideoCompressor(private val context: Context) {

    /** Renvoie true si [target] contient une vidéo complète et lisible. */
    suspend fun compress(video: Photo, level: CompressionLevel, target: File): Boolean =
        export(video, level, target) && isComplete(video, target)

    private suspend fun export(video: Photo, level: CompressionLevel, target: File): Boolean {
        // Transformer doit être utilisé depuis un seul fil d'exécution, doté d'une boucle de messages.
        val thread = HandlerThread("compression-video").apply { start() }
        val handler = Handler(thread.looper)
        try {
            return suspendCancellableCoroutine { cont ->
                var transformer: Transformer? = null
                handler.post {
                    runCatching {
                        val encoders = DefaultEncoderFactory.Builder(context)
                            .setRequestedVideoEncoderSettings(
                                VideoEncoderSettings.Builder().setBitrate(level.videoBitrate).build(),
                            )
                            .build()
                        val built = Transformer.Builder(context)
                            .setLooper(thread.looper)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .setEncoderFactory(encoders)
                            .setMuxerFactory(InAppMp4Muxer.Factory { entries -> keepDateAndPlace(video, entries) })
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    if (cont.isActive) cont.resume(true)
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException,
                                ) {
                                    if (cont.isActive) cont.resume(false)
                                }
                            })
                            .build()
                        transformer = built
                        val small = minOf(video.width, video.height) <= level.videoHeight
                        // Limite le petit côté, pour traiter de la même façon les vidéos horizontales et verticales.
                        val effects = if (small) emptyList() else listOf(Presentation.createForShortSide(level.videoHeight))
                        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(video.uri)))
                            .setEffects(Effects(emptyList(), effects))
                            .build()
                        built.start(item, target.path)
                    }.onFailure { if (cont.isActive) cont.resume(false) }
                }
                cont.invokeOnCancellation { handler.post { runCatching { transformer?.cancel() } } }
            }
        } finally {
            thread.quitSafely()
        }
    }

    /** Sans cela, la vidéo allégée serait datée d'aujourd'hui et perdrait son lieu. */
    private fun keepDateAndPlace(video: Photo, entries: MutableSet<Metadata.Entry>) {
        if (video.dateTakenMillis > 0) {
            val seconds = Mp4TimestampData.unixTimeToMp4TimeSeconds(video.dateTakenMillis)
            entries.removeAll { it is Mp4TimestampData }
            entries += Mp4TimestampData(seconds, seconds)
        }
        if (entries.none { it is Mp4LocationData }) location(video)?.let { entries += it }
    }

    /** Position au format ISO 6709, par exemple « +48.8584+002.2945/ ». */
    private fun location(video: Photo): Mp4LocationData? = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            context.contentResolver.openFileDescriptor(MediaStore.setRequireOriginal(Uri.parse(video.uri)), "r")!!
                .use { reader.setDataSource(it.fileDescriptor) }
            val text = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) ?: return null
            val (lat, lon) = Regex("([+-][0-9.]+)([+-][0-9.]+)").find(text)!!.destructured
            Mp4LocationData(lat.toFloat(), lon.toFloat())
        } finally {
            reader.release()
        }
    }.getOrNull()

    /** Une vidéo tronquée ne doit jamais remplacer l'original : la durée doit être la même, à une seconde près. */
    private fun isComplete(video: Photo, file: File): Boolean = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val hasVideo = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            hasVideo && abs(duration - video.durationMs) <= 1000
        } finally {
            reader.release()
        }
    }.getOrDefault(false)
}
