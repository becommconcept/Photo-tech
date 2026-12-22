package com.becommconcept.phototech.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class Tab(val label: String) { HOME("Accueil"), SORT("Trier"), ALBUMS("Albums"), SEARCH("Chercher") }

enum class CleanupKind(val title: String) {
    EXACT("Doublons"),
    SIMILAR("Photos similaires"),
    SCREENSHOTS("Captures d'écran"),
    MESSAGING("Images de messageries"),
    HEAVY_VIDEOS("Vidéos lourdes"),
    FAILED("Photos ratées"),
}

sealed interface Screen {
    data class Root(val tab: Tab) : Screen
    data object Settings : Screen
    data object Trash : Screen
    data class Cleanup(val kind: CleanupKind) : Screen
    data class Month(val year: Int, val month: Int) : Screen
    data class Folder(val folder: String) : Screen
    data object Tags : Screen
    data object Suggestions : Screen
    data object People : Screen
    data class PersonPhotos(val key: String) : Screen
    data class TagPhotos(val tag: String) : Screen
    data class Album(val name: String) : Screen
    data object Memories : Screen
    data class MemoryDetail(val key: String) : Screen
    data class Slideshow(val title: String, val photoIds: List<Long>) : Screen
    data class Filters(val photoIds: List<Long>) : Screen
    data object Compress : Screen
    data object Vault : Screen
    data class VaultViewer(val itemIds: List<String>, val startIndex: Int) : Screen
    data class Viewer(val photoIds: List<Long>, val startIndex: Int) : Screen
}

class Navigator {
    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Root(Tab.HOME)))
    val stack: StateFlow<List<Screen>> = _stack

    val current: Screen get() = _stack.value.last()

    fun selectTab(tab: Tab) {
        _stack.value = listOf(Screen.Root(tab))
    }

    fun push(screen: Screen) {
        _stack.update { it + screen }
    }

    /** Renvoie false quand il n'y a plus rien à dépiler (l'appli peut alors se fermer). */
    fun back(): Boolean {
        val s = _stack.value
        return when {
            s.size > 1 -> { _stack.value = s.dropLast(1); true }
            s.last() != Screen.Root(Tab.HOME) -> { _stack.value = listOf(Screen.Root(Tab.HOME)); true }
            else -> false
        }
    }
}
