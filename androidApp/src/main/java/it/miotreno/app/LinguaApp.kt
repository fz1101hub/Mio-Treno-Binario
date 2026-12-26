package it.miotreno.app

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import java.util.Locale

/**
 * La lingua dell'app. Da Android 13 la sceglie il sistema, in Impostazioni › App › Lingua; prima di Android 13 quella pagina non c'è, e la
 * scelta fatta in Mio Treno resta qui, solo su questo telefono.
 */
object LinguaApp {
    private const val FILE = "lingua"
    private const val CODICE = "codice"

    val dalSistema: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Prima di scrivere qualunque testo: ogni avviso o widget può essere il primo codice che gira. */
    fun applica(context: Context) {
        Testi.lingua = Lingua.daCodice(scelta(context) ?: Locale.getDefault().language)
        Testi.unisciNumeri = true
    }

    /** Il codice della lingua scelta per Mio Treno; null = come il telefono. */
    fun scelta(context: Context): String? = runCatching {
        if (dalSistema) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language
        } else {
            // A telefono mai sbloccato non si può leggere: vale la lingua del telefono.
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(CODICE, null)
        }
    }.getOrNull()

    /** Prima di Android 13: la lingua per Mio Treno, o null per tornare a quella del telefono. */
    fun scegli(context: Context, codice: String?) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().apply {
            if (codice == null) remove(CODICE) else putString(CODICE, codice)
        }.commit()
        applica(context)
    }
}
