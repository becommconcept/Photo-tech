package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SuggestionChip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import com.becommconcept.phototech.domain.Screen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.EmptyState

/**
 * Recherche de la première version : par tag, année, mois, dossier ou nom de fichier.
 * La recherche par lieux et texte des photos arrive en V1.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val tags by controller.tagStore.tags.collectAsState()
    val results = remember(state.photos, tags, query) { search(state.photos, tags, query) }
    val allTags = remember(state.photos, tags) { controller.allTags(tags, state.photos) }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Ex. : 2025, juillet, WhatsApp, Camera") },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        when {
            query.isBlank() -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Text(
                    "Tapez un tag, une année, un mois ou un nom de dossier. Plusieurs mots se combinent, " +
                        "par exemple « vacances 2025 ». La recherche par lieu et dans le texte des photos arrive " +
                        "dans la prochaine version.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Vos tags", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (allTags.isNotEmpty()) {
                        TextButton(onClick = { controller.navigator.push(Screen.Tags) }) { Text("Gérer") }
                    }
                }
                if (allTags.isEmpty()) {
                    Text(
                        "Aucun tag pour l'instant. Ouvrez une photo et touchez « + Tag », ou faites un appui long " +
                            "sur des photos d'un album pour les taguer ensemble.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        allTags.forEach { (tag, count) ->
                            SuggestionChip(onClick = { query = tag }, label = { Text("$tag · $count") })
                        }
                    }
                }
            }
            results.isEmpty() -> EmptyState("Aucun résultat", "Aucune photo ne correspond à « $query ».")
            else -> {
                Text(
                    Format.count(results.size, "résultat"),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                SelectableGrid(controller, results, Modifier)
            }
        }
    }
}

private fun search(photos: List<Photo>, tags: Map<Long, Set<String>>, query: String): List<Photo> {
    val q = query.lowercase().trim()
    if (q.isEmpty()) return emptyList()
    // Un tag de plusieurs mots tapé en entier (« espagne 2026 ») est cherché tel quel.
    val exactTag = photos.filter { q in tags[it.id].orEmpty() }
    if (exactTag.isNotEmpty()) return exactTag
    val words = q.split(' ', ',').filter { it.isNotBlank() }
    return photos.filter { p ->
        val haystack = buildString {
            tags[p.id]?.forEach { append(it).append(' ') }
            append(p.year).append(' ')
            append(Format.monthName(p.month)).append(' ')
            append(p.folder.lowercase()).append(' ')
            append(p.name.lowercase()).append(' ')
            p.messagingSource?.let { append(it.lowercase()).append(' ') }
            if (p.isScreenshot) append("capture screenshot ")
        }
        words.all { it in haystack }
    }
}
