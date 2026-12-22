plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// Numéro de version = nombre de commits : il augmente à chaque modification,
// identique en local et dans GitHub Actions, donc chaque APK s'installe par-dessus la précédente.
val buildNumber = providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
    .standardOutput.asText.get().trim().toIntOrNull() ?: 1

android {
    namespace = "com.becommconcept.phototech"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "com.becommconcept.phototech"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        // Téléphones uniquement (ARM) : divise par deux la taille de l'APK (bibliothèques ML Kit).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        // Clé fixe, versionnée dans le dépôt : chaque APK produit par GitHub Actions
        // porte la même signature, donc les mises à jour s'installent par-dessus
        // l'ancienne version sans la désinstaller. À remplacer par une vraie clé
        // (gardée secrète) avant toute publication sur le Play Store.
        create("fixed") {
            storeFile = file("keystore/phototech-debug.jks")
            storePassword = "android"
            keyAlias = "phototech"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            // R8 : retire le code inutilisé (APK environ 5 fois plus légère).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // Le modèle de visages est lu directement depuis l'APK (mappé en mémoire).
        noCompress += "tflite"
    }

    packaging {
        // Bibliothèques natives compressées dans l'APK : téléchargement plus léger.
        jniLibs.useLegacyPackaging = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric télécharge Android lui-même : même miroir que dans settings.gradle.kts.
            it.systemProperty("robolectric.dependency.repo.id", "maven-central-mirror")
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work)
    implementation(libs.androidx.exifinterface)
    implementation(libs.mlkit.text)
    implementation(libs.mlkit.labels)
    implementation(libs.osmdroid)
    implementation(libs.mlkit.faces)
    implementation(libs.litert)
    implementation(libs.coil.video)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.inspector)
    implementation(libs.media3.container)
    implementation(libs.coil.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
