plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// Numéro de version : fourni par GitHub Actions (numéro du build), 1 en local.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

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
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
    implementation(libs.kotlinx.coroutines.android)
}
