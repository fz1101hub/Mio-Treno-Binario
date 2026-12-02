package it.miotreno.core.seguito

import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.tempo.OraRoma
import kotlinx.serialization.Serializable

/** Il treno che l'utente sta seguendo (uno alla volta). Si sincronizza con gli altri dispositivi. */
@Serializable
data class TrenoSeguito(
    val codiceOrigine: String,
    val numero: Int,
    val dataPartenzaMs: Long,
    /** Es. "FR 9518". */
    val sigla: String,
    val destinazione: String,
    /** Dopo questo istante si smette di seguirlo anche se ViaggiaTreno non dice che è arrivato. */
    val fineMs: Long,
)

/** Quello che mostrano notifica, Live Activity e Live Update. */
data class Riassunto(
    val sigla: String,
    val destinazione: String,
    val ritardo: Int,
    val soppresso: Boolean,
    val arrivato: Boolean,
    /** Prossima fermata e orario previsto (con il ritardo), se il treno è in viaggio. */
    val prossima: String?,
    val orarioProssima: String?,
    /** Orario di arrivo previsto al capolinea, con il ritardo. */
    val arrivo: String,
    val binarioArrivo: String?,
    /** Fermate che mancano al capolinea, compresa questa. */
    val fermateMancanti: Int,
) {
    /** Il seguito è finito: arrivato o soppresso. */
    val concluso: Boolean get() = arrivato || soppresso
}

object Seguito {
    /** Quanto a lungo seguire al massimo un treno dopo l'arrivo previsto. */
    const val MARGINE_MS = 2 * 3_600_000L

    fun riassunto(a: Andamento, sigla: String): Riassunto {
        val fermate = a.fermate.filter { !it.soppressa }
        val prossima = a.prossimaFermata
        val ultima = fermate.lastOrNull()
        val arrivoMs = ultima?.arrivoProgrammatoMs ?: ultima?.orarioProgrammatoMs
        val arrivo = arrivoMs?.let { OraRoma.oraMinuti(it + a.ritardo * 60_000L) } ?: ""
        val prossimaMs = prossima?.arrivoProgrammatoMs ?: prossima?.orarioProgrammatoMs
        val mancanti = if (prossima == null) 0 else fermate.size - fermate.indexOf(prossima)
        return Riassunto(
            sigla = sigla,
            destinazione = NomiStazioni.bello(a.destinazione),
            ritardo = a.ritardo,
            soppresso = a.soppresso,
            arrivato = a.arrivato || (prossima == null && fermate.isNotEmpty() && fermate.last().passata),
            prossima = prossima?.nomeBello,
            orarioProssima = prossimaMs?.let { OraRoma.oraMinuti(it + a.ritardo * 60_000L) },
            arrivo = arrivo,
            binarioArrivo = ultima?.binario,
            fermateMancanti = mancanti,
        )
    }

    /** Il treno da seguire a partire da un andamento: fino a due ore dopo l'arrivo previsto. */
    fun daAndamento(a: Andamento): TrenoSeguito {
        val ultima = a.fermate.lastOrNull { !it.soppressa }
        val arrivoMs = ultima?.arrivoProgrammatoMs ?: ultima?.orarioProgrammatoMs ?: (a.dataPartenzaMs + 24 * 3_600_000L)
        return TrenoSeguito(
            codiceOrigine = a.codiceOrigine,
            numero = a.numero,
            dataPartenzaMs = a.dataPartenzaMs,
            sigla = "${a.categoria} ${a.numero}".trim(),
            destinazione = NomiStazioni.bello(a.destinazione),
            fineMs = arrivoMs + a.ritardo * 60_000L + MARGINE_MS,
        )
    }
}
