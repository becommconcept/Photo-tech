package com.becommconcept.phototech.ui

import androidx.compose.foundation.layout.Arrangement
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
fun ShareSheet(controller: AppController, photos: List<Photo>, onDismiss: () -> Unit) {
    var removeLocation by remember { mutableStateOf(true) }
    var reduced by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Partager " + Format.count(photos.size, "photo"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Retirer la position GPS", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Le destinataire ne saura pas où la photo a été prise.",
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
                if (reduced) "Plus légère, idéale pour les messageries."
                else "Taille d'origine : " + Format.bytes(photos.sumOf { it.sizeBytes }) + ".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    controller.share(photos, removeLocation, reduced)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Choisir l'application") }
        }
    }
}
