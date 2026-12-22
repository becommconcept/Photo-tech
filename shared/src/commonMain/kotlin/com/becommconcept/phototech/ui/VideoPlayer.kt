package com.becommconcept.phototech.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.Format

/** Vidéo à lire : un fichier de la galerie, ou un élément du coffre ouvert. */
sealed interface VideoSource {
    data class Gallery(val uri: String) : VideoSource
    /** Déchiffrée au fil de la lecture : rien n'est écrit en clair sur le téléphone. */
    data class Vault(val id: String) : VideoSource
}

/**
 * Lecteur vidéo, fourni par chaque plateforme (Media3 sur Android).
 * [playing] lance ou suspend la lecture. Avec [controls], l'utilisateur dispose des boutons et du son ;
 * sans, la vidéo est muette (diaporama). [onError] est appelé si le format n'est pas lisible.
 */
typealias VideoPlayerContent = @Composable (
    source: VideoSource,
    playing: Boolean,
    controls: Boolean,
    onError: () -> Unit,
    modifier: Modifier,
) -> Unit

val LocalVideoPlayer = staticCompositionLocalOf<VideoPlayerContent?> { null }

/**
 * Bouton de lecture, puis lecteur une fois touché. À placer par-dessus l'image fixe de la vidéo.
 * [active] à faux arrête la lecture (page quittée). [onFallback] ouvre la vidéo autrement si le lecteur
 * intégré n'y arrive pas ; null quand il n'y a pas d'autre moyen.
 */
@Composable
fun PlayableVideo(
    source: VideoSource,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    onFallback: (() -> Unit)? = null,
    onPlaying: (Boolean) -> Unit = {},
) {
    val player = LocalVideoPlayer.current
    var started by remember(source) { mutableStateOf(false) }
    var failed by remember(source) { mutableStateOf(false) }
    val notify by rememberUpdatedState(onPlaying)
    LaunchedEffect(active) {
        if (!active && started) {
            started = false
            notify(false)
        }
    }
    DisposableEffect(source) { onDispose { if (started) notify(false) } }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            started && player != null -> player(
                source, true, true,
                {
                    started = false
                    failed = true
                    onPlaying(false)
                },
                Modifier.fillMaxSize(),
            )
            failed && onFallback == null -> Text(
                "Cette vidéo ne peut pas être lue ici.",
                color = Color.White,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(12.dp),
            )
            else -> FilledIconButton(
                onClick = {
                    if (player == null || failed) onFallback?.invoke()
                    else {
                        started = true
                        onPlaying(true)
                    }
                },
                modifier = Modifier.size(72.dp),
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = if (failed) "Ouvrir la vidéo dans une autre application" else "Lire la vidéo",
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        if (failed && onFallback != null) {
            Text(
                "Format non pris en charge ici : touchez pour ouvrir dans une autre application.",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(8.dp),
            )
        }
    }
}

/** Repère posé sur la vignette d'une vidéo, avec sa durée. */
@Composable
fun VideoBadge(durationMs: Long, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = "Vidéo", tint = Color.White, modifier = Modifier.size(14.dp))
        if (durationMs > 0) {
            Text(Format.duration(durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}
