package com.becommconcept.phototech.model

/** Métadonnées lues dans le fichier d'une photo ou d'une vidéo. Une information absente du fichier vaut null. */
data class MediaDetails(
    /** Date et heure de prise de vue inscrites dans le fichier. */
    val takenAt: LocalMoment? = null,
    /** Date et heure connues de la galerie, à défaut de [takenAt]. */
    val galleryDate: LocalMoment? = null,
    val location: GeoPoint? = null,
    val place: Place? = null,
    /** Faux si l'utilisateur n'a pas autorisé l'accès aux positions : on ne sait pas si le fichier en contient une. */
    val locationAllowed: Boolean = true,
    val make: String? = null,
    val model: String? = null,
    val lens: String? = null,
    /** Ouverture : 1,8 pour f/1,8. */
    val aperture: Double? = null,
    val exposureSeconds: Double? = null,
    val iso: Int? = null,
    val focalMm: Double? = null,
    val focal35Mm: Int? = null,
    val flashFired: Boolean? = null,
    /** Type du format d'image d'une vidéo, par exemple « video/hevc ». */
    val videoCodec: String? = null,
    val hdr: Boolean = false,
    val framesPerSecond: Double? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
)

/** Date et heure telles qu'on les lisait sur place, sans fuseau horaire. */
data class LocalMoment(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int)
