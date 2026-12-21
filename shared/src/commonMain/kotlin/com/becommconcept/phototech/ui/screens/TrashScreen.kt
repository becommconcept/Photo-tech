package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.ui.BottomActionBar
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PhotoGrid

@Composable
fun TrashScreen(controller: AppController, modifier: Modifier) {
    LaunchedEffect(Unit) { controller.loadTrash() }
    val state by controller.state.collectAsState()
    val trashed = state.trashed
    var selected by remember(trashed) { mutableStateOf(emptySet<Long>()) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (trashed.isEmpty()) {
        EmptyState(
            "La corbeille est vide",
            "Les photos supprimées restent ici 30 jours avant d'être effacées par Android.",
            modifier,
        )
        return
    }
    val target = if (selected.isEmpty()) trashed else trashed.filter { it.id in selected }
    Column(modifier.fillMaxSize()) {
        Text(
            "Android efface automatiquement les photos 30 jours après leur suppression. " +
                "Touchez des photos pour n'agir que sur elles.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        PhotoGrid(
            trashed,
            modifier = Modifier.weight(1f),
            selected = selected,
            onClick = { _, p -> selected = if (p.id in selected) selected - p.id else selected + p.id },
        )
        BottomActionBar {
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) {
                Text(if (selected.isEmpty()) "Tout effacer" else "Effacer")
            }
            Button(onClick = { controller.restore(target) }, modifier = Modifier.weight(1f)) {
                Text(if (selected.isEmpty()) "Tout restaurer" else "Restaurer (${selected.size})")
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Effacer définitivement ?") },
            text = {
                Text(
                    Format.count(target.size, "photo") + " (" + Format.bytes(target.sumOf { it.sizeBytes }) +
                        ") seront effacées pour de bon. Cette action est irréversible.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    controller.deleteForever(target)
                }) { Text("Effacer") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}
