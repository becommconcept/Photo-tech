package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.clickable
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
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PhotoGrid
import com.becommconcept.phototech.ui.PhotoThumb
import com.becommconcept.phototech.ui.ShareSheet
import com.becommconcept.phototech.ui.TagDialog

private val VIEWS = listOf("Chronologie", "Dossiers", "Carte")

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
                ) { Text(label) }
            }
        }
        when (view) {
            0 -> Timeline(controller, state.photos)
            1 -> Folders(controller, state.photos)
            else -> EmptyState(
                "Carte des photos",
                "La carte arrive dans la prochaine version, avec les dossiers personnalisés et les tags.",
            )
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
fun SelectableGrid(controller: AppController, photos: List<Photo>, modifier: Modifier) {
    var selected by remember(photos) { mutableStateOf(emptySet<Long>()) }
    var tagging by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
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
                    OutlinedButton(onClick = { tagging = true }) { Text("Tag") }
                },
            )
        }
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
