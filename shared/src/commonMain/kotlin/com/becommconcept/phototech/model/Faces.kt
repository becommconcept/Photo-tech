package com.becommconcept.phototech.model

/** Un visage détecté sur une photo, avec son empreinte (512 valeurs sur un octet, vecteur normé). */
class Face(
    val photoId: Long,
    val index: Int,
    /** Vignette du visage (fichier local). */
    val thumbUri: String,
    val embedding: ByteArray,
    /** Yeux fermés (true), ouverts (false) ou inconnu (null). */
    val eyesClosed: Boolean? = null,
) {
    val key: String get() = "$photoId:$index"
}

/** Une personne : un groupe de visages qui se ressemblent, nommé ou non. */
data class Person(
    /** Identifiant d'affichage : le nom, ou la clé du premier visage pour une personne sans nom. */
    val key: String,
    val name: String?,
    val faces: List<Face>,
) {
    val photoIds: List<Long> get() = faces.map { it.photoId }.distinct()
    val cover: Face get() = faces.first()
}
