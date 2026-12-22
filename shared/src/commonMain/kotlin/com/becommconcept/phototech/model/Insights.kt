package com.becommconcept.phototech.model

data class GeoPoint(val lat: Double, val lon: Double)

/** Nom d'un lieu, en français quand c'est possible. */
data class Place(val city: String?, val country: String?) {
    val label: String get() = listOfNotNull(city, country).joinToString(", ")
}

/** Ce que l'analyse a appris d'une photo. */
data class PhotoInsight(
    val location: GeoPoint? = null,
    val place: Place? = null,
    /** Contenus reconnus, en français (plage, chien, document…). */
    val labels: List<String> = emptyList(),
    /** Texte lu sur l'image, en minuscules. */
    val text: String = "",
    /** Visages détectés. */
    val faces: List<Face> = emptyList(),
) {
    /** Nombre de visages aux yeux fermés. */
    val closedEyes: Int get() = faces.count { it.eyesClosed == true }
}

enum class SuggestionKind(val label: String) {
    PLACE("Lieu"),
    TRIP("Voyage"),
    EVENT("Événement"),
    CONTENT("Contenu"),
}

/** Tag proposé à l'utilisateur pour un groupe de photos. */
data class TagSuggestion(
    val kind: SuggestionKind,
    val tag: String,
    val photoIds: List<Long>,
    /** Précision affichée sous le tag (dates, lieu…). */
    val detail: String,
) {
    val key: String get() = kind.name + ":" + tag
}
