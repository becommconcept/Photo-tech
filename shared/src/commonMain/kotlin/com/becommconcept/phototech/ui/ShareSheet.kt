package com.becommconcept.phototech.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.model.Photo

/** Options avant d'ouvrir le menu de partage d'Android (WhatsApp, Drive, Messages, réseaux…). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(controller: AppController, photos: List<Photo>, onDismiss: () -> Unit, albumName: String? = null) {
    var removeLocation by remember { mutableStateOf(true) }
    var reduced by remember { mutableStateOf(false) }
    val heavy = albumName != null || photos.size > 10 || photos.sumOf { it.sizeBytes } > 25L * 1024 * 1024
    val hasVideo = photos.any { it.isVideo }
    val targets = remember(heavy) { controller.platform.shareTargets(preferDrive = heavy, video = hasVideo) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                if (albumName != null) "Partager l'album « $albumName »" else "Partager " + Format.media(photos),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (heavy) {
                Text(
                    "Envoi lourd : choisissez Drive, puis créez un lien de partage depuis l'appli Drive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Retirer la position GPS", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Le destinataire ne saura pas où la prise de vue a eu lieu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = removeLocation, onCheckedChange = { removeLocation = it })
            }
            Text("Qualité", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Originale", "Réduite").forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = reduced == (i == 1),
                        onClick = { reduced = i == 1 },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(label) }
                }
            }
            Text(
                if (reduced) "Plus légère, idéale pour les messageries." +
                    if (hasVideo) " Vidéos en 720p : la préparation peut prendre plusieurs minutes." else ""
                else "Taille d'origine : " + Format.bytes(photos.sumOf { it.sizeBytes }) + ".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (targets.isNotEmpty()) {
                Text("Raccourcis", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    targets.forEach { t ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    controller.share(photos, removeLocation, reduced, t.key)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                        ) {
                            val icon = t.icon
                            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(44.dp))
                            else Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer))
                            Text(
                                t.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    repeat(5 - targets.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Button(
                onClick = {
                    controller.share(photos, removeLocation, reduced)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (targets.isEmpty()) "Choisir l'application" else "Autres applications") }
        }
    }
}
