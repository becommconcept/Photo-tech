package com.becommconcept.phototech.android

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.ui.VideoSource
import kotlinx.coroutines.delay
import java.io.IOException

/** Lecteur vidéo de l'appli (Media3), pour la galerie et pour le coffre. */
@OptIn(UnstableApi::class)
@Composable
fun AndroidVideoPlayer(
    vault: AndroidVaultStore,
    source: VideoSource,
    playing: Boolean,
    controls: Boolean,
    onError: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val fail by rememberUpdatedState(onError)
    val player = remember(source) { createPlayer(context, vault, source, withSound = controls) }
    var ratio by remember(player) { mutableFloatStateOf(0f) }
    var running by remember(player) { mutableStateOf(false) }
    var ended by remember(player) { mutableStateOf(false) }
    var duration by remember(player) { mutableLongStateOf(0L) }

    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                running = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                ended = state == Player.STATE_ENDED
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0)
            }

            override fun onPlayerError(error: PlaybackException) = fail()
        })
        onDispose { player.release() }
    }
    LaunchedEffect(player, playing) { player.playWhenReady = playing }

    // Appel entrant, appli quittée : la lecture s'arrête. Au retour, seul le diaporama reprend de lui-même.
    val resume by rememberUpdatedState(playing && !controls)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
            if (event == Lifecycle.Event.ON_RESUME && resume) player.play()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Box(if (running) modifier.keepScreenOn() else modifier, contentAlignment = Alignment.Center) {
        // TextureView : l'image suit les animations de l'écran, et reste masquée dans les captures quand le coffre est ouvert.
        key(player) {
            AndroidView(
                factory = {
                    // Transparent : l'image fixe posée dessous reste visible jusqu'à la première image de la vidéo.
                    TextureView(it).apply { isOpaque = false }.also(player::setVideoTextureView)
                },
                modifier = if (ratio > 0f) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize(),
            )
        }
        if (controls) Controls(player, running, ended, duration)
    }
}

@Composable
private fun Controls(player: ExoPlayer, running: Boolean, ended: Boolean, duration: Long) {
    var visible by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    /** Position choisie au doigt, tant que le curseur est tenu. */
    var dragged by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            delay(200)
        }
    }
    LaunchedEffect(visible, running, dragged) {
        if (visible && running && dragged == null) {
            delay(3000)
            visible = false
        }
    }
    Box(
        Modifier.fillMaxSize().clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = if (visible) "Masquer les commandes" else "Afficher les commandes",
        ) { visible = !visible },
    ) {
        // En pause ou à la fin, les commandes restent affichées.
        if (!visible && running) return@Box
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f))
                .navigationBarsPadding().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    when {
                        running -> player.pause()
                        else -> {
                            if (ended) player.seekTo(0)
                            player.play()
                        }
                    }
                },
                modifier = Modifier.semantics { contentDescription = if (running) "Mettre en pause" else "Reprendre la lecture" },
            ) { PlayPauseIcon(running) }
            Text(Format.duration(dragged?.let { (it * duration).toLong() } ?: position), color = Color.White, style = MaterialTheme.typography.labelMedium)
            Slider(
                value = dragged ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { dragged = it },
                onValueChangeFinished = {
                    dragged?.let { d ->
                        position = (d * duration).toLong()
                        player.seekTo(position)
                    }
                    dragged = null
                },
                enabled = duration > 0,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    .semantics { contentDescription = "Position dans la vidéo" },
            )
            Text(Format.duration(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = {
                muted = !muted
                player.volume = if (muted) 0f else 1f
            }) { Text(if (muted) "Son coupé" else "Son", color = Color.White) }
        }
    }
}

@Composable
private fun PlayPauseIcon(running: Boolean) {
    if (running) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(2) { Box(Modifier.width(5.dp).height(18.dp).background(Color.White)) }
        }
    } else {
        Icon(
            painterResource(android.R.drawable.ic_media_play), contentDescription = null,
            tint = Color.White, modifier = Modifier.size(28.dp),
        )
    }
}

@OptIn(UnstableApi::class)
private fun createPlayer(context: Context, vault: AndroidVaultStore, source: VideoSource, withSound: Boolean): ExoPlayer {
    val player = ExoPlayer.Builder(context).build()
    if (withSound) {
        val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        // Met la musique d'une autre appli en pause, et s'arrête si le casque est débranché.
        player.setAudioAttributes(attributes, true)
        player.setHandleAudioBecomingNoisy(true)
    } else {
        // Diaporama : la piste son n'est même pas lue, pour ne pas couper la musique de l'utilisateur.
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
    }
    when (source) {
        is VideoSource.Gallery -> player.setMediaItem(MediaItem.fromUri(source.uri))
        is VideoSource.Vault -> player.setMediaSource(
            ProgressiveMediaSource.Factory { VaultDataSource(vault, source.id) }
                .createMediaSource(MediaItem.fromUri(Uri.fromParts("vault", source.id, null))),
        )
    }
    player.prepare()
    return player
}

/** Donne au lecteur le contenu d'une vidéo du coffre, déchiffré par blocs en mémoire : rien n'est écrit en clair. */
@OptIn(UnstableApi::class)
class VaultDataSource(private val vault: AndroidVaultStore, private val id: String) : BaseDataSource(false) {
    private var reader: VaultCrypto.RandomReader? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val r = guarded { vault.reader(id) } ?: throw IOException("coffre fermé")
        reader = r
        uri = dataSpec.uri
        position = dataSpec.position
        if (position > r.length) throw IOException("position hors du fichier")
        val left = r.length - position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) left else minOf(dataSpec.length, left)
        started = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val n = guarded { reader!!.read(position, buffer, offset, minOf(length.toLong(), remaining).toInt()) }
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        reader?.close()
        reader = null
        if (started) {
            started = false
            transferEnded()
        }
    }

    /** Le lecteur ne sait traiter que les erreurs de lecture, pas celles du déchiffrement. */
    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException(e)
    }
}
