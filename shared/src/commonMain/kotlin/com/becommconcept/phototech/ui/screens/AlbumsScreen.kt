package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.AlbumPickerDialog
import com.becommconcept.phototech.ui.ConfirmDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.LocalPhotoMap
import com.becommconcept.phototech.ui.MapPhoto
import com.becommconcept.phototech.ui.NameDialog
import com.becommconcept.phototech.ui.PhotoGrid
import com.becommconcept.phototech.ui.PhotoThumb
import com.becommconcept.phototech.ui.ShareSheet
import com.becommconcept.phototech.ui.TagDialog

private val VIEWS = listOf("Albums", "Chronologie", "Dossiers", "Carte")

@Composable
fun AlbumsScreen(controller: AppController, modifier: Modifier) {
    var view by rememberSaveable { mutableIntStateOf(0) }
    val state by controller.state.collectAsState()
    Column(modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            VIEWS.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = view == i,
                    onClick = { view = i },
                    shape = SegmentedButtonDefaults.itemShape(i, VIEWS.size),
                    icon = {},
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
        when (view) {
            0 -> PersonalAlbums(controller, state.photos)
            1 -> Timeline(controller, state.photos)
            2 -> Folders(controller, state.photos)
            else -> PhotoMapView(controller)
        }
    }
}

@Composable
private fun PersonalAlbums(controller: AppController, photos: List<Photo>) {
    val albums by controller.albumStore.albums.collectAsState()
    var creating by remember { mutableStateOf(false) }
    val byId = remember(photos) { photos.associateBy { it.id } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedButton(
                onClick = { creating = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) { Text("+ Nouvel album") }
        }
        if (albums.isEmpty()) {
            item {
                Text(
                    "Aucun album. Créez-en un, ou sélectionnez des photos (appui long) puis touchez « Album ». " +
                        "Une photo peut être rangée dans plusieurs albums ; les fichiers ne bougent pas.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(albums.keys.sorted(), key = { "a$it" }) { name ->
            val list = albums[name].orEmpty().mapNotNull { byId[it] }
            AlbumRow(
                cover = list.firstOrNull(),
                title = name,
                subtitle = Format.count(list.size, "photo"),
                onClick = { controller.navigator.push(Screen.Album(name)) },
            )
        }
    }
    if (creating) {
        NameDialog(
            title = "Nouvel album",
            confirmLabel = "Créer",
            onDismiss = { creating = false },
            onConfirm = { raw ->
                creating = false
                controller.createAlbum(raw)?.let { controller.navigator.push(Screen.Album(it)) }
            },
        )
    }
}

@Composable
private fun AlbumRow(cover: Photo?, title: String, subtitle: String, onClick: () -> Unit) {
    if (cover != null) {
        ListRow(cover, title, subtitle, onClick)
        return
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(64.dp).aspectRatio(1f).clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant))
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AlbumScreen(controller: AppController, name: String, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val albums by controller.albumStore.albums.collectAsState()
    val ids = albums[name]
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val photos = remember(state.photos, ids) {
        val byId = state.byId
        ids.orEmpty().mapNotNull { byId[it] }
    }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Format.count(photos.size, "photo"),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            TextButton(onClick = { renaming = true }) { Text("Renommer") }
            TextButton(onClick = { deleting = true }) { Text("Supprimer l'album") }
        }
        SelectableGrid(controller, photos, Modifier.weight(1f), albumName = name)
    }
    if (renaming) {
        NameDialog(
            title = "Renommer l'album",
            initial = name,
            hint = "Si un album porte déjà ce nom, les deux sont fusionnés.",
            onDismiss = { renaming = false },
            onConfirm = { raw ->
                renaming = false
                controller.renameAlbum(name, raw)
                controller.navigator.back()
                controller.navigator.push(Screen.Album(raw.trim()))
            },
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = "Supprimer l'album « $name » ?",
            body = "L'album disparaît, mais ses photos restent sur le téléphone.",
            confirmLabel = "Supprimer",
            onDismiss = { deleting = false },
            onConfirm = {
                controller.deleteAlbum(name)
                controller.navigator.back()
            },
        )
    }
}

@Composable
private fun PhotoMapView(controller: AppController) {
    val state by controller.state.collectAsState()
    val map = LocalPhotoMap.current
    val points = remember(state.photos, state.insights) {
        state.photos.mapNotNull { p -> state.insights[p.id]?.location?.let { MapPhoto(p, it) } }
    }
    when {
        map == null -> EmptyState("Carte indisponible", "La carte n'est pas encore disponible sur cet appareil.")
        points.isEmpty() -> EmptyState(
            if (state.insightProgress != null) "Analyse en cours…" else "Aucune photo localisée",
            "Les photos dont la position GPS est connue apparaîtront ici.",
        )
        else -> Column(Modifier.fillMaxSize()) {
            Text(
                Format.count(points.size, "photo localisée", "photos localisées") +
                    ". Touchez un cercle pour voir ses photos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            map(points) { group ->
                controller.navigator.push(Screen.Viewer(group.map { it.id }, 0))
            }
        }
    }
}

