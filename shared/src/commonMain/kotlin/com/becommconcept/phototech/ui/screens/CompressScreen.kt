package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.CompressionPreview
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.Photo
import com.becommconcept.phototech.ui.BottomActionBar
import com.becommconcept.phototech.ui.ConfirmDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PhotoGrid
import kotlin.math.roundToInt

private val AGES = listOf(0 to "Toutes", 180 to "Plus de 6 mois", 365 to "Plus d'un an", 730 to "Plus de 2 ans")

/** Allège les photos et vidéos anciennes sans rien supprimer de la galerie. */
@Composable
fun CompressScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    var level by rememberSaveable { mutableStateOf(CompressionLevel.LIGHT) }
    var age by rememberSaveable { mutableIntStateOf(365) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var previewing by remember { mutableStateOf<Photo?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val candidates = remember(state.photos, level, age) { controller.enrich.compressionCandidates(state, level, age) }
    val gains = remember(candidates) { candidates.associate { it.photo.id to it.gain } }
    val photos = remember(candidates) { candidates.map { it.photo } }
    val selection = photos.filter { it.id in selected }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompressionLevel.entries.forEach { l -> FilterChip(level == l, { level = l }, { Text(l.label) }) }
        }
        Text(
            level.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AGES.forEach { (days, label) -> FilterChip(age == days, { age = days }, { Text(label) }) }
        }
        if (photos.isEmpty()) {
            EmptyState(
                "Rien à alléger",
                "Aucune photo ou vidéo de cette période ne ferait gagner assez de place. Essayez une autre période ou la compression forte.",
                Modifier.weight(1f),
            )
            return@Column
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Format.count(photos.size, "fichier") + " · environ " + Format.bytes(gains.values.sum()) + " à gagner",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                selected = if (selection.size == photos.size) emptySet() else photos.map { it.id }.toSet()
            }) { Text(if (selection.size == photos.size) "Tout décocher" else "Tout cocher") }
        }
        PhotoGrid(
            photos,
            modifier = Modifier.weight(1f),
            selected = selected,
            badge = { p -> "−" + Format.bytes(gains[p.id] ?: 0) },
            onClick = { _, p -> selected = if (p.id in selected) selected - p.id else selected + p.id },
            onLongClick = { p -> controller.navigator.push(Screen.Viewer(photos.map { it.id }, photos.indexOf(p))) },
        )
        BottomActionBar {
            Text(
                Format.count(selection.size, "fichier") + "\n≈ " + Format.bytes(selection.sumOf { gains[it.id] ?: 0 }),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            val sample = selection.firstOrNull { !it.isVideo }
            TextButton(onClick = { previewing = sample }, enabled = sample != null) { Text("Aperçu") }
            Button(onClick = { confirming = true }, enabled = selection.isNotEmpty()) { Text("Alléger") }
        }
    }
    previewing?.let { ComparePreview(controller, it, level, onDismiss = { previewing = null }) }
    if (confirming) {
        ConfirmDialog(
            title = "Alléger " + Format.count(selection.size, "fichier") + " ?",
            body = "Une version allégée prend la place de chaque original, avec sa date, son lieu, ses tags et ses albums. " +
                "Les originaux vont dans la corbeille, où vous pouvez les récupérer pendant 30 jours. " +
                "La place est vraiment gagnée quand la corbeille est vidée." +
                (if (selection.any { it.isVideo }) " Les vidéos peuvent prendre plusieurs minutes." else ""),
            confirmLabel = "Alléger",
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                controller.enrich.compress(selection, level)
                selected = emptySet()
            },
        )
    }
}

/** Avant à gauche, après à droite : on déplace la séparation avec le doigt. */
@Composable
private fun ComparePreview(controller: AppController, photo: Photo, level: CompressionLevel, onDismiss: () -> Unit) {
    var preview by remember { mutableStateOf<CompressionPreview?>(null) }
    var failed by remember { mutableStateOf(false) }
    var split by remember { mutableFloatStateOf(0.5f) }
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(photo.id, level) {
        preview = controller.enrich.editor.compressionPreview(photo, level)
        failed = preview == null
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val p = preview
                when {
                    p != null -> Canvas(
                        Modifier.fillMaxSize().pointerInput(Unit) {
                            detectHorizontalDragGestures { change, _ ->
                                split = (change.position.x / size.width).coerceIn(0f, 1f)
                            }
                        },
                    ) {
                        val fit = minOf(size.width / p.before.width, size.height / p.before.height) * if (zoomed) 3f else 1f
                        // Même cadre pour les deux images, même si la seconde a une définition plus faible.
                        val target = IntSize((p.before.width * fit).roundToInt(), (p.before.height * fit).roundToInt())
                        val offset = IntOffset(((size.width - target.width) / 2).roundToInt(), ((size.height - target.height) / 2).roundToInt())
                        val x = size.width * split
                        clipRect(right = x) {
                            drawImage(p.before, dstOffset = offset, dstSize = target, filterQuality = FilterQuality.Medium)
                        }
                        clipRect(left = x) {
                            drawImage(p.after, dstOffset = offset, dstSize = target, filterQuality = FilterQuality.Medium)
                        }
                        drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                        drawCircle(Color.White, radius = 14.dp.toPx(), center = Offset(x, size.height / 2))
                    }
                    failed -> Text("L'aperçu n'a pas pu être créé.", color = Color.White)
                    else -> CircularProgressIndicator()
                }
            }
            preview?.let { p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Avant : " + Format.bytes(p.beforeBytes), color = Color.White, modifier = Modifier.weight(1f))
                    Text("Après : " + Format.bytes(p.afterBytes), color = Color.White)
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { zoomed = !zoomed }) { Text(if (zoomed) "Vue entière" else "Zoomer × 3") }
                TextButton(onClick = onDismiss) { Text("Fermer") }
            }
        }
    }
}
