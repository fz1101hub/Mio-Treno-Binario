package it.miotreno.app.posizione

import android.content.Context
import android.location.Geocoder
import it.miotreno.core.citta.Luogo
import it.miotreno.core.modello.Stazione
import it.miotreno.core.testi.Testi
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gli indirizzi per «Porta a porta», cercati con il servizio di Android (di solito Google): il testo scritto va a lui, il
 * viaggio si calcola sul telefono.
 */
object Indirizzi {
    /** Fino a [quanti] indirizzi in Italia che [testo] indica, come [Luogo]; null senza rete o se il telefono non ha il servizio. */
    suspend fun cerca(context: Context, testo: String, quanti: Int = 5): List<Stazione>? {
        if (testo.trim().length < 4) return emptyList()
        if (!Geocoder.isPresent()) return null
        // La chiamata di Android non si può interrompere: si smette di aspettarla, e finisce per conto suo.
        val risposta = lavoro.async {
            @Suppress("DEPRECATION")
            runCatching {
                Geocoder(context, Locale.forLanguageTag(Testi.lingua.codice)).getFromLocationName(testo.trim(), quanti * 2, SUD, OVEST, NORD, EST)
            }.getOrNull()
        }
        val trovati = withTimeoutOrNull(6_000) { risposta.await() } ?: return null
        return trovati.mapNotNull { a ->
            // Il rettangolo dell'Italia prende anche pezzi di Francia, Slovenia e Tunisia.
            if (!a.hasLatitude() || !a.hasLongitude() || a.countryCode?.uppercase() !in PAESI) return@mapNotNull null
            Luogo.nome(a.featureName, a.thoroughfare, a.subThoroughfare, a.locality ?: a.subAdminArea)?.let { Luogo.stazione(it, a.latitude, a.longitude) }
        }.distinctBy { it.nome }.take(quanti)
    }

    private val lavoro = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val PAESI = setOf("IT", "VA", "SM", null)

    private const val SUD = 35.3
    private const val NORD = 47.2
    private const val OVEST = 6.5
    private const val EST = 18.7
}
