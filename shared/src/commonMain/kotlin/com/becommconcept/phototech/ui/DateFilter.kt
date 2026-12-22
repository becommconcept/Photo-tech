package com.becommconcept.phototech.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.model.Photo

/** Période choisie : une année, ou un mois d'une année. */
data class DateFilter(val year: Int, val month: Int? = null) {
    val label: String get() = if (month == null) "$year" else Format.monthYear(month, year)
    fun matches(p: Photo) = p.year == year && (month == null || p.month == month)
}

/** Choix d'une année puis, si on veut, d'un mois, parmi les périodes où il y a des photos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DateFilterDialog(
    photos: List<Photo>,
    current: DateFilter?,
    onDismiss: () -> Unit,
    onPick: (DateFilter?) -> Unit,
) {
    val years = remember(photos) { photos.groupBy { it.year }.mapValues { (_, l) -> l.map { it.month }.distinct().sorted() } }
    var year by remember { mutableStateOf(current?.year) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filtrer par date") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("Année", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    years.keys.sortedDescending().forEach { y ->
                        FilterChip(selected = year == y, onClick = { year = y }, label = { Text("$y") })
                    }
                }
                year?.let { y ->
                    Text("Mois (facultatif)", style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = false, onClick = { onPick(DateFilter(y)) }, label = { Text("Toute l'année") })
                        years[y].orEmpty().forEach { m ->
                            FilterChip(
                                selected = current?.year == y && current.month == m,
                                onClick = { onPick(DateFilter(y, m)) },
                                label = { Text(Format.monthName(m)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { year?.let { onPick(DateFilter(it)) } }, enabled = year != null) { Text("Valider") } },
        dismissButton = { TextButton(onClick = { onPick(null) }) { Text("Toutes les dates") } },
    )
}
