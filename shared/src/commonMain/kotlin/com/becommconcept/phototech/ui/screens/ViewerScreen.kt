package com.becommconcept.phototech.ui.screens

import com.becommconcept.phototech.ui.MoreMenu
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.ui.AlbumPickerDialog
import com.becommconcept.phototech.ui.DetailsSheet
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PlayableVideo
import com.becommconcept.phototech.ui.ShareSheet
import com.becommconcept.phototech.ui.TagDialog
import com.becommconcept.phototech.ui.VideoSource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ViewerScreen(controller: AppController, photoIds: List<Long>, startIndex: Int) {
    val state by controller.state.collectAsState()
    val photos = remember(state.photos, photoIds) { photoIds.mapNotNull { state.byId[it] } }
    if (photos.isEmpty()) {
        EmptyState("Photo introuvable", "Elle a peut-être été supprimée.")
        return
    }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, photos.lastIndex)) { photos.size }
    var confirm by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var informing by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf(false) }
    /** Vidéo en cours de lecture : ses commandes prennent la place des tags. */
    var playing by remember { mutableStateOf<Long?>(null) }
    val tags by controller.tagStore.tags.collectAsState()
    val current = photos[pager.currentPage.coerceIn(0, photos.lastIndex)]

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { photos[it].id }) { page ->
            val item = photos[page]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                if (item.isVideo) {
                    PlayableVideo(
                        VideoSource.Gallery(item.uri),
                        active = pager.settledPage == page,
                        onFallback = { controller.platform.openMedia(item) },
                        onPlaying = { on -> playing = if (on) item.id else null },
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.4f)).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller.navigator.back() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { tagging = true }) { Text("+ Tag", color = Color.White) }
                IconButton(onClick = { informing = true }) {
                    Icon(Icons.Filled.Info, contentDescription = "Informations", tint = Color.White)
                }
                IconButton(onClick = { sharing = true }) {
                    Icon(Icons.Filled.Share, contentDescription = "Partager", tint = Color.White)
                }
                IconButton(onClick = { confirm = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Mettre à la corbeille", tint = Color.White)
                }
                MoreMenu(controller, listOf(current), tint = Color.White, onAlbum = { filing = true })
            }
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Voir les informations") { informing = true }) {
                Text(
                    Format.date(current.day, current.month, current.year),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Text(
                    (if (current.isVideo && current.durationMs > 0) Format.duration(current.durationMs) + " · " else "") +
                        "${current.width} × ${current.height} · " + Format.bytes(current.sizeBytes) + " · " + current.folderName,
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                )
            }
        }
        val currentTags = tags[current.id].orEmpty().sorted()
        if (currentTags.isNotEmpty() && playing != current.id) {
            FlowRow(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().safeDrawingPadding()
                    .background(Color.Black.copy(alpha = 0.4f)).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                currentTags.forEach { tag ->
                    InputChip(
                        selected = false,
                        onClick = { controller.removeTag(listOf(current), tag) },
                        label = { Text(tag, color = Color.White) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = "Retirer le tag $tag", tint = Color.White)
                        },
                    )
                }
            }
        }
    }
    if (filing) AlbumPickerDialog(controller, listOf(current), onDismiss = { filing = false })
    if (informing) DetailsSheet(controller, current, onDismiss = { informing = false })
    if (sharing) ShareSheet(controller, listOf(current), onDismiss = { sharing = false })
    if (tagging) {
        TagDialog(
            photoCount = 1,
            existing = controller.allTags(tags, state.photos).map { it.first }
                .filter { it !in tags[current.id].orEmpty() },
            onDismiss = { tagging = false },
            onConfirm = { tag ->
                controller.addTag(listOf(current), tag)
                tagging = false
            },
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Mettre à la corbeille ?") },
            text = { Text("Vous pourrez la restaurer pendant 30 jours depuis la corbeille.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    controller.trash(listOf(current))
                }) { Text("Confirmer") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annuler") } },
        )
    }
}
