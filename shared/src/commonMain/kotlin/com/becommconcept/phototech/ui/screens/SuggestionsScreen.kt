package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.TagSuggestion
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.NameDialog
import com.becommconcept.phototech.ui.PhotoThumb
import com.becommconcept.phototech.ui.TagDialog

/** Tags proposés automatiquement (lieu, voyage, événement, contenu), à valider, modifier ou refuser. */
@Composable
fun SuggestionsScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val tags by controller.tagStore.tags.collectAsState()
    val settings by controller.settingsStore.settings.collectAsState()
    val suggestions = remember(state.insights, state.photos, tags, settings.dismissedSuggestions) {
        controller.suggestions(state, tags)
    }
    var editing by remember { mutableStateOf<TagSuggestion?>(null) }
    var picking by remember { mutableStateOf<TagSuggestion?>(null) }
    val existingTags = remember(state.photos, tags) { controller.allTags(tags, state.photos).map { it.first } }

    if (suggestions.isEmpty()) {
        EmptyState(
            if (state.insightProgress != null) "Analyse en cours…" else "Aucune suggestion",
            "Photo-tech propose des tags de lieu, de voyage, d'événement et de contenu à mesure qu'il analyse vos photos.",
            modifier,
        )
        return
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(suggestions, key = { it.key }) { s ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(12.dp)) {
                    Text(s.kind.label + " · " + Format.media(s.photoIds.mapNotNull { state.byId[it] }),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(s.tag, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (s.detail.isNotEmpty()) {
                        Text(s.detail, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val preview = s.photoIds.take(8).mapNotNull { state.byId[it] }
                    LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(preview, key = { it.id }) { p ->
                            PhotoThumb(p, Modifier.width(72.dp), onClick = {
                                controller.navigator.push(Screen.Viewer(s.photoIds, s.photoIds.indexOf(p.id)))
                            })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { controller.dismissSuggestion(s) }) { Text("Ignorer") }
                        TextButton(onClick = { editing = s }) { Text("Modifier") }
                        if (existingTags.isNotEmpty()) {
                            TextButton(onClick = { picking = s }) { Text("Tag existant") }
                        }
                    }
                    Button(onClick = { controller.acceptSuggestion(s) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ajouter « ${s.tag} »")
                    }
                }
            }
        }
    }
    picking?.let { s ->
        // Applique un tag que l'utilisateur a déjà créé, au lieu du nom proposé.
        TagDialog(
            photoCount = s.photoIds.size,
            existing = existingTags,
            onDismiss = { picking = null },
            onConfirm = { tag ->
                picking = null
                controller.acceptSuggestion(s, tag)
            },
        )
    }
    editing?.let { s ->
        NameDialog(
            title = "Modifier le tag",
            initial = s.tag,
            confirmLabel = "Ajouter",
            onDismiss = { editing = null },
            onConfirm = { raw ->
                editing = null
                controller.acceptSuggestion(s, raw)
            },
        )
    }
}
