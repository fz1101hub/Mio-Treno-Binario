package it.miotreno.wear

import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import java.util.Locale

/** I prossimi treni dalla prima stazione preferita: li usano tile e complicazione. */
data class Prossimi(
    val stazione: Stazione?,
    val righe: List<RigaTabellone>,
    val errore: Boolean,
) {
    companion object {
        suspend fun carica(app: MioTrenoWear, quanti: Int): Prossimi {
            Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
            val stazione = app.dati.ultimaStazione ?: app.dati.stazioniPreferite().firstOrNull()
                ?: return Prossimi(null, emptyList(), false)
            return try {
                val adesso = adessoMs()
                val righe = app.viaggiaTreno.tabelloneConRitardatari(TipoTabellone.PARTENZE, stazione.codice)
                    .filter { it.previstoMs >= adesso - 60_000L || it.soppresso }
                    .take(quanti)
                Prossimi(stazione, righe, false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Prossimi(stazione, emptyList(), true)
            }
        }
    }
}

/** Il ritardo in breve, come sul quadrante: "0′", "+5′", "Soppresso". */
fun ritardoBreve(riga: RigaTabellone): String = when {
    riga.soppresso -> Testi.t(Chiave.SOPPRESSO)
    riga.ritardo > 0 -> Testi.t(Chiave.RITARDO_MINUTI, riga.ritardo.toString())
    else -> "0′"
}

/** Colore ARGB del ritardo: verde, arancione fino a 9 minuti, rosso oltre o se soppresso. */
fun coloreRitardo(riga: RigaTabellone): Int = when {
    riga.soppresso || riga.ritardo >= 10 -> 0xFFFFB4AB.toInt()
    riga.ritardo > 0 -> 0xFFFFB86B.toInt()
    else -> 0xFF7EE2B0.toInt()
}
