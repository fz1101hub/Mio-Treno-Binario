package it.miotreno.core.schermate

/** Una libreria dentro l'app, con la sua licenza e la pagina del progetto. */
data class Libreria(val nome: String, val licenza: String, val link: String)

/** «Licenze del software»: quello che l'app contiene oltre al suo codice. Da aggiornare con gradle/libs.versions.toml. */
object Licenze {
    private const val APACHE = "Apache 2.0"

    /** Nel core comune: Android, orologi e iPhone. */
    private val comuni = listOf(
        Libreria("Kotlin, kotlinx.coroutines, kotlinx.serialization", "$APACHE · JetBrains", "https://github.com/JetBrains/kotlin"),
        Libreria("Ktor", "$APACHE · JetBrains", "https://github.com/ktorio/ktor"),
    )

    val android = comuni + listOf(
        Libreria("AndroidX, Jetpack Compose, Glance, Car App", "$APACHE · The Android Open Source Project", "https://developer.android.com/jetpack"),
        Libreria("OkHttp, Okio", "$APACHE · Square", "https://github.com/square/okhttp"),
        Libreria("ZXing, ZXing Android Embedded", "$APACHE · ZXing, JourneyApps", "https://github.com/zxing/zxing"),
        Libreria("SLF4J", "MIT · QOS.ch", "https://www.slf4j.org/license.html"),
        Libreria("Protocol Buffers", "BSD 3-Clause · Google", "https://github.com/protocolbuffers/protobuf"),
        Libreria("Google Play services (Wear OS)", "Android SDK License · Google", "https://developers.google.com/android/guides/overview"),
    )

    val iphone = comuni

    /** Il testo della licenza di Mio Treno e di quasi tutte le librerie. */
    const val TESTO_APACHE = "https://www.apache.org/licenses/LICENSE-2.0"
}

/** Le pagine del progetto che l'app apre nel browser. */
object Progetto {
    const val CODICE = "https://github.com/fz1101hub/Mio-Treno-Binario"
    const val PRIVACY = "$CODICE/blob/main/PRIVACY.md"
}
