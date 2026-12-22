package com.becommconcept.phototech.android

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4LocationData
import androidx.media3.container.Mp4OrientationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoFilter
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs

/** Réencode une vidéo sur le téléphone : version allégée, ou avec un filtre. */
@OptIn(UnstableApi::class)
class VideoCompressor(private val context: Context) {

    /**
     * Version allégée. Renvoie true si [target] contient une vidéo complète et lisible.
     * [keepPlace] à faux : la position GPS et les autres étiquettes ne sont pas recopiées.
     */
    suspend fun compress(
        video: Photo, level: CompressionLevel, target: File, keepPlace: Boolean = true, onProgress: (Float) -> Unit = {},
    ): Boolean {
        val small = minOf(video.width, video.height) <= level.videoHeight
        // Limite le petit côté, pour traiter de la même façon les vidéos horizontales et verticales.
        val effects = if (small) emptyList() else listOf(Presentation.createForShortSide(level.videoHeight))
        return export(video, level.videoBitrate, effects, Composition.HDR_MODE_KEEP_HDR, target, keepPlace, onProgress) &&
            isComplete(video, target)
    }

    /** Copie filtrée, dans la définition d'origine. Une vidéo HDR est ramenée aux couleurs standard. */
    suspend fun filter(video: Photo, filter: PhotoFilter, intensity: Float, target: File, onProgress: (Float) -> Unit): Boolean {
        // Un peu plus que le débit d'origine : l'original est souvent dans un format plus efficace (HEVC).
        val source = if (video.durationMs > 0) video.sizeBytes * 8000 / video.durationMs else 0
        val bitrate = (source * 13 / 10).coerceIn(4_000_000, 50_000_000).toInt()
        return export(
            video, bitrate, listOf(FilterEffect(filter, intensity)),
            Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL, target, keepPlace = true, onProgress,
        ) && isComplete(video, target)
    }

    private suspend fun export(
        video: Photo, bitrate: Int, effects: List<Effect>, hdrMode: Int, target: File, keepPlace: Boolean, onProgress: (Float) -> Unit,
    ): Boolean {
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
                                VideoEncoderSettings.Builder().setBitrate(bitrate).build(),
                            )
                            .build()
                        val built = Transformer.Builder(context)
                            .setLooper(thread.looper)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .setEncoderFactory(encoders)
                            .setMuxerFactory(InAppMp4Muxer.Factory { entries -> describe(video, entries, keepPlace) })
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
                        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(video.uri)))
                            .setEffects(Effects(emptyList(), effects))
                            .build()
                        built.start(
                            Composition.Builder(EditedMediaItemSequence.Builder(item).build()).setHdrMode(hdrMode).build(),
                            target.path,
                        )
                        val holder = ProgressHolder()
                        fun watch() {
                            if (!cont.isActive) return
                            if (built.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                            handler.postDelayed(::watch, 500)
                        }
                        watch()
                    }.onFailure { if (cont.isActive) cont.resume(false) }
                }
                cont.invokeOnCancellation { handler.post { runCatching { transformer?.cancel() } } }
            }
        } finally {
            thread.quitSafely()
        }
    }

    private fun describe(video: Photo, entries: MutableSet<Metadata.Entry>, keepPlace: Boolean) {
        if (!keepPlace) entries.removeAll { it !is Mp4OrientationData }
        keepDate(video, entries)
        if (keepPlace && entries.none { it is Mp4LocationData }) location(video)?.let { entries += it }
    }

    /** Sans cela, la nouvelle vidéo serait datée d'aujourd'hui. */
    private fun keepDate(video: Photo, entries: MutableSet<Metadata.Entry>) {
        if (video.dateTakenMillis > 0) {
            val seconds = Mp4TimestampData.unixTimeToMp4TimeSeconds(video.dateTakenMillis)
            entries.removeAll { it is Mp4TimestampData }
            entries += Mp4TimestampData(seconds, seconds)
        }
    }

    private fun location(video: Photo): Mp4LocationData? =
        VideoFrames(context).location(Uri.parse(video.uri))?.let { Mp4LocationData(it.lat.toFloat(), it.lon.toFloat()) }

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
