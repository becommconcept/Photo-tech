package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.FilterChip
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
import com.becommconcept.phototech.model.PhotoInsight
import com.becommconcept.phototech.ui.DateFilter
import com.becommconcept.phototech.ui.DateFilterDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.TagBrowser

/**
 * Recherche par tag, année, mois, dossier ou nom de fichier.
 * Cherche aussi dans les lieux, les objets reconnus et le texte lu sur les photos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val tags by controller.tagStore.tags.collectAsState()
    var date by remember { mutableStateOf<DateFilter?>(null) }
    val peopleByPhoto = remember(state.people) {
        val m = HashMap<Long, MutableList<String>>()
        state.people.forEach { p -> p.name?.let { n -> p.photoIds.forEach { m.getOrPut(it) { ArrayList() } += n.lowercase() } } }
        m as Map<Long, List<String>>
    }
    var pickingDate by remember { mutableStateOf(false) }
    val results = remember(state.photos, tags, state.insights, peopleByPhoto, query, date) {
        val base = if (query.isBlank()) (if (date != null) state.photos else emptyList())
        else search(state.photos, tags, state.insights, peopleByPhoto, query)
        date?.let { d -> base.filter { d.matches(it) } } ?: base
    }
    val stats = remember(state.photos, tags) { controller.tagStats(tags, state.photos) }
    // Auto-complétion : tags, lieux et contenus connus qui commencent par le dernier mot tapé.
    val vocabulary = remember(tags, state.insights, state.people) {
        (tags.values.flatten() + state.people.mapNotNull { it.name?.lowercase() } + state.insights.values.flatMap { i ->
            i.labels + listOfNotNull(i.place?.city?.lowercase(), i.place?.country?.lowercase())
        }).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
    val lastWord = query.substringAfterLast(' ').lowercase()
    val completions = if (lastWord.length < 2) emptyList()
    else vocabulary.filter { it.startsWith(lastWord) && it != lastWord }.take(6)
    val allTags = remember(state.photos, tags) { controller.allTags(tags, state.photos) }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Ex. : plage 2025, Lyon, facture, wi-fi") },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = date != null,
                onClick = { pickingDate = true },
                label = { Text("Date : " + (date?.label ?: "toutes")) },
            )
            if (date != null) TextButton(onClick = { date = null }) { Text("Effacer") }
        }
        if (completions.isNotEmpty()) {
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                completions.forEach { c ->
                    SuggestionChip(
                        onClick = { query = query.dropLast(lastWord.length) + c + " " },
                        label = { Text(c) },
                    )
                }
            }
        }
        when {
            query.isBlank() && date == null -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Text(
                    "Tapez un tag, un lieu, un objet (plage, chien…), un mot écrit sur la photo, une année, " +
                        "un mois ou un dossier. Ajoutez « vidéo » pour ne voir que les vidéos. Plusieurs mots se combinent, par exemple « plage 2025 ».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.people.isNotEmpty()) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Personnes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { controller.navigator.push(Screen.People) }) { Text("Tout voir") }
                    }
                    PeopleRow(controller, state.people)
                }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Vos tags", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (allTags.isNotEmpty()) {
                        TextButton(onClick = { controller.navigator.push(Screen.Tags) }) { Text("Gérer") }
                    }
                }
                TextButton(onClick = { controller.navigator.push(Screen.Suggestions) }) { Text("Voir les tags suggérés") }
                if (allTags.isEmpty()) {
                    Text(
                        "Aucun tag pour l'instant. Ouvrez une photo et touchez « + Tag », ou faites un appui long " +
                            "sur des photos d'un album pour les taguer ensemble.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    TagBrowser(stats, onPick = { query = it }, modifier = Modifier.padding(bottom = 24.dp))
                }
            }
            results.isEmpty() -> EmptyState("Aucun résultat", "Aucune photo ou vidéo ne correspond à cette recherche.")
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
    if (pickingDate) {
        DateFilterDialog(state.photos, date, onDismiss = { pickingDate = false }) {
            date = it
            pickingDate = false
        }
    }
}

private fun search(
    photos: List<Photo>,
    tags: Map<Long, Set<String>>,
    insights: Map<Long, PhotoInsight>,
    people: Map<Long, List<String>>,
    query: String,
): List<Photo> {
    val q = query.lowercase().trim()
    if (q.isEmpty()) return emptyList()
    // Un tag de plusieurs mots tapé en entier (« espagne 2026 ») est cherché tel quel.
    val exactTag = photos.filter { q in tags[it.id].orEmpty() }
    if (exactTag.isNotEmpty()) return exactTag
    val words = q.split(' ', ',').filter { it.isNotBlank() }
    return photos.filter { p ->
        val haystack = buildString {
            tags[p.id]?.forEach { append(it).append(' ') }
            people[p.id]?.forEach { append(it).append(' ') }
            insights[p.id]?.let { i ->
                i.place?.let { append(it.label.lowercase()).append(' ') }
                i.labels.forEach { append(it).append(' ') }
                append(i.text).append(' ')
            }
            append(p.year).append(' ')
            append(Format.monthName(p.month)).append(' ')
            append(p.folder.lowercase()).append(' ')
            append(p.name.lowercase()).append(' ')
            p.messagingSource?.let { append(it.lowercase()).append(' ') }
            append(if (p.isVideo) "vidéo vidéos video videos film films " else "photo photos ")
            if (p.isScreenshot) append("capture screenshot ")
        }
        words.all { it in haystack }
    }
}
