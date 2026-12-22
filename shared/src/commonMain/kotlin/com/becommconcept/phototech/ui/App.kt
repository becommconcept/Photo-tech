package com.becommconcept.phototech.ui

import com.becommconcept.phototech.ui.screens.MemoriesScreen
import com.becommconcept.phototech.ui.screens.MemoryScreen
import com.becommconcept.phototech.ui.screens.SlideshowScreen
import com.becommconcept.phototech.ui.screens.FiltersScreen
import com.becommconcept.phototech.ui.screens.CompressScreen
import com.becommconcept.phototech.ui.screens.VaultScreen
import com.becommconcept.phototech.ui.screens.VaultViewerScreen
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.domain.Tab
import com.becommconcept.phototech.model.AccessState
import com.becommconcept.phototech.ui.screens.AlbumScreen
import com.becommconcept.phototech.ui.screens.AlbumsScreen
import com.becommconcept.phototech.ui.screens.SuggestionsScreen
import com.becommconcept.phototech.ui.screens.PeopleScreen
import com.becommconcept.phototech.ui.screens.PersonScreen
import com.becommconcept.phototech.ui.screens.TagPhotosScreen
import com.becommconcept.phototech.ui.screens.TagsScreen
import com.becommconcept.phototech.ui.screens.CleanupScreen
import com.becommconcept.phototech.ui.screens.FolderScreen
import com.becommconcept.phototech.ui.screens.HomeScreen
import com.becommconcept.phototech.ui.screens.MonthScreen
import com.becommconcept.phototech.ui.screens.OnboardingScreen
import com.becommconcept.phototech.ui.screens.SearchScreen
import com.becommconcept.phototech.ui.screens.SettingsScreen
import com.becommconcept.phototech.ui.screens.SortScreen
import com.becommconcept.phototech.ui.screens.TrashScreen
import com.becommconcept.phototech.ui.screens.ViewerScreen
import com.becommconcept.phototech.ui.theme.PhotoTechTheme

@Composable
fun PhotoTechApp(controller: AppController) {
    val settings by controller.settingsStore.settings.collectAsState()
    PhotoTechTheme(settings.themeMode, settings.accentIndex) {
        val access by controller.access.collectAsState()
        if (access == AccessState.NONE) {
            OnboardingScreen(onAllow = controller.platform::requestPhotoAccess)
        } else {
            MainScaffold(controller)
        }
    }
}

private fun Tab.icon(): ImageVector = when (this) {
    Tab.HOME -> Icons.Filled.Home
    Tab.SORT -> Icons.Filled.ThumbUp
    Tab.ALBUMS -> Icons.AutoMirrored.Filled.List
    Tab.SEARCH -> Icons.Filled.Search
}

private fun Screen.title(): String = when (this) {
    is Screen.Root -> if (tab == Tab.HOME) "Photo-tech" else tab.label
    Screen.Settings -> "Paramètres"
    Screen.Trash -> "Corbeille"
    is Screen.Cleanup -> kind.title
    is Screen.Month -> Format.monthYear(month, year)
    is Screen.Folder -> folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder }
    Screen.Tags -> "Répertoire des tags"
    Screen.Suggestions -> "Tags suggérés"
    Screen.People -> "Personnes"
    is Screen.PersonPhotos -> "Personne"
    is Screen.TagPhotos -> "Tag : " + tag
    is Screen.Album -> name
    Screen.Memories -> "Souvenirs"
    is Screen.MemoryDetail -> "Souvenir"
    is Screen.Filters -> "Filtres"
    Screen.Compress -> "Alléger"
    Screen.Vault -> "Coffre privé"
    is Screen.Slideshow, is Screen.VaultViewer -> ""
    is Screen.Viewer -> ""
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(controller: AppController) {
    val stack by controller.navigator.stack.collectAsState()
    val state by controller.state.collectAsState()
    val screen = stack.last()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            controller.consumeMessage()
        }
    }

    val busy by controller.enrich.busy.collectAsState()
    busy?.let { BusyDialog(it, onCancel = controller.enrich::cancel) }

    val rootTab = (screen as? Screen.Root)?.tab
    Scaffold(
        topBar = {
            if (screen !is Screen.Viewer && screen !is Screen.Slideshow && screen !is Screen.VaultViewer) {
                TopAppBar(
                    title = { Text(screen.title()) },
                    navigationIcon = {
                        if (rootTab == null) {
                            IconButton(onClick = { controller.navigator.back() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                            }
                        }
                    },
                    actions = {
                        if (rootTab != null) {
                            IconButton(onClick = { controller.navigator.push(Screen.Settings) }) {
                                Icon(Icons.Filled.Settings, contentDescription = "Paramètres")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(),
                )
            }
        },
        bottomBar = {
            if (rootTab != null) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == rootTab,
                            onClick = { controller.navigator.selectTab(tab) },
                            icon = { Icon(tab.icon(), contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (screen) {
            is Screen.Root -> when (screen.tab) {
                Tab.HOME -> HomeScreen(controller, modifier)
                Tab.SORT -> SortScreen(controller, modifier)
                Tab.ALBUMS -> AlbumsScreen(controller, modifier)
                Tab.SEARCH -> SearchScreen(controller, modifier)
            }
            Screen.Settings -> SettingsScreen(controller, modifier)
            Screen.Trash -> TrashScreen(controller, modifier)
            is Screen.Cleanup -> CleanupScreen(controller, screen.kind, modifier)
            is Screen.Month -> MonthScreen(controller, screen.year, screen.month, modifier)
            is Screen.Folder -> FolderScreen(controller, screen.folder, modifier)
            Screen.Tags -> TagsScreen(controller, modifier)
            Screen.Suggestions -> SuggestionsScreen(controller, modifier)
            Screen.People -> PeopleScreen(controller, modifier)
            is Screen.PersonPhotos -> PersonScreen(controller, screen.key, modifier)
            is Screen.TagPhotos -> TagPhotosScreen(controller, screen.tag, modifier)
            is Screen.Album -> AlbumScreen(controller, screen.name, modifier)
            Screen.Memories -> MemoriesScreen(controller, modifier)
            is Screen.MemoryDetail -> MemoryScreen(controller, screen.key, modifier)
            is Screen.Slideshow -> SlideshowScreen(controller, screen.title, screen.photoIds)
            is Screen.Filters -> FiltersScreen(controller, screen.photoIds, modifier)
            Screen.Compress -> CompressScreen(controller, modifier)
            Screen.Vault -> VaultScreen(controller, modifier)
            is Screen.VaultViewer -> VaultViewerScreen(controller, screen.itemIds, screen.startIndex)
            is Screen.Viewer -> ViewerScreen(controller, screen.photoIds, screen.startIndex)
        }
    }
}
