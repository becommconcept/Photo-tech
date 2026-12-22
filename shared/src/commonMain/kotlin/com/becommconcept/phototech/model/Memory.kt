package com.becommconcept.phototech.model

/** Un jour du calendrier, dans le fuseau du téléphone. */
data class Day(val year: Int, val month: Int, val day: Int)

enum class MemoryKind(val label: String) { ANNIVERSARY("Ce jour-là"), TRIP("Voyages"), EVENT("Événements") }

/** Album souvenir créé automatiquement. */
data class Memory(
    val kind: MemoryKind,
    /** Identifiant stable, pour retrouver le souvenir quand la galerie change. */
    val key: String,
    val title: String,
    val detail: String,
    /** Toutes les photos du souvenir, de la plus ancienne à la plus récente. */
    val photos: List<Photo>,
    /** Sélection des meilleures photos, pour la couverture et le diaporama. */
    val highlights: List<Photo>,
)
