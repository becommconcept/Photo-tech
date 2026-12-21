package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun OnboardingScreen(onAllow: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Photo-tech", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Libérez de la place et retrouvez une galerie rangée.", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(24.dp))
            Bullet("Repère les doublons et les photos presque identiques.")
            Bullet("Propose de supprimer les vieilles captures d'écran et les images reçues par messagerie.")
            Bullet("Trie vos photos une par une, d'un simple geste.")
            Bullet("Tout est analysé sur le téléphone : aucune photo n'est envoyée sur internet.")
            Spacer(Modifier.height(32.dp))
            Text(
                "Pour commencer, Photo-tech a besoin d'accéder à vos photos. " +
                    "Les suppressions passent par la corbeille d'Android et restent récupérables 30 jours.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Autoriser l'accès aux photos")
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Text("•  $text", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
}
