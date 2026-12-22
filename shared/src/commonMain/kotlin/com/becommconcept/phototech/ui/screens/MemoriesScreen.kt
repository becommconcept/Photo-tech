package com.becommconcept.phototech.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.LibraryState
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.Memory
import com.becommconcept.phototech.model.MemoryKind
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.SectionTitle
import com.becommconcept.phototech.ui.LocalVideoPlayer
import com.becommconcept.phototech.ui.ShareSheet
import com.becommconcept.phototech.ui.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val SLIDE_MILLIS = 3500L

/** Une vidéo du diaporama est montrée jusqu'à sa fin, dans cette limite. */
private const val MAX_VIDEO_SLIDE_MILLIS = 10_000L

/** Souvenirs calculés hors de l'affichage ; null pendant le calcul. */
@Composable
fun rememberMemories(controller: AppController, state: LibraryState): List<Memory>? {
    val today = controller.platform.today()
    val result by produceState<List<Memory>?>(null, state.photos, state.insights, state.quality, state.similarGroups, today) {
        value = withContext(Dispatchers.Default) { controller.enrich.memories(state, today) }
    }
    return result
}

@Composable
fun MemoriesScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val memories = rememberMemories(controller, state) ?: return
    if (memories.isEmpty()) {
        EmptyState(
            if (state.insightProgress != null || state.analysisProgress != null) "Analyse en cours…" else "Pas encore de souvenir",
            "Vos photos prises à la même date les années passées, vos voyages et vos journées bien remplies apparaîtront ici.",
            modifier,
        )
        return
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MemoryKind.entries.forEach { kind ->
            val list = memories.filter { it.kind == kind }
            if (list.isNotEmpty()) {
                item(key = kind.name) { SectionTitle(kind.label) }
                items(list, key = { it.key }) { m ->
                    MemoryCard(m) { controller.navigator.push(Screen.MemoryDetail(m.key)) }
                }
            }
        }
    }
}

@Composable
fun MemoryCard(memory: Memory, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = (memory.highlights.firstOrNull { !it.isVideo } ?: memory.highlights.first()).uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .padding(start = 16.dp, end = 16.dp, top = 32.dp, bottom = 12.dp),
        ) {
            Text(memory.title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                memory.detail + " · " + Format.media(memory.photos),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun MemoryScreen(controller: AppController, key: String, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val memories = rememberMemories(controller, state) ?: return
    val memory = memories.firstOrNull { it.key == key }
    if (memory == null) {
        EmptyState("Souvenir introuvable", "Ses photos ont peut-être été supprimées.", modifier)
        return
    }
    var sharing by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        Text(memory.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 16.dp))
        Text(
            memory.detail + " · " + Format.media(memory.photos),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                controller.navigator.push(Screen.Slideshow(memory.title, memory.highlights.map { it.id }))
            }) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Diaporama", Modifier.padding(start = 4.dp))
            }
            TextButton(onClick = { controller.enrich.saveMemoryAsAlbum(memory) }) { Text("Créer un album") }
            IconButton(onClick = { sharing = true }) {
                Icon(Icons.Filled.Share, contentDescription = "Partager les meilleures photos")
            }
        }
        SelectableGrid(controller, memory.photos, Modifier.weight(1f))
    }
    if (sharing) ShareSheet(controller, memory.highlights, onDismiss = { sharing = false })
}

/** Diaporama en plein écran : un appui met en pause ou relance. */
@Composable
fun SlideshowScreen(controller: AppController, title: String, photoIds: List<Long>) {
    val state by controller.state.collectAsState()
    val photos = remember(state.photos, photoIds) { photoIds.mapNotNull { state.byId[it] } }
    if (photos.isEmpty()) {
        EmptyState("Aucune photo", "Ces photos ne sont plus dans la galerie.")
        return
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var paused by rememberSaveable { mutableStateOf(false) }
    val current = index.coerceAtMost(photos.lastIndex)
    LaunchedEffect(current, paused, photos.size) {
        if (paused) return@LaunchedEffect
        val slide = photos[current]
        delay(if (slide.isVideo) slide.durationMs.coerceIn(SLIDE_MILLIS, MAX_VIDEO_SLIDE_MILLIS) else SLIDE_MILLIS)
        if (current < photos.lastIndex) index = current + 1 else paused = true
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black).keepScreenOn().clickable(
            onClickLabel = if (paused) "Reprendre" else "Mettre en pause",
        ) {
            if (paused && current == photos.lastIndex) index = 0
            paused = !paused
        },
    ) {
        Crossfade(photos[current], animationSpec = tween(900)) { slide ->
            AsyncImage(model = slide.uri, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            // Si la vidéo n'est pas lisible, son image fixe reste affichée.
            if (slide.isVideo) {
                LocalVideoPlayer.current?.invoke(
                    VideoSource.Gallery(slide.uri), !paused && slide.id == photos[current].id, false, {}, Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.fillMaxWidth().safeDrawingPadding()) {
            LinearProgressIndicator(progress = { (current + 1f) / photos.size }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller.navigator.back() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = Color.White)
                }
                Column {
                    Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    val p = photos[current]
                    Text(
                        Format.date(p.day, p.month, p.year),
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (paused) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "En pause",
                tint = Color.White,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(16.dp),
            )
        }
    }
}
