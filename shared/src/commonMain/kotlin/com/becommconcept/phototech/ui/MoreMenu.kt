package com.becommconcept.phototech.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.Photo

/** Bouton « ⋮ » : actions moins courantes sur une photo ouverte ou une sélection. */
@Composable
fun MoreMenu(
    controller: AppController,
    photos: List<Photo>,
    tint: Color = LocalContentColor.current,
    onAlbum: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val images = photos.filter { !it.isVideo }

    @Composable
    fun Item(label: String, action: () -> Unit) = DropdownMenuItem(
        text = { Text(label) },
        onClick = {
            open = false
            action()
        },
    )

    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Plus d'actions", tint = tint)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onAlbum != null) Item("Ranger dans un album", onAlbum)
            if (images.isNotEmpty()) {
                Item("Appliquer un filtre") { controller.navigator.push(Screen.Filters(images.map { it.id })) }
                Item("Mettre dans le coffre") { controller.enrich.requestVault(images) }
            }
            Item("Sauvegarder (archive ZIP)") { controller.enrich.backup(photos, thenTrash = false) }
        }
    }
}
