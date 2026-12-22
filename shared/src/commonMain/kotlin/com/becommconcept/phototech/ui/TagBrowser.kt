package com.becommconcept.phototech.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.TagOrder
import com.becommconcept.phototech.domain.TagStat
import com.becommconcept.phototech.domain.sortedBy

/** Nuage de tags avec recherche et tri (récents, plus utilisés, nom). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagBrowser(stats: List<TagStat>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    var find by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(TagOrder.RECENT) }
    val shown = remember(stats, find, order) {
        val f = find.trim().lowercase()
        stats.filter { f.isEmpty() || f in it.tag }.sortedBy(order)
    }
    Column(modifier) {
        if (stats.size > 6) {
            OutlinedTextField(
                value = find,
                onValueChange = { find = it },
                singleLine = true,
                placeholder = { Text("Trouver un tag") },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TagOrder.entries.forEach { o ->
                FilterChip(selected = order == o, onClick = { order = o }, label = { Text(o.label) })
            }
        }
        if (shown.isEmpty()) {
            Text(
                "Aucun tag ne contient « $find ».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { s ->
                val detail = if (order == TagOrder.RECENT) Format.monthName(s.latest.month) + " " + s.latest.year
                else "${s.count}"
                SuggestionChip(onClick = { onPick(s.tag) }, label = { Text("${s.tag} · $detail") })
            }
        }
    }
}
