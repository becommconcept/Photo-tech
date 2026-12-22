package com.becommconcept.phototech.ui.screens

import com.becommconcept.phototech.ui.MoreMenu
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import com.becommconcept.phototech.ui.NameDialog
import com.becommconcept.phototech.ui.PhotoThumb
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.AlbumPickerDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PhotoGrid
import com.becommconcept.phototech.ui.ShareSheet
import com.becommconcept.phototech.ui.TagDialog
import com.becommconcept.phototech.ui.TagFilter
import com.becommconcept.phototech.ui.TagFilterBar
import com.becommconcept.phototech.ui.filterByTag
import com.becommconcept.phototech.ui.MediaFilter
import com.becommconcept.phototech.ui.MediaFilterChips
import com.becommconcept.phototech.ui.filterByMedia

/**
 * Grille de photos avec filtre par tag et sélection multiple.
 * Un appui ouvre la photo ; un appui long démarre la sélection (puis chaque appui coche ou décoche).
 * Une fois des photos cochées, un appui long sur l'une d'elles puis un glissement les dépose dans un album.
 * [sortMode] : grille du tri rapide en mode Galerie (sélection directe, bouton « Garder »).
 */
@Composable
fun SelectableGrid(
    controller: AppController,
    photos: List<Photo>,
    modifier: Modifier,
    albumName: String? = null,
    sortMode: Boolean = false,
) {
    val tags by controller.tagStore.tags.collectAsState()
    var filter by remember { mutableStateOf<TagFilter>(TagFilter.All) }
    var media by remember { mutableStateOf(MediaFilter.ALL) }
    val shown = remember(photos, tags, filter, media) { photos.filterByMedia(media).filterByTag(filter, tags) }
    var selected by remember(photos) { mutableStateOf(emptySet<Long>()) }
    var tagging by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf(false) }
    val selection = shown.filter { it.id in selected }
    val albums by controller.albumStore.albums.collectAsState()
    val drag = remember { DragState() }
    var newAlbumFor by remember { mutableStateOf<List<Photo>?>(null) }
    val canDrag = albumName == null && selected.isNotEmpty()

    Box(modifier.fillMaxSize().onGloballyPositioned { drag.container = it }) {
    Column(Modifier.fillMaxSize()) {
        TagFilterBar(
            controller, filter, { filter = it; selected = emptySet() }, Modifier.padding(vertical = 4.dp),
            leading = { MediaFilterChips(photos, media) { media = it; selected = emptySet() } },
        ) {
            if (shown.isNotEmpty() && (sortMode || selected.isNotEmpty())) {
                TextButton(onClick = {
                    selected = if (selection.size == shown.size) emptySet() else shown.map { it.id }.toSet()
                }) { Text(if (selection.size == shown.size) "Tout désélectionner" else "Tout sélectionner") }
            }
        }
        if (shown.isEmpty()) {
            EmptyState(
                "Rien à afficher",
                if (filter == TagFilter.All && media == MediaFilter.ALL) "Il n'y a rien ici pour l'instant." else "Rien ne correspond à ce filtre.",
                Modifier.weight(1f),
            )
        } else {
            PhotoGrid(
                shown,
                modifier = Modifier.weight(1f),
                selected = selected,
                longClickFor = if (canDrag) { p -> if (p.id in selected) null else ({ selected = selected + p.id }) } else null,
                itemModifier = if (canDrag) { p ->
                    if (p.id !in selected) Modifier else {
                        var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                        Modifier
                            .onGloballyPositioned { coords = it }
                            .pointerInput(p.id, selected) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { o -> drag.start(selection, coords?.localToRoot(o)) },
                                    onDragEnd = {
                                        drag.drop()?.let { (target, photos) ->
                                            if (target == null) newAlbumFor = photos
                                            else controller.addToAlbum(target, photos)
                                            selected = emptySet()
                                        }
                                    },
                                    onDragCancel = { drag.cancel() },
                                ) { change, amount ->
                                    change.consume()
                                    drag.move(amount)
                                }
                            }
                    }
                } else null,
                onClick = { i, p ->
                    if (sortMode || selected.isNotEmpty()) {
                        selected = if (p.id in selected) selected - p.id else selected + p.id
                    } else {
                        controller.navigator.push(Screen.Viewer(shown.map { it.id }, i))
                    }
                },
                onLongClick = { p ->
                    if (sortMode) controller.navigator.push(Screen.Viewer(shown.map { it.id }, shown.indexOf(p)))
                    else selected = if (p.id in selected) selected - p.id else selected + p.id
                },
            )
        }
        if (canDrag && drag.photos == null) {
            Text(
                "Astuce : appui long sur une photo cochée puis glissez-la vers un album.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        if (selection.isNotEmpty()) {
            DeleteBar(
                controller,
                selection,
                onDone = { selected = emptySet() },
                extra = {
                    if (sortMode) {
                        TextButton(onClick = {
                            controller.keepAll(selection)
                            selected = emptySet()
                        }) { Text("Garder") }
                    } else {
                        IconButton(onClick = { sharing = true }) {
                            Icon(Icons.Filled.Share, contentDescription = "Partager")
                        }
                    }
                    TextButton(onClick = { tagging = true }) { Text("Tag") }
                    if (albumName == null) {
                        if (sortMode) TextButton(onClick = { filing = true }) { Text("Album") }
                    } else {
                        TextButton(onClick = {
                            controller.removeFromAlbum(albumName, selection)
                            selected = emptySet()
                        }) { Text("Retirer") }
                    }
                    if (!sortMode) {
                        MoreMenu(controller, selection, onAlbum = if (albumName == null) ({ filing = true }) else null)
                    }
                },
            )
        }
    }
    DragOverlay(drag, albums.keys.sorted())
    }
    newAlbumFor?.let { photos ->
        NameDialog(
            title = "Nouvel album",
            confirmLabel = "Créer et ranger",
            onDismiss = { newAlbumFor = null },
            onConfirm = { raw ->
                newAlbumFor = null
                controller.createAlbum(raw)?.let { controller.addToAlbum(it, photos) }
            },
        )
    }
    if (filing) {
        AlbumPickerDialog(controller, selection, onDismiss = {
            filing = false
            if (sortMode) controller.keepAll(selection)
            selected = emptySet()
        })
    }
    if (sharing) {
        ShareSheet(controller, selection, onDismiss = { sharing = false })
    }
    if (tagging) {
        val state by controller.state.collectAsState()
        TagDialog(
            photoCount = selection.size,
            existing = controller.allTags(tags, state.photos).map { it.first },
            onDismiss = { tagging = false },
            onConfirm = { tag ->
                controller.addTag(selection, tag)
                if (sortMode) controller.keepAll(selection)
                tagging = false
                selected = emptySet()
            },
        )
    }
}


