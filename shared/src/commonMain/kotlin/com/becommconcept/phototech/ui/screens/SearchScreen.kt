package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
 * Recherche simple de la première version : par année, mois, dossier ou nom de fichier.
 * La recherche par tags, lieux et texte des photos arrive en V1.
 */
@Composable
fun SearchScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(state.photos, query) { search(state.photos, query) }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Ex. : 2025, juillet, WhatsApp, Camera") },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        when {
            query.isBlank() -> EmptyState(
                "Chercher une photo",
                "Tapez une année, un mois ou un nom de dossier. Plusieurs mots se combinent, par exemple « juillet 2025 ». " +
                    "La recherche par lieu, par tag et dans le texte des photos arrive dans la prochaine version.",
            )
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

private fun search(photos: List<Photo>, query: String): List<Photo> {
    val words = query.lowercase().split(' ', ',').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return photos.filter { p ->
        val haystack = buildString {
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
