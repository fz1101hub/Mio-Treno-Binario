package it.miotreno.app.posizione

import android.content.Context
import android.location.Geocoder
import it.miotreno.core.citta.Luogo
import it.miotreno.core.modello.Stazione
import it.miotreno.core.testi.Testi
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gli indirizzi per «Porta a porta», cercati con il servizio di Android (di solito Google): il testo scritto va a lui, il
 * viaggio si calcola sul telefono.
 */
object Indirizzi {
    /** Fino a [quanti] indirizzi in Italia che [testo] indica, come [Luogo]; vuoto senza rete o se il telefono non ha il servizio. */
    suspend fun cerca(context: Context, testo: String, quanti: Int = 5): List<Stazione> {
        if (testo.trim().length < 4 || !Geocoder.isPresent()) return emptyList()
        return withTimeoutOrNull(6_000) {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                val trovati = runCatching {
                    Geocoder(context, Locale.forLanguageTag(Testi.lingua.codice)).getFromLocationName(testo.trim(), quanti, SUD, OVEST, NORD, EST)
                }.getOrNull().orEmpty()
                trovati.mapNotNull { a ->
                    if (!a.hasLatitude() || !a.hasLongitude()) return@mapNotNull null
                    Luogo.nome(a.featureName, a.thoroughfare, a.subThoroughfare, a.locality ?: a.subAdminArea)?.let { Luogo.stazione(it, a.latitude, a.longitude) }
                }.distinctBy { it.nome }
            }
        }.orEmpty()
    }

    private const val SUD = 35.3
    private const val NORD = 47.2
    private const val OVEST = 6.5
    private const val EST = 18.7
}