/** État d'un glisser-déposer de photos vers un album (positions dans le repère de la fenêtre). */
private class DragState {
    var container: LayoutCoordinates? = null
    var photos by mutableStateOf<List<Photo>?>(null)
    var position by mutableStateOf(Offset.Zero)
    /** Zones de dépôt : nom d'album (chaîne vide = nouvel album) → rectangle. */
    val targets = HashMap<String, Rect>()

    val hovered: String? get() = targets.entries.firstOrNull { it.value.contains(position) }?.key

    fun start(selection: List<Photo>, at: Offset?) {
        if (at == null || selection.isEmpty()) return
        photos = selection
        position = at
    }

    fun move(delta: Offset) {
        if (photos != null) position += delta
    }

    /** Renvoie (album ou null pour un nouvel album, photos) si le dépôt tombe sur une cible. */
    fun drop(): Pair<String?, List<Photo>>? {
        val p = photos ?: return null
        val target = hovered
        cancel()
        return when (target) {
            null -> null
            "" -> null to p
            else -> target to p
        }
    }

    fun cancel() {
        photos = null
        targets.clear()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DragOverlay(drag: DragState, albums: List<String>) {
    val photos = drag.photos ?: return
    val origin = drag.container?.positionInRoot() ?: Offset.Zero
    Box(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Déposez dans un album", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    (albums + "").forEach { name ->
                        val hot = drag.hovered == name
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (hot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (hot) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.onGloballyPositioned { drag.targets[name] = it.boundsInRoot() },
                        ) {
                            Text(
                                if (name.isEmpty()) "+ Nouvel album" else name,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }
        }
        val local = drag.position - origin
        Box(
            Modifier
                .offset { IntOffset(local.x.roundToInt() - 40.dp.roundToPx(), local.y.roundToInt() - 40.dp.roundToPx()) }
                .size(80.dp),
        ) {
            PhotoThumb(photos.first(), Modifier.fillMaxSize())
            if (photos.size > 1) {
                Text(
                    photos.size.toString(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}
