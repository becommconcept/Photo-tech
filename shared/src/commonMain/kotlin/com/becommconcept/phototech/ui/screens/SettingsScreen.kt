package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.model.ReminderFrequency
import com.becommconcept.phototech.model.SimilarityLevel
import com.becommconcept.phototech.model.ThemeMode
import com.becommconcept.phototech.ui.SectionTitle
import com.becommconcept.phototech.ui.theme.Accents

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(controller: AppController, modifier: Modifier) {
    val settings by controller.settingsStore.settings.collectAsState()
    val store = controller.settingsStore
    val dark = MaterialTheme.colorScheme.background.luminanceApprox() < 0.5f

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionTitle("Apparence")
        Text("Thème", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { store.update { it.copy(themeMode = mode) } },
                    label = { Text(mode.label) },
                )
            }
        }
        Text("Couleur d'accent : " + Accents[settings.accentIndex].name, style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Accents.forEachIndexed { i, accent ->
                val color = if (dark) accent.onDark else accent.onLight
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (i == settings.accentIndex) 3.dp else 0.dp,
                            color = MaterialTheme.colorScheme.onBackground,
                            shape = CircleShape,
                        )
                        .clickable { store.update { it.copy(accentIndex = i) } },
                    contentAlignment = Alignment.Center,
                ) {
                    if (i == settings.accentIndex) {
                        Icon(Icons.Filled.Check, contentDescription = accent.name + ", choisie",
                            tint = if (dark) Color(0xFF101114) else Color.White)
                    }
                }
            }
        }

        SectionTitle("Rappels de rangement")
        Text(
            "Une notification vous indique combien de nouvelles photos et de captures attendent un tri.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReminderFrequency.entries.forEach { f ->
                FilterChip(
                    selected = settings.reminder == f,
                    onClick = {
                        store.update { it.copy(reminder = f) }
                        controller.platform.applyReminders(store.settings.value)
                    },
                    label = { Text(f.label) },
                )
            }
        }

        SectionTitle("Nettoyage")
        Text("Proposer les captures d'écran de plus de :", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 30, 90, 365).forEach { days ->
                FilterChip(
                    selected = settings.screenshotAgeDays == days,
                    onClick = { store.update { it.copy(screenshotAgeDays = days) } },
                    label = { Text(if (days == 365) "1 an" else "$days jours") },
                )
            }
        }
        Text("Ressemblance des photos similaires :", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SimilarityLevel.entries.forEach { level ->
                FilterChip(
                    selected = settings.similarity == level,
                    onClick = {
                        store.update { it.copy(similarity = level) }
                        controller.refresh()
                    },
                    label = { Text(level.label) },
                )
            }
        }

        if (controller.platform.supportsManageMedia) {
            SectionTitle("Suppression")
            Text(
                if (controller.platform.canManageMedia())
                    "Photo-tech peut mettre des photos à la corbeille sans confirmation d'Android à chaque fois."
                else
                    "Android demande une confirmation à chaque suppression. Vous pouvez autoriser Photo-tech à gérer " +
                        "les fichiers multimédias pour l'éviter. Les photos passent toujours par la corbeille.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = controller.platform::openManageMediaSettings) {
                Text("Gérer l'autorisation")
            }
        }

        SectionTitle("Tri rapide")
        OutlinedButton(onClick = controller::resetReviewed) { Text("Revoir toutes les photos depuis le début") }

        SectionTitle("Sauvegarde")
        Text(
            "Enregistrez vos tags, albums et règles dans un fichier (sur le téléphone, Drive…) " +
                "pour les retrouver après une réinstallation ou sur un autre téléphone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = controller::exportBackup) { Text("Exporter") }
            OutlinedButton(onClick = controller::importBackup) { Text("Importer") }
        }

        SectionTitle("À propos")
        Text(
            "Photo-tech " + controller.platform.appVersion +
                "\nLes photos sont analysées sur le téléphone et ne sont jamais envoyées sur internet. " +
                "Seules les coordonnées GPS sont transmises au service de Google pour obtenir le nom des lieux, " +
                "et la carte charge les fonds OpenStreetMap de la zone affichée.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        )
    }
}

private fun Color.luminanceApprox(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
