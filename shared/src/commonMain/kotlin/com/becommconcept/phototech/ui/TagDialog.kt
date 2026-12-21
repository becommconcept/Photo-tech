package com.becommconcept.phototech.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.AppController

/**
 * Saisie d'un tag, avec auto-complétion sur les tags déjà utilisés.
 * [existing] : tags connus, les plus utilisés d'abord.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagDialog(
    photoCount: Int,
    existing: List<String>,
    onDismiss: () -> Unit,
    title: String? = null,
    confirmLabel: String = "Ajouter",
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val typed = AppController.normalizeTag(text)
    val suggestions = existing.filter { typed.isEmpty() || (it.contains(typed) && it != typed) }.take(30)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: if (photoCount > 1) "Taguer $photoCount photos" else "Ajouter un tag") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("Ex. : vacances, Espagne 2026, factures") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (typed.isNotEmpty()) onConfirm(typed) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (suggestions.isNotEmpty()) {
                    Text(
                        "Tags existants",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { tag ->
                            SuggestionChip(onClick = { onConfirm(tag) }, label = { Text(tag) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(typed) }, enabled = typed.isNotEmpty()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
