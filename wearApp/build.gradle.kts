import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Rilascio: la CI passa versione e chiave di firma con variabili d'ambiente (vedi PUBBLICARE.md).
// Senza chiave la build di rilascio esce non firmata.
val chiaveFirma: String? = System.getenv("MIOTRENO_KEYSTORE")?.takeIf { it.isNotBlank() }
val numeroVersione: Int = System.getenv("MIOTRENO_VERSION_CODE")?.toIntOrNull() ?: 1
val nomeVersione: String = System.getenv("MIOTRENO_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "0.1.0"

android {
    namespace = "it.miotreno.wear"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // Stesso identificativo dell'app per telefono: così Wear OS le collega.
        applicationId = "it.miotreno.app"
        minSdk = libs.versions.wear.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // Stesso applicationId del telefono: il numero di versione deve essere diverso (Play Console).
        versionCode = 100_000 + numeroVersione
        versionName = nomeVersione
    }

    signingConfigs {
        if (chiaveFirma != null) {
            create("rilascio") {
                storeFile = file(chiaveFirma)
                storePassword = System.getenv("MIOTRENO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MIOTRENO_KEY_ALIAS")
                keyPassword = System.getenv("MIOTRENO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (chiaveFirma != null) signingConfig = signingConfigs.getByName("rilascio")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/*.kotlin_module", "META-INF/io.netty.versions.properties")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.wear.compose.material)
    implementation(libs.wear.compose.foundation)
    implementation(libs.play.services.wearable)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.complications.data.source.ktx)
    implementation(libs.concurrent.futures.ktx)
    debugImplementation(libs.compose.ui.tooling)
}
