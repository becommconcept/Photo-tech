package com.becommconcept.phototech.ui.screens

import com.becommconcept.phototech.model.CompressionLevel
import com.becommconcept.phototech.model.VaultStatus
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.CleanupKind
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.domain.Tab
import com.becommconcept.phototech.model.AccessState
import com.becommconcept.phototech.ui.InfoCard
import com.becommconcept.phototech.ui.SectionTitle

@Composable
fun HomeScreen(controller: AppController, modifier: Modifier) {
    val state by controller.state.collectAsState()
    val settings by controller.settingsStore.settings.collectAsState()
    val access by controller.access.collectAsState()
    val vaultStatus by controller.enrich.vault.status.collectAsState()

    val exactBytes = state.exactGroups.sumOf { it.reclaimableBytes }
    val similarGroups = remember(state.similarGroups, settings.snoozedSimilar) { controller.visibleSimilarGroups(state) }
    val similarBytes = similarGroups.sumOf { it.reclaimableBytes }
    val screenshots = controller.oldScreenshots(state)
    val messaging = controller.messagingImages(state)
    val screenshotsBytes = screenshots.sumOf { it.sizeBytes }
    val messagingBytes = messaging.sumOf { it.sizeBytes }
    val heavyVideos = controller.heavyVideos(state)
    val reclaimable = exactBytes + similarBytes + screenshotsBytes

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (access == AccessState.PARTIAL) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Accès limité à quelques photos", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Pour trouver tous les doublons, autorisez l'accès à toutes les photos.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = controller.platform::requestPhotoAccess) { Text("Changer l'accès") }
                }
            }
        }

        val videoAccess by controller.videoAccess.collectAsState()
        if (!videoAccess) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Vidéos non affichées", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Photo-tech a accès à vos photos mais pas à vos vidéos, souvent les fichiers les plus lourds. " +
                            "Dans Autorisations, choisissez « Photos et vidéos », puis « Toujours tout autoriser ».",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = controller.platform::openAppSettings) { Text("Ouvrir les réglages") }
                }
            }
        }

        InfoCard(
            title = "Espace récupérable",
            value = Format.bytes(reclaimable),
            detail = Format.media(state.photos) + " · " + Format.bytes(state.totalBytes) + " au total",
            highlight = true,
            modifier = Modifier.fillMaxWidth(),
        )

        when {
            state.loading -> Progress("Lecture de la galerie…", null)
            state.analysisProgress != null -> Progress("Recherche des doublons…", state.analysisProgress)
            state.insightProgress != null -> Progress("Analyse des lieux, objets et textes…", state.insightProgress)
        }

        val memories = rememberMemories(controller, state).orEmpty()
        memories.firstOrNull()?.let { memory ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Souvenirs", Modifier.weight(1f))
                TextButton(onClick = { controller.navigator.push(Screen.Memories) }) { Text("Tout voir (${memories.size})") }
            }
            MemoryCard(memory) { controller.navigator.push(Screen.MemoryDetail(memory.key)) }
        }

        SectionTitle("À nettoyer")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard(
                CleanupKind.EXACT.title,
                Format.bytes(exactBytes),
                Format.count(state.exactGroups.size, "groupe"),
                Modifier.weight(1f),
                onClick = { controller.navigator.push(Screen.Cleanup(CleanupKind.EXACT)) },
            )
            InfoCard(
                CleanupKind.SIMILAR.title,
                Format.bytes(similarBytes),
                Format.count(similarGroups.size, "groupe"),
                Modifier.weight(1f),
                onClick = { controller.navigator.push(Screen.Cleanup(CleanupKind.SIMILAR)) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard(
                "Captures d'écran",
                Format.bytes(screenshotsBytes),
                Format.count(screenshots.size, "capture") + " de plus de ${settings.screenshotAgeDays} j",
                Modifier.weight(1f),
                onClick = { controller.navigator.push(Screen.Cleanup(CleanupKind.SCREENSHOTS)) },
            )
            InfoCard(
                "Messageries",
                Format.bytes(messagingBytes),
                Format.count(messaging.size, "fichier"),
                Modifier.weight(1f),
                onClick = { controller.navigator.push(Screen.Cleanup(CleanupKind.MESSAGING)) },
            )
        }

        val failed = remember(state.photos, state.quality, settings.keptFailed) { controller.enrich.failedPhotos(state) }
        val lighter = remember(state.photos) { controller.enrich.compressionCandidates(state, CompressionLevel.LIGHT, 365) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard(
                CleanupKind.FAILED.title,
                Format.bytes(failed.sumOf { it.first.sizeBytes }),
                Format.media(failed.map { it.first }) + " à vérifier",
                Modifier.weight(1f),
                onClick = { controller.navigator.push(Screen.Cleanup(CleanupKind.FAILED)) },
            )
            InfoCard(
                "Alléger",
                "≈ " + Format.bytes(lighter.sumOf { it.gain }),
                "sans rien supprimer",
                Modifier.weight(1f),
                onClick = { controller.navigator.push(Screen.Compress) },
            )
        }

        val videos = state.photos.filter { it.isVideo }
        if (videos.isNotEmpty()) {
            InfoCard(
                CleanupKind.HEAVY_VIDEOS.title,
                Format.bytes(heavyVideos.sumOf { it.sizeBytes }),
                Format.count(heavyVideos.size, "vidéo") + " de plus de 50 Mo · " +
                    Format.bytes(videos.sumOf { it.sizeBytes }) + " de vidéos au total",
                Modifier.fillMaxWidth(),
                onClick = { controller.navigator.push(Screen.Cleanup(CleanupKind.HEAVY_VIDEOS)) },
            )
        }

        Button(
            onClick = { controller.navigator.selectTab(Tab.SORT) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Lancer un tri rapide") }

        val tags by controller.tagStore.tags.collectAsState()
        val suggestions = remember(state.insights, state.photos, tags, settings.dismissedSuggestions) {
            controller.suggestions(state, tags)
        }
        if (suggestions.isNotEmpty()) {
            SectionTitle("À ranger")
            InfoCard(
                "Tags suggérés",
                Format.count(suggestions.size, "suggestion"),
                suggestions.take(3).joinToString(" · ") { it.tag },
                Modifier.fillMaxWidth(),
                onClick = { controller.navigator.push(Screen.Suggestions) },
            )
        }

        SectionTitle("Protéger")
        InfoCard(
            "Coffre privé",
            if (vaultStatus == VaultStatus.NOT_CREATED) "À créer" else "Verrouillé",
            "Papiers d'identité, photos et vidéos sensibles, chiffrés",
            Modifier.fillMaxWidth(),
            onClick = { controller.navigator.push(Screen.Vault) },
        )

        SectionTitle("Bilan")
        InfoCard(
            "Espace libéré depuis l'installation",
            Format.bytes(settings.freedBytes),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { controller.navigator.push(Screen.Trash) }, Modifier.weight(1f)) {
                Text("Corbeille")
            }
            OutlinedButton(onClick = { controller.refresh() }, Modifier.weight(1f)) { Text("Réanalyser") }
        }
    }
}

@Composable
private fun Progress(label: String, value: Float?) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
        else LinearProgressIndicator(progress = { value }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}
