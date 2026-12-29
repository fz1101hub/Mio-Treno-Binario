import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
}

// --- Testi: un solo file TSV per tutte le piattaforme -----------------------------------------
// testi/testi.tsv → codice Kotlin generato (enum Chiave + tabella). La build si ferma se manca una
// traduzione, se una chiave è doppia o se i segnaposto {0} {1} non coincidono tra le lingue.
val fileTesti = layout.projectDirectory.file("testi/testi.tsv")
val cartellaTestiGenerati = layout.buildDirectory.dir("generated/testi/kotlin")

val generaTesti = tasks.register("generaTesti") {
    description = "Genera Testi.kt da testi/testi.tsv e controlla che non manchino traduzioni"
    inputs.file(fileTesti)
    outputs.dir(cartellaTestiGenerati)
    val sorgente = fileTesti.asFile
    val destinazione = cartellaTestiGenerati.get().asFile
    doLast {
        GeneratoreTesti.genera(sorgente, destinazione)
    }
}

kotlin {
    // AGP 9: il target Android si configura qui (plugin com.android.kotlin.multiplatform.library).
    android {
        namespace = "it.miotreno.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    // JVM: solo per far girare i test velocemente su Linux.
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    val xcf = XCFramework("Shared")
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
        watchosArm64(),
        watchosDeviceArm64(),
        watchosSimulatorArm64(),
    ).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            xcf.add(this)
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generaTesti)
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        appleMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

// Fra le prove ce ne sono di fatte con le fonti vere (ViaggiaTreno, lefrecce.it): il risultato di stamattina non vale per adesso, quindi si rifanno sempre.
tasks.matching { it.name == "jvmTest" }.configureEach {
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("prova anche le fonti dal vivo") { true }
}
