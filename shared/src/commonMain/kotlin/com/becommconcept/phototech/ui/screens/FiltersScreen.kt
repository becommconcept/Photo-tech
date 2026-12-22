package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.model.PhotoFilter
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.ShareSheet
import kotlin.math.roundToInt

private const val PREVIEW_SIDE = 1080
private const val THUMB_SIDE = 200

/** Choix d'un filtre pour une photo ou une sélection ; le résultat est toujours une copie. */
@Composable
fun FiltersScreen(controller: AppController, photoIds: List<Long>, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val settings by controller.settingsStore.settings.collectAsState()
    val photos = remember(state.photos, photoIds) { photoIds.mapNotNull { state.byId[it] } }
    val sample = photos.firstOrNull()
    if (sample == null) {
        EmptyState("Photo introuvable", "Elle a peut-être été supprimée.", modifier)
        return
    }
    val editor = controller.enrich.editor
    var filter by rememberSaveable { mutableStateOf(PhotoFilter.VIVID) }
    var intensity by rememberSaveable { mutableFloatStateOf(1f) }
    var original by remember(sample.id) { mutableStateOf<ImageBitmap?>(null) }
    var preview by remember(sample.id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(sample.id) { mutableStateOf(false) }
    var comparing by remember { mutableStateOf(false) }
    val thumbs = remember(sample.id) { mutableStateMapOf<PhotoFilter, ImageBitmap>() }
    var toShare by remember { mutableStateOf<List<Photo>?>(null) }
    // Les favoris passent en tête à l'ouverture de l'écran, sans déplacer la liste sous le doigt ensuite.
    val order = remember { PhotoFilter.entries.sortedBy { if (it in settings.favoriteFilters) 0 else 1 } }

    LaunchedEffect(sample.id) {
        original = editor.preview(sample, null, 0f, PREVIEW_SIDE)
        failed = original == null
        order.forEach { f -> editor.preview(sample, f, 1f, THUMB_SIDE)?.let { thumbs[f] = it } }
    }
    LaunchedEffect(sample.id, filter, intensity) {
        editor.preview(sample, filter, intensity, PREVIEW_SIDE)?.let { preview = it }
    }

    Column(modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().background(Color.Black).pointerInput(Unit) {
                detectTapGestures(onPress = {
                    comparing = true
                    tryAwaitRelease()
                    comparing = false
                })
            },
            contentAlignment = Alignment.Center,
        ) {
            val shown = if (comparing) original else preview ?: original
            when {
                shown != null -> Image(
                    shown,
                    contentDescription = if (comparing) "Image d'origine" else "Aperçu du filtre " + filter.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                failed -> Text("Ce fichier ne peut pas être lu.", color = Color.White)
                else -> CircularProgressIndicator()
            }
            Text(
                when {
                    comparing -> "Original"
                    photos.size > 1 -> "Aperçu sur le premier des ${photos.size} fichiers"
                    sample.isVideo -> "Aperçu sur une image de la vidéo"
                    else -> "Maintenez l'appui pour voir l'original"
                },
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(filter.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    filter.family.label + " · intensité ${(intensity * 100).roundToInt()} %",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val favorite = filter in settings.favoriteFilters
            IconButton(onClick = { controller.enrich.toggleFavorite(filter) }) {
                Icon(
                    if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (favorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Slider(value = intensity, onValueChange = { intensity = it }, modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(order, key = { it.name }) { f ->
                FilterThumb(f, thumbs[f], selected = f == filter) { filter = f }
            }
        }
        if (photos.any { it.isVideo }) {
            Text(
                "Chaque vidéo est réencodée en entier : cela peut prendre plusieurs minutes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { controller.enrich.prepareFilteredShare(photos, filter, intensity) { toShare = it } },
                enabled = !failed,
                modifier = Modifier.weight(1f),
            ) { Text("Partager") }
            Button(
                onClick = {
                    controller.enrich.saveFiltered(photos, filter, intensity) { controller.navigator.back() }
                },
                enabled = !failed && intensity > 0f,
                modifier = Modifier.weight(1.4f),
            ) { Text(if (photos.size == 1) "Enregistrer une copie" else Format.count(photos.size, "copie"), maxLines = 1) }
        }
    }
    toShare?.let { ShareSheet(controller, it, onDismiss = { toShare = null }) }
}

@Composable
private fun FilterThumb(filter: PhotoFilter, image: ImageBitmap?, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.width(76.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
                .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
        ) {
            if (image != null) Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(
            filter.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
