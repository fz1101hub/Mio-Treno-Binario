package it.miotreno.core.schermate

import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.puntualita.BinarioSolito
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta

// «Le tue partenze»: i prossimi treni di una tratta salvata, uguale su Android e iPhone.

/** Una corsa in «Le tue partenze»: quello che si vede, già pronto. */
data class CorsaPartenza(
    val chiave: String,
    val ora: String,
    val treno: String,
    val destinazione: String,
    val binario: String?,
    val binarioPrima: String? = null,
    val ritardo: Int?,
    val storico: Boolean = false,
    val soppresso: Boolean = false,
    /** «parte 17:45»: l'ora reale col ritardo. */
    val parteAlle: String? = null,
    val ultimo: Boolean = false,
    val preferito: Boolean = false,
    /** Il binario non si sa ancora: quello di quasi tutti i giorni. */
    val binarioSolito: BinarioSolito? = null,
)

object LeTuePartenze {
    fun chiave(t: ProssimoTreno): String = "${t.soluzione.partenzaMs}-${t.soluzione.tratte.firstOrNull()?.numero ?: 0}"

    /** Ritardo e binario «di solito» di ogni treno alla stazione di partenza, per numero. */
    fun diSolito(treni: List<ProssimoTreno>, tratta: Tratta, statistiche: StatistichePuntualita?): Map<Int, PuntualitaFermata> {
        if (statistiche == null) return emptyMap()
        return treni.mapNotNull { t ->
            val numero = t.soluzione.tratte.firstOrNull()?.numero ?: return@mapNotNull null
            statistiche.fermata(numero, t.codiceStazione ?: tratta.da.codice)?.let { numero to it.second }
        }.toMap()
    }

    /** [successivo] serve a sapere se è l'ultimo del giorno. */
    fun corsa(t: ProssimoTreno, successivo: ProssimoTreno?, diSolito: Map<Int, PuntualitaFermata>, preferiti: Set<Int>): CorsaPartenza {
        val tappa = t.soluzione.tratte.firstOrNull()
        val numero = tappa?.numero
        val giorni = numero?.let { diSolito[it] }
        val solito = giorni?.ritardoSolito
        return CorsaPartenza(
            chiave = chiave(t),
            ora = t.soluzione.partenza,
            treno = tappa?.nomeTreno ?: "",
            destinazione = NomiStazioni.bello(t.soluzione.destinazione),
            binario = t.binario,
            binarioPrima = t.binarioPrima,
            ritardo = t.ritardo ?: solito,
            storico = t.ritardo == null && solito != null,
            soppresso = t.soppresso,
            parteAlle = t.ritardo?.takeIf { it > 0 }?.let { Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(t.soluzione.partenzaMs + it * 60_000L)) },
            ultimo = successivo != null && !OraRoma.stessoGiorno(t.soluzione.partenzaMs, successivo.soluzione.partenzaMs),
            preferito = numero != null && numero in preferiti,
            binarioSolito = giorni?.diSolitoAlBinario.takeIf { t.binario == null && !t.soppresso },
        )
    }
}
