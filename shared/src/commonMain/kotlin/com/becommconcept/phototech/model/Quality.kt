package com.becommconcept.phototech.model

/** Mesures d'une photo, calculées sur une version réduite (512 px environ). */
data class PhotoQuality(
    /** Netteté de la zone la plus nette (variance du laplacien) : plus c'est grand, plus c'est net. */
    val sharpness: Float,
    /** Luminosité moyenne, de 0 (noir) à 255 (blanc). */
    val brightness: Float,
    /** Écart-type de la luminosité : proche de 0 pour une image unie. */
    val contrast: Float,
    /** Luminosité sous laquelle se trouvent 5 % des pixels. */
    val low: Int,
    /** Luminosité sous laquelle se trouvent 95 % des pixels. */
    val high: Int,
)

/** Raison pour laquelle une photo semble ratée. */
enum class Flaw(val label: String) {
    BLURRY("Floues"),
    DARK("Trop sombres"),
    BRIGHT("Surexposées"),
    ACCIDENTAL("Prises par erreur"),
}
