package com.becommconcept.phototech.model

enum class FilterFamily(val label: String) {
    MONO("Noir et blanc"),
    RETRO("Rétro"),
    COLOR("Couleur"),
    MOOD("Ambiance"),
}

/** Les 20 filtres photo. Leur réglage est dans FilterEngine. */
enum class PhotoFilter(val label: String, val family: FilterFamily) {
    MONO("Noir et blanc", FilterFamily.MONO),
    MONO_CONTRAST("Monochrome contrasté", FilterFamily.MONO),
    MONO_BLUE("Monochrome bleu", FilterFamily.MONO),
    SEPIA("Sépia", FilterFamily.RETRO),
    VINTAGE("Vintage", FilterFamily.RETRO),
    POLAROID("Polaroid", FilterFamily.RETRO),
    FILM("Film argentique", FilterFamily.RETRO),
    SEVENTIES("Rétro années 70", FilterFamily.RETRO),
    WARM("Chaud", FilterFamily.COLOR),
    COOL("Froid", FilterFamily.COLOR),
    VIVID("Éclatant", FilterFamily.COLOR),
    PASTEL("Pastel", FilterFamily.COLOR),
    SUNSET("Coucher de soleil", FilterFamily.COLOR),
    NEON("Néon", FilterFamily.COLOR),
    DRAMATIC("Dramatique", FilterFamily.MOOD),
    CINEMA("Cinéma", FilterFamily.MOOD),
    MATTE("Mat", FilterFamily.MOOD),
    BRIGHT("Lumineux", FilterFamily.MOOD),
    VIGNETTE("Vignette", FilterFamily.MOOD),
    HDR("HDR", FilterFamily.MOOD),
}
