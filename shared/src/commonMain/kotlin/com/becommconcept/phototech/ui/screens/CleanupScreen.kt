package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.CleanupKind
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.DuplicateGroup
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.BottomActionBar
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PhotoGrid
import com.becommconcept.phototech.ui.PhotoThumb

@Composable
fun CleanupScreen(controller: AppController, kind: CleanupKind, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val settings by controller.settingsStore.settings.collectAsState()
    when (kind) {
        CleanupKind.EXACT, CleanupKind.SIMILAR -> {
            val groups = if (kind == CleanupKind.EXACT) state.exactGroups
            else remember(state.similarGroups, settings.snoozedSimilar) { controller.visibleSimilarGroups(state) }
            GroupsCleanup(controller, kind, groups, state.analysisProgress != null, modifier)
        }
        CleanupKind.SCREENSHOTS -> GridCleanup(
            controller,
            photos = controller.oldScreenshots(state),
            preselectAll = true,
            emptyTitle = "Aucune vieille capture",
            emptyBody = "Les captures d'écran plus anciennes que le délai choisi dans les Paramètres apparaîtront ici.",
            modifier = modifier,
        )
        CleanupKind.MESSAGING -> GridCleanup(
            controller,
            photos = controller.messagingImages(state),
            preselectAll = false,
            emptyTitle = "Aucune image de messagerie",
            emptyBody = "Les images reçues par WhatsApp, Telegram, Messenger ou Signal apparaîtront ici.",
            modifier = modifier,
        )
        CleanupKind.FAILED -> FailedScreen(controller, modifier)
        CleanupKind.HEAVY_VIDEOS -> GridCleanup(
            controller,
            photos = controller.heavyVideos(state),
            preselectAll = false,
            emptyTitle = "Aucune vidéo lourde",
            emptyBody = "Les vidéos de plus de 50 Mo apparaîtront ici, les plus lourdes d'abord.",
            modifier = modifier,
            showSize = true,
        )
    }
}

@Composable
private fun GroupsCleanup(
    controller: AppController,
    kind: CleanupKind,
    groups: List<DuplicateGroup>,
    analyzing: Boolean,
    modifier: Modifier,
) {
    // Par défaut, tout sauf la photo conseillée est coché pour suppression.
    var selected by remember(groups) { mutableStateOf(groups.flatMap { g -> g.others.map { it.id } }.toSet()) }
    if (groups.isEmpty()) {
        EmptyState(
            if (analyzing) "Analyse en cours…" else "Rien à nettoyer",
            if (kind == CleanupKind.EXACT) "Aucun doublon exact trouvé dans la galerie."
            else "Aucune série de photos presque identiques trouvée.",
            modifier,
        )
        return
    }
    val all = groups.flatMap { it.photos }
    val toDelete = all.filter { it.id in selected }
    Column(modifier.fillMaxSize()) {
        Text(
            "La photo marquée « À garder » est la meilleure de chaque groupe. Touchez une photo pour changer la sélection ; " +
                "appui long pour l'agrandir.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(groups, key = { it.photos.first().id }) { group ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            Format.count(group.photos.size, "photo") + " · " +
                                Format.date(group.keep.day, group.keep.month, group.keep.year),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (kind == CleanupKind.SIMILAR) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { controller.snoozeSimilar(group) }) { Text("Masquer 1 an") }
                                TextButton(onClick = { controller.snoozeSimilar(group, days = null) }) {
                                    Text("Masquer pour toujours")
                                }
                            }
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            items(group.photos, key = { it.id }) { p ->
                                PhotoThumb(
                                    p,
                                    modifier = Modifier.width(120.dp),
                                    selected = p.id in selected,
                                    badge = if (p.id == group.keep.id) "À garder" else Format.bytes(p.sizeBytes),
                                    onClick = { selected = if (p.id in selected) selected - p.id else selected + p.id },
                                    onLongClick = { openViewer(controller, all, p) },
                                )
                            }
                        }
                    }
                }
            }
        }
        DeleteBar(controller, toDelete, onDone = {})
    }
}

@Composable
private fun GridCleanup(
    controller: AppController,
    photos: List<Photo>,
    preselectAll: Boolean,
    emptyTitle: String,
    emptyBody: String,
    modifier: Modifier,
    showSize: Boolean = false,
) {
    var selected by remember(photos) { mutableStateOf(if (preselectAll) photos.map { it.id }.toSet() else emptySet()) }
    if (photos.isEmpty()) {
        EmptyState(emptyTitle, emptyBody, modifier)
        return
    }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                Format.count(photos.size, if (showSize) "vidéo" else "image") + " · " + Format.bytes(photos.sumOf { it.sizeBytes }),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                selected = if (selected.size == photos.size) emptySet() else photos.map { it.id }.toSet()
            }) { Text(if (selected.size == photos.size) "Tout désélectionner" else "Tout sélectionner") }
        }
        PhotoGrid(
            photos,
            modifier = Modifier.weight(1f),
            selected = selected,
            badge = if (showSize) { p -> Format.bytes(p.sizeBytes) } else null,
            onClick = { _, p -> selected = if (p.id in selected) selected - p.id else selected + p.id },
            onLongClick = { p -> openViewer(controller, photos, p) },
        )
        DeleteBar(controller, photos.filter { it.id in selected }, onDone = { selected = emptySet() })
    }
}

private fun openViewer(controller: AppController, photos: List<Photo>, photo: Photo) {
    controller.navigator.push(Screen.Viewer(photos.map { it.id }, photos.indexOf(photo).coerceAtLeast(0)))
}

@Composable
fun DeleteBar(
    controller: AppController,
    toDelete: List<Photo>,
    onDone: () -> Unit,
    extra: (@Composable RowScope.() -> Unit)? = null,
) {
    var confirm by remember { mutableStateOf(false) }
    BottomActionBar {
        Text(
            Format.count(toDelete.size, "photo") + "\n" + Format.bytes(toDelete.sumOf { it.sizeBytes }),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        extra?.invoke(this)
        Button(
            onClick = { confirm = true },
            enabled = toDelete.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) { Text("Corbeille") }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Mettre à la corbeille ?") },
            text = {
                Column {
                    Text(
                        Format.count(toDelete.size, "photo") + " (" + Format.bytes(toDelete.sumOf { it.sizeBytes }) +
                            ") iront dans la corbeille d'Android. Vous pourrez les restaurer pendant 30 jours.",
                    )
                    TextButton(onClick = {
                        confirm = false
                        controller.enrich.backup(toDelete, thenTrash = true) { ok -> if (ok) onDone() }
                    }) { Text("Sauvegarder d'abord (Drive, clé USB…)") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    controller.trash(toDelete) { ok -> if (ok) onDone() }
                }) { Text("Confirmer") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annuler") } },
        )
    }
}
