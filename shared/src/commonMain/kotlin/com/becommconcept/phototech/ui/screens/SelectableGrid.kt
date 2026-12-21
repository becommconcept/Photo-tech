package com.becommconcept.phototech.ui.screens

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

/**
 * Grille de photos avec filtre par tag et sélection multiple.
 * Un appui ouvre la photo ; un appui long démarre la sélection (puis chaque appui coche ou décoche).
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
    val shown = remember(photos, tags, filter) { photos.filterByTag(filter, tags) }
    var selected by remember(photos) { mutableStateOf(emptySet<Long>()) }
    var tagging by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf(false) }
    val selection = shown.filter { it.id in selected }

    Column(modifier.fillMaxSize()) {
        TagFilterBar(controller, filter, { filter = it; selected = emptySet() }, Modifier.padding(vertical = 4.dp)) {
            if (shown.isNotEmpty() && (sortMode || selected.isNotEmpty())) {
                TextButton(onClick = {
                    selected = if (selection.size == shown.size) emptySet() else shown.map { it.id }.toSet()
                }) { Text(if (selection.size == shown.size) "Tout désélectionner" else "Tout sélectionner") }
            }
        }
        if (shown.isEmpty()) {
            EmptyState(
                "Aucune photo",
                if (filter == TagFilter.All) "Rien à afficher ici." else "Aucune photo ne correspond à ce filtre.",
                Modifier.weight(1f),
            )
        } else {
            PhotoGrid(
                shown,
                modifier = Modifier.weight(1f),
                selected = selected,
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
                        TextButton(onClick = { filing = true }) { Text("Album") }
                    } else {
                        TextButton(onClick = {
                            controller.removeFromAlbum(albumName, selection)
                            selected = emptySet()
                        }) { Text("Retirer") }
                    }
                },
            )
        }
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
