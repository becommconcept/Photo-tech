package com.becommconcept.phototech.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.model.Photo

/** Saisie d'un nom (nouvel album, renommage). */
@Composable
fun NameDialog(
    title: String,
    initial: String = "",
    confirmLabel: String = "Valider",
    hint: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm(text) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hint != null) {
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Choix de l'album où ranger des photos, ou création d'un nouvel album. */
@Composable
fun AlbumPickerDialog(controller: AppController, photos: List<Photo>, onDismiss: () -> Unit) {
    val albums by controller.albumStore.albums.collectAsState()
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog(
            title = "Nouvel album",
            confirmLabel = "Créer et ranger",
            onDismiss = { creating = false },
            onConfirm = { raw ->
                controller.createAlbum(raw)?.let { controller.addToAlbum(it, photos) }
                onDismiss()
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ranger " + Format.count(photos.size, "photo")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Text(
                        "+ Nouvel album",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 12.dp),
                    )
                    HorizontalDivider()
                }
                items(albums.keys.sorted()) { name ->
                    val already = photos.all { it.id in albums[name].orEmpty() }
                    Text(
                        name + if (already) "  ✓" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth()
                            .clickable {
                                controller.addToAlbum(name, photos)
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Confirmation simple. */
@Composable
fun ConfirmDialog(title: String, body: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Choix des tags d'une règle automatique d'album. */
@Composable
fun AlbumRuleDialog(
    album: String,
    allTags: List<Pair<String, Int>>,
    initial: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    var chosen by remember { mutableStateOf(initial) }
    var find by remember { mutableStateOf("") }
    val shown = allTags.filter { find.isBlank() || find.trim().lowercase() in it.first }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Règle automatique") },
        text = {
            Column {
                Text(
                    "Les photos qui portent l'un de ces tags sont rangées dans « $album », " +
                        "maintenant et chaque fois que vous posez le tag.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = find,
                    onValueChange = { find = it },
                    singleLine = true,
                    placeholder = { Text("Trouver un tag") },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                if (allTags.isEmpty()) {
                    Text("Aucun tag pour l'instant. Posez des tags sur vos photos pour créer une règle.")
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.first }) { (tag, count) ->
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().clickable {
                                chosen = if (tag in chosen) chosen - tag else chosen + tag
                            },
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = tag in chosen,
                                onCheckedChange = { chosen = if (it) chosen + tag else chosen - tag },
                            )
                            Text(tag, modifier = Modifier.weight(1f))
                            Text(
                                count.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(chosen) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
