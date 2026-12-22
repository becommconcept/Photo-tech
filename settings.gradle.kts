rootProject.name = "PhotoTech"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        // Miroir officiel de Maven Central chez Google, essayé en premier : Maven Central
        // refuse parfois les machines partagées de GitHub Actions (erreur 429).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        // Miroir officiel de Maven Central chez Google, essayé en premier : Maven Central
        // refuse parfois les machines partagées de GitHub Actions (erreur 429).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

include(":shared")
include(":androidApp")