private data class MonthGroup(val year: Int, val month: Int, val photos: List<Photo>)

@Composable
private fun Timeline(controller: AppController, photos: List<Photo>) {
    val years = remember(photos) {
        photos.groupBy { it.year }.entries.sortedByDescending { it.key }.map { (year, list) ->
            year to list.groupBy { it.month }.entries.sortedByDescending { it.key }
                .map { (m, ps) -> MonthGroup(year, m, ps) }
        }
    }
    if (years.isEmpty()) {
        EmptyState("Aucune photo", "La galerie est vide ou encore en cours de lecture.")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        years.forEach { (year, months) ->
            item(key = "y$year") {
                val all = months.flatMap { it.photos }
                Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 4.dp), verticalAlignment = Alignment.Bottom) {
                    Text("$year", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    Text(
                        Format.count(all.size, "photo") + " · " + Format.bytes(all.sumOf { it.sizeBytes }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(months, key = { "m${it.year}-${it.month}" }) { g ->
                ListRow(
                    cover = g.photos.first(),
                    title = Format.monthYear(g.month, g.year),
                    subtitle = Format.count(g.photos.size, "photo") + " · " + Format.bytes(g.photos.sumOf { it.sizeBytes }),
                    onClick = { controller.navigator.push(Screen.Month(g.year, g.month)) },
                )
            }
        }
    }
}

@Composable
private fun Folders(controller: AppController, photos: List<Photo>) {
    val folders = remember(photos) {
        photos.groupBy { it.folder }.entries.sortedByDescending { it.value.size }
    }
    if (folders.isEmpty()) {
        EmptyState("Aucun dossier", "La galerie est vide ou encore en cours de lecture.")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(folders, key = { it.key }) { (folder, list) ->
            ListRow(
                cover = list.first(),
                title = list.first().folderName,
                subtitle = Format.count(list.size, "photo") + " · " + Format.bytes(list.sumOf { it.sizeBytes }),
                onClick = { controller.navigator.push(Screen.Folder(folder)) },
            )
        }
    }
}

@Composable
private fun ListRow(cover: Photo, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoThumb(cover, Modifier.width(64.dp), onClick = onClick)
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(Modifier.padding(start = 96.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
}

@Composable
fun MonthScreen(controller: AppController, year: Int, month: Int, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val photos = remember(state.photos, year, month) { state.photos.filter { it.year == year && it.month == month } }
    SelectableGrid(controller, photos, modifier)
}

@Composable
fun FolderScreen(controller: AppController, folder: String, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val photos = remember(state.photos, folder) { state.photos.filter { it.folder == folder } }
    SelectableGrid(controller, photos, modifier)
}

/** Grille : un appui ouvre la photo ; un appui long démarre la sélection pour supprimer. */
@Composable
fun SelectableGrid(controller: AppController, photos: List<Photo>, modifier: Modifier, albumName: String? = null) {
    var selected by remember(photos) { mutableStateOf(emptySet<Long>()) }
    var tagging by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf(false) }
    if (photos.isEmpty()) {
        EmptyState("Aucune photo", "Rien à afficher ici.", modifier)
        return
    }
    Column(modifier.fillMaxSize()) {
        PhotoGrid(
            photos,
            modifier = Modifier.weight(1f),
            selected = selected,
            onClick = { i, p ->
                if (selected.isNotEmpty()) {
                    selected = if (p.id in selected) selected - p.id else selected + p.id
                } else {
                    controller.navigator.push(Screen.Viewer(photos.map { it.id }, i))
                }
            },
            onLongClick = { p -> selected = if (p.id in selected) selected - p.id else selected + p.id },
        )
        if (selected.isNotEmpty()) {
            DeleteBar(
                controller,
                photos.filter { it.id in selected },
                onDone = { selected = emptySet() },
                extra = {
                    IconButton(onClick = { sharing = true }) {
                        Icon(Icons.Filled.Share, contentDescription = "Partager")
                    }
                    TextButton(onClick = { tagging = true }) { Text("Tag") }
                    if (albumName == null) {
                        TextButton(onClick = { filing = true }) { Text("Album") }
                    } else {
                        TextButton(onClick = {
                            controller.removeFromAlbum(albumName, photos.filter { it.id in selected })
                            selected = emptySet()
                        }) { Text("Retirer") }
                    }
                },
            )
        }
    }
    if (filing) {
        AlbumPickerDialog(controller, photos.filter { it.id in selected }, onDismiss = {
            filing = false
            selected = emptySet()
        })
    }
    if (sharing) {
        ShareSheet(controller, photos.filter { it.id in selected }, onDismiss = { sharing = false })
    }
    if (tagging) {
        val tags by controller.tagStore.tags.collectAsState()
        val state by controller.state.collectAsState()
        TagDialog(
            photoCount = selected.size,
            existing = controller.allTags(tags, state.photos).map { it.first },
            onDismiss = { tagging = false },
            onConfirm = { tag ->
                controller.addTag(photos.filter { it.id in selected }, tag)
                tagging = false
                selected = emptySet()
            },
        )
    }
}
