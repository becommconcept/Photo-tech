package com.becommconcept.phototech.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.Busy

/** Progression d'une opération longue ; l'application doit rester ouverte jusqu'à la fin. */
@Composable
fun BusyDialog(busy: Busy, onCancel: () -> Unit) {
    AlertDialog(
        // Ni un appui à côté ni le bouton Retour n'interrompent l'opération : seul « Annuler » le fait.
        onDismissRequest = {},
        title = { Text(busy.label) },
        text = {
            // Un écran éteint suspendrait l'opération, et refermerait le coffre.
            Column(Modifier.keepScreenOn(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (busy.total > 1 || busy.part > 0f) {
                    LinearProgressIndicator(
                        progress = { (busy.done + busy.part) / busy.total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (busy.total > 1) Text("${(busy.done + 1).coerceAtMost(busy.total)} sur ${busy.total}")
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text("Gardez l'application ouverte jusqu'à la fin.")
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text("Annuler") } },
    )
}
