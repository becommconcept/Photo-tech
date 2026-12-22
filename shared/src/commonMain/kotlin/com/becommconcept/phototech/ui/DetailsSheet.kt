package com.becommconcept.phototech.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.DetailSection
import com.becommconcept.phototech.domain.DetailsFormatter
import com.becommconcept.phototech.model.MediaDetails
import com.becommconcept.phototech.model.Photo

/** Métadonnées d'une photo ou d'une vidéo, lues seulement à l'ouverture de ce panneau. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsSheet(controller: AppController, photo: Photo, onDismiss: () -> Unit) {
    val details by produceState<MediaDetails?>(null, photo.id) { value = controller.library.details(photo) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        DetailsContent(details?.let { DetailsFormatter.sections(photo, it) })
    }
}

/** [sections] vaut null pendant la lecture du fichier. */
@Composable
fun DetailsContent(sections: List<DetailSection>?) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Informations", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (sections == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        sections?.forEach { section ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(section.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                section.rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            row.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(0.4f),
                        )
                        SelectionContainer(Modifier.weight(0.6f)) {
                            Text(row.value, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                section.note?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
