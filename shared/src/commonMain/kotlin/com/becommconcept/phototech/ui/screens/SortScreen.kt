package com.becommconcept.phototech.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.becommconcept.phototech.ui.TagFilter
import com.becommconcept.phototech.ui.TagFilterBar
import com.becommconcept.phototech.ui.MediaFilter
import com.becommconcept.phototech.ui.MediaFilterChips
import com.becommconcept.phototech.ui.PlayableVideo
import com.becommconcept.phototech.ui.VideoSource
import com.becommconcept.phototech.ui.filterByMedia
import com.becommconcept.phototech.ui.filterByTag
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.EmptyState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SortScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val session by controller.sort.collectAsState()
    val settings by controller.settingsStore.settings.collectAsState()
    val tags by controller.tagStore.tags.collectAsState()
    var gallery by rememberSaveable { mutableStateOf(false) }
    var filter by remember { mutableStateOf<TagFilter>(TagFilter.All) }
    var media by rememberSaveable { mutableStateOf(MediaFilter.ALL) }
    val fullQueue = remember(state.photos, session, settings.reviewedIds) { controller.sortQueue(state, session) }
    val queue = remember(fullQueue, tags, filter, media) { fullQueue.filterByMedia(media).filterByTag(filter, tags) }
    val pending = session.pendingDelete

    Column(modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            listOf("Une par une", "Galerie").forEachIndexed { i, label ->
                SegmentedButton(
                    selected = gallery == (i == 1),
                    onClick = { gallery = i == 1 },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(label) }
            }
        }
        if (gallery) {
            Text(
                Format.media(fullQueue) + " à trier. Touchez pour sélectionner, appui long pour agrandir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            SelectableGrid(controller, fullQueue, Modifier.weight(1f), sortMode = true)
        } else {
            TagFilterBar(controller, filter, { filter = it }, leading = { MediaFilterChips(fullQueue, media) { media = it } })
            OneByOne(controller, state, session, queue, pending, Modifier.weight(1f))
        }
    }
}

@Composable
private fun OneByOne(
    controller: AppController,
    state: com.becommconcept.phototech.domain.LibraryState,
    session: com.becommconcept.phototech.domain.SortSession,
    queue: List<Photo>,
    pending: List<Photo>,
    modifier: Modifier,
) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Format.media(queue) + " à trier",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = controller::undoLastDecision, enabled = session.decisions.isNotEmpty()) {
                Text("Annuler")
            }
        }

        val current = queue.firstOrNull()
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            if (current == null) {
                EmptyState(
                    "Tout est trié",
                    if (state.loading) "Lecture de la galerie…" else "Revenez quand vous aurez pris de nouvelles photos.",
                )
            } else {
                SwipeCard(
                    photo = current,
                    onOpen = { controller.platform.openMedia(current) },
                    onKeep = { controller.decide(current, delete = false) },
                    onDelete = { controller.decide(current, delete = true) },
                )
            }
        }

        if (current != null) {
            Text(
                "Glissez à gauche pour supprimer, à droite pour garder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { controller.decide(current, delete = true) },
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Text("  Supprimer")
                }
                FilledTonalButton(
                    onClick = { controller.decide(current, delete = false) },
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                    Text("  Garder")
                }
            }
        }

        if (pending.isNotEmpty()) {
            Button(
                onClick = controller::commitSortDeletions,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text(
                    "Mettre " + Format.media(pending) + " à la corbeille (" +
                        Format.bytes(pending.sumOf { it.sizeBytes }) + ")",
                )
            }
        }
    }
}

@Composable
private fun SwipeCard(photo: Photo, onOpen: () -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    val offset = remember(photo.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = 300f
    var playing by remember(photo.id) { mutableStateOf(false) }
    val tint = when {
        offset.value < -threshold / 3 -> MaterialTheme.colorScheme.error
        offset.value > threshold / 3 -> MaterialTheme.colorScheme.primary
        else -> null
    }
    Box(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(offset.value.roundToInt(), 0) }
            .rotate(offset.value / 60f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(photo.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            when {
                                offset.value > threshold -> onKeep()
                                offset.value < -threshold -> onDelete()
                                else -> offset.animateTo(0f)
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                ) { change, drag ->
                    change.consume()
                    scope.launch { offset.snapTo(offset.value + drag) }
                }
            },
    ) {
        AsyncImage(
            model = photo.uri,
            contentDescription = photo.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        if (photo.isVideo) {
            PlayableVideo(VideoSource.Gallery(photo.uri), onFallback = onOpen, onPlaying = { playing = it })
        }
        // Pendant la lecture, les commandes du lecteur prennent la place de cette étiquette.
        if (!playing) Text(
            (if (photo.isVideo && photo.durationMs > 0) Format.duration(photo.durationMs) + " · " else "") +
                Format.date(photo.day, photo.month, photo.year) + " · " + Format.bytes(photo.sizeBytes),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        if (tint != null && abs(offset.value) > threshold / 3) {
            Text(
                if (offset.value < 0) "SUPPRIMER" else "GARDER",
                style = MaterialTheme.typography.titleLarge,
                color = tint,
                modifier = Modifier
                    .align(if (offset.value < 0) Alignment.TopEnd else Alignment.TopStart)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
