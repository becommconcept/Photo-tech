package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import com.becommconcept.phototech.model.Flaw
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PhotoGrid

/** Photos ratées, par défaut. Rien n'est coché d'avance : une photo floue peut être un souvenir. */
@Composable
fun FailedScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val settings by controller.settingsStore.settings.collectAsState()
    val all = remember(state.photos, state.quality, settings.keptFailed) { controller.enrich.failedPhotos(state) }
    var flaw by remember { mutableStateOf<Flaw?>(null) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }

    if (all.isEmpty()) {
        EmptyState(
            if (state.analysisProgress != null) "Analyse en cours…" else "Rien de raté",
            "Les photos floues, trop sombres, surexposées ou prises par erreur apparaîtront ici, avec les vidéos noires ou de moins de 2 secondes.",
            modifier,
        )
        return
    }
    // Un filtre devenu vide (tout a été trié) laisse la place à la liste complète.
    val active = flaw?.takeIf { f -> all.any { it.second == f } }
    val shown = all.filter { active == null || it.second == active }.map { it.first }
    val selection = shown.filter { it.id in selected }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(active == null, { flaw = null; selected = emptySet() }, { Text("Toutes (${all.size})") })
            Flaw.entries.forEach { f ->
                val n = all.count { it.second == f }
                if (n > 0) FilterChip(active == f, { flaw = f; selected = emptySet() }, { Text("${f.label} ($n)") })
            }
        }
        Row(Modifier.padding(horizontal = 16.dp)) {
            Text(
                "Touchez pour cocher, appui long pour agrandir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
            )
            TextButton(onClick = {
                selected = if (selection.size == shown.size) emptySet() else shown.map { it.id }.toSet()
            }) { Text(if (selection.size == shown.size) "Tout décocher" else "Tout cocher") }
        }
        PhotoGrid(
            shown,
            modifier = Modifier.weight(1f),
            selected = selected,
            onClick = { _, p -> selected = if (p.id in selected) selected - p.id else selected + p.id },
            onLongClick = { p -> controller.navigator.push(Screen.Viewer(shown.map { it.id }, shown.indexOf(p))) },
        )
        DeleteBar(controller, selection, onDone = { selected = emptySet() }) {
            TextButton(
                onClick = {
                    controller.enrich.keepFailed(selection)
                    selected = emptySet()
                },
                enabled = selection.isNotEmpty(),
            ) { Text("Garder") }
        }
    }
}
