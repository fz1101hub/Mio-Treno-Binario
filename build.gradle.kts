import com.android.build.api.variant.ApplicationAndroidComponentsExtension

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
}

// Le versioni da pubblicare di telefono e Wear OS passano da R8: via il codice e le risorse che non servono, e il resto più
// veloce. Vale per tutte e due le app, qualunque cosa dica il loro build.gradle.kts. Il risultato si prova ogni volta su un
// telefono virtuale (workflow «Telefono virtuale»). I nomi restano leggibili: il codice è aperto e le segnalazioni si capiscono.
subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationAndroidComponentsExtension> {
            finalizeDsl { android ->
                android.buildTypes.getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(android.getDefaultProguardFile("proguard-android-optimize.txt"), rootProject.file("gradle/r8.pro"))
                }
            }
        }
    }
}
