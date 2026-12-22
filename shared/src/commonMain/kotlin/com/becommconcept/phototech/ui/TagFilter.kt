package com.becommconcept.phototech.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.model.Photo

/** Filtre d'une liste de photos selon leurs tags. */
sealed interface TagFilter {
    data object All : TagFilter
    data object Untagged : TagFilter
    data class WithTag(val tag: String) : TagFilter
}

fun List<Photo>.filterByTag(filter: TagFilter, tags: Map<Long, Set<String>>): List<Photo> = when (filter) {
    TagFilter.All -> this
    TagFilter.Untagged -> filter { tags[it.id].isNullOrEmpty() }
    is TagFilter.WithTag -> filter { filter.tag in tags[it.id].orEmpty() }
}

/** Filtre d'une liste selon le type de fichier. */
enum class MediaFilter(val label: String) { ALL("Photos et vidéos"), PHOTOS("Photos"), VIDEOS("Vidéos") }

fun List<Photo>.filterByMedia(filter: MediaFilter): List<Photo> = when (filter) {
    MediaFilter.ALL -> this
    MediaFilter.PHOTOS -> filter { !it.isVideo }
    MediaFilter.VIDEOS -> filter { it.isVideo }
}

/** Choix « Photos » ou « Vidéos » ; un second appui revient à tout. Masqué si la liste n'a qu'un seul type de fichier. */
@Composable
fun MediaFilterChips(photos: List<Photo>, filter: MediaFilter, onChange: (MediaFilter) -> Unit) {
    val mixed = remember(photos) { photos.any { it.isVideo } && photos.any { !it.isVideo } }
    if (!mixed && filter == MediaFilter.ALL) return
    listOf(MediaFilter.PHOTOS, MediaFilter.VIDEOS).forEach { f ->
        FilterChip(
            selected = filter == f,
            onClick = { onChange(if (filter == f) MediaFilter.ALL else f) },
            label = { Text(f.label) },
        )
    }
}

/** Barre de filtres : Tout, Sans tag, ou un tag choisi dans la liste. */
@Composable
fun TagFilterBar(
    controller: AppController,
    filter: TagFilter,
    onChange: (TagFilter) -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
) {
    val tags by controller.tagStore.tags.collectAsState()
    val state by controller.state.collectAsState()
    var picking by remember { mutableStateOf(false) }
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        FilterChip(selected = filter == TagFilter.All, onClick = { onChange(TagFilter.All) }, label = { Text("Tout") })
        FilterChip(
            selected = filter == TagFilter.Untagged,
            onClick = { onChange(TagFilter.Untagged) },
            label = { Text("Sans tag") },
        )
        FilterChip(
            selected = filter is TagFilter.WithTag,
            onClick = { picking = true },
            label = { Text(if (filter is TagFilter.WithTag) "Tag : " + filter.tag else "Avec le tag…") },
        )
        trailing()
    }
    if (picking) {
        val existing = controller.allTags(tags, state.photos).map { it.first }
        TagDialog(
            photoCount = 0,
            existing = existing,
            title = "Filtrer par tag",
            confirmLabel = "Filtrer",
            onDismiss = { picking = false },
            onConfirm = { tag ->
                picking = false
                onChange(TagFilter.WithTag(tag))
            },
        )
    }
}
