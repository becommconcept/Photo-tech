package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.Person
import com.becommconcept.phototech.ui.ConfirmDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.TagDialog

@Composable
fun FaceAvatar(uri: String, size: Dp, modifier: Modifier = Modifier) {
    AsyncImage(
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** Rangée de personnes (écran Chercher). */
@Composable
fun PeopleRow(controller: AppController, people: List<Person>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(people.take(20), key = { it.key }) { p ->
            Column(
                Modifier.width(72.dp).clickable { controller.navigator.push(Screen.PersonPhotos(p.key)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FaceAvatar(p.cover.thumbUri, 64.dp)
                Text(
                    p.name ?: "Sans nom",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (p.name == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun PeopleScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    if (state.people.isEmpty()) {
        EmptyState(
            if (state.insightProgress != null) "Analyse en cours…" else "Aucune personne reconnue",
            "Photo-tech regroupe les visages qui se ressemblent, sur le téléphone. Les personnes apparaissent " +
                "ici dès qu'un visage figure sur au moins 3 photos.",
            modifier,
        )
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(96.dp),
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.people, key = { it.key }) { p ->
            Column(
                Modifier.clickable { controller.navigator.push(Screen.PersonPhotos(p.key)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FaceAvatar(p.cover.thumbUri, 88.dp)
                Text(p.name ?: "Sans nom", style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(Format.media(p.photoIds.mapNotNull { state.byId[it] }), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun PersonScreen(controller: AppController, key: String, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val person = state.people.firstOrNull { it.key == key }
    var naming by remember { mutableStateOf(false) }
    var hiding by remember { mutableStateOf(false) }
    var fixing by remember { mutableStateOf(false) }
    if (person == null) {
        EmptyState("Personne introuvable", "Elle a peut-être été renommée, fusionnée ou masquée.", modifier)
        return
    }
    val photos = remember(person, state.photos) {
        val ids = person.photoIds.toSet()
        state.photos.filter { it.id in ids }
    }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            FaceAvatar(person.cover.thumbUri, 56.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(person.name ?: "Sans nom", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(Format.media(photos), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = { naming = true }) { Text(if (person.name == null) "Nommer" else "Renommer") }
            TextButton(onClick = { fixing = !fixing }) { Text(if (fixing) "Terminer" else "Corriger") }
            TextButton(onClick = { hiding = true }) { Text("Masquer") }
        }
        if (fixing) {
            Text(
                "Touchez un visage qui n'est pas cette personne pour le retirer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyRow(Modifier.padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(person.faces, key = { it.key }) { f ->
                    Box(Modifier.clickable { controller.removeFaceFromPerson(f) }) {
                        FaceAvatar(f.thumbUri, 64.dp)
                        Icon(
                            Icons.Filled.Close, contentDescription = "Retirer ce visage", tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                        )
                    }
                }
            }
        }
        SelectableGrid(controller, photos, Modifier.weight(1f))
    }
    if (naming) {
        val names = state.people.mapNotNull { it.name }.distinct().sorted()
        TagDialog(
            photoCount = 0,
            existing = names.filter { it != person.name },
            title = if (person.name == null) "Qui est-ce ?" else "Renommer",
            confirmLabel = "Valider",
            onDismiss = { naming = false },
            onConfirm = { raw ->
                naming = false
                // Le dialogue met le texte en minuscules ; on garde la majuscule initiale pour un prénom.
                val name = raw.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                val target = names.firstOrNull { it.equals(name, ignoreCase = true) } ?: name
                controller.namePerson(person, target)
                controller.navigator.back()
                controller.navigator.push(Screen.PersonPhotos(target))
            },
        )
    }
    if (hiding) {
        ConfirmDialog(
            title = "Masquer cette personne ?",
            body = "Elle n'apparaîtra plus dans Personnes. Ses photos restent sur le téléphone.",
            confirmLabel = "Masquer",
            onDismiss = { hiding = false },
            onConfirm = {
                controller.hidePerson(person)
                controller.navigator.back()
            },
        )
    }
}
