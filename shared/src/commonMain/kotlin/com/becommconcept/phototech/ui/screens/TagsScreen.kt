package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.becommconcept.phototech.domain.TagOrder
import com.becommconcept.phototech.domain.sortedBy
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.ui.ConfirmDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.NameDialog

/** Répertoire des tags : tri, renommage, fusion, suppression. */
@Composable
fun TagsScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val tags by controller.tagStore.tags.collectAsState()
    var order by rememberSaveable { mutableStateOf(TagOrder.RECENT) }
    var find by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val all = remember(state.photos, tags, order, find) {
        val f = find.trim().lowercase()
        controller.tagStats(tags, state.photos).filter { f.isEmpty() || f in it.tag }.sortedBy(order)
            .map { Triple(it.tag, it.count, it.latest) }
    }
    if (all.isEmpty() && find.isBlank()) {
        EmptyState(
            "Aucun tag",
            "Ouvrez une photo et touchez « + Tag », ou sélectionnez des photos (appui long) puis « Tag ».",
            modifier,
        )
        return
    }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = find,
            onValueChange = { find = it },
            singleLine = true,
            placeholder = { Text("Trouver un tag") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TagOrder.entries.forEach { o ->
                FilterChip(
                    selected = order == o,
                    onClick = { order = o },
                    label = { Text(o.label) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(all, key = { it.first }) { (tag, count, latest) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { controller.navigator.push(Screen.TagPhotos(tag)) }
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tag, style = MaterialTheme.typography.titleMedium)
                        Text(
                            Format.count(count, "fichier") + " · dernier en " +
                                Format.monthName(latest.month) + " " + latest.year,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { renaming = tag }) { Text("Renommer") }
                    TextButton(onClick = { deleting = tag }) { Text("Supprimer") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }
        }
    }
    renaming?.let { tag ->
        NameDialog(
            title = "Renommer « $tag »",
            initial = tag,
            hint = "Pour fusionner deux tags, donnez à celui-ci le nom de l'autre.",
            onDismiss = { renaming = null },
            onConfirm = { raw ->
                renaming = null
                controller.renameTag(tag, raw)
            },
        )
    }
    deleting?.let { tag ->
        ConfirmDialog(
            title = "Supprimer le tag « $tag » ?",
            body = "Le tag est retiré de toutes les photos. Les photos restent sur le téléphone.",
            confirmLabel = "Supprimer",
            onDismiss = { deleting = null },
            onConfirm = { controller.deleteTag(tag) },
        )
    }
}

@Composable
fun TagPhotosScreen(controller: AppController, tag: String, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val tags by controller.tagStore.tags.collectAsState()
    val photos = remember(state.photos, tags, tag) { state.photos.filter { tag in tags[it.id].orEmpty() } }
    SelectableGrid(controller, photos, modifier)
}
