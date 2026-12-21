package com.becommconcept.phototech.android

/** Traduction des objets reconnus par ML Kit retenus comme tags ; les autres sont ignorés. */
object Labels {
    private val FR = mapOf(
        "Beach" to "plage", "Sea" to "mer", "Lake" to "lac", "River" to "rivière", "Mountain" to "montagne",
        "Snow" to "neige", "Sunset" to "coucher de soleil", "Forest" to "forêt", "Flower" to "fleur",
        "Garden" to "jardin", "Waterfall" to "cascade", "Desert" to "désert",
        "Dog" to "chien", "Cat" to "chat", "Bird" to "oiseau", "Horse" to "cheval", "Fish" to "poisson",
        "Food" to "nourriture", "Cake" to "gâteau", "Pizza" to "pizza", "Bread" to "pain", "Wine" to "vin",
        "Cocktail" to "cocktail", "Coffee" to "café",
        "Baby" to "bébé", "Selfie" to "selfie", "Wedding" to "mariage", "Party" to "fête",
        "Concert" to "concert", "Christmas" to "noël", "Fireworks" to "feu d'artifice",
        "Car" to "voiture", "Bicycle" to "vélo", "Motorcycle" to "moto", "Boat" to "bateau", "Airplane" to "avion",
        "Train" to "train", "Bridge" to "pont", "Monument" to "monument", "Church" to "église",
        "Swimming" to "piscine", "Skiing" to "ski", "Surfboard" to "surf", "Stadium" to "stade",
        "Receipt" to "ticket", "Poster" to "affiche", "Menu" to "menu", "Paper" to "document",
    )

    fun french(label: String): String? = FR[label]
}
