import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Rilascio: la CI passa versione e chiave di firma con variabili d'ambiente (vedi PUBBLICARE.md).
// Senza chiave la build di rilascio esce non firmata.
val chiaveFirma: String? = System.getenv("MIOTRENO_KEYSTORE")?.takeIf { it.isNotBlank() }
val numeroVersione: Int = System.getenv("MIOTRENO_VERSION_CODE")?.toIntOrNull() ?: 1
val nomeVersione: String = System.getenv("MIOTRENO_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "0.1.0"

android {
    namespace = "it.miotreno.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "it.miotreno.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = numeroVersione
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
        buildConfig = true
    }
    testOptions {
        unitTests {
            // Le schermate disegnate con Robolectric per confrontarle con le tavole (vedi SchermateTest).
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.maxHeapSize = "2g"
            }
        }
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
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.play.services.wearable)
    implementation(libs.glance.appwidget)
    implementation(libs.car.app)
    // Il codice QR di «Allinea»: disegnarlo e inquadrarlo (Apache 2.0).
    implementation(libs.zxing.core)
    implementation(libs.zxing.android)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.junit)
}
