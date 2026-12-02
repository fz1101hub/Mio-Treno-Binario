package it.miotreno.core.seguito

import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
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
    /** Binario della prossima fermata (prima della partenza: quello da cui parte). */
    val binarioProssima: String? = null,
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
            binarioProssima = prossima?.binario,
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

/** Un avviso da far suonare una volta sola (cambio di binario, ritardo che cresce, soppressione). */
data class AvvisoSeguito(
    val titolo: String,
    val testo: String,
)

/**
 * Confronta un riassunto con i precedenti e decide quando avvisare, una volta sola:
 * - binario della prossima fermata cambiato (per la stessa fermata);
 * - ritardo cresciuto di almeno 5 minuti rispetto all'ultimo avviso;
 * - treno soppresso.
 * Il primo riassunto fa da base: chi inizia a seguire un treno vede già com'è.
 */
class ControlloAvvisi {
    private var primo = true
    private var fermata: String? = null
    private var binario: String? = null
    private var ritardoAvvisato = 0
    private var soppressoAvvisato = false

    fun controlla(r: Riassunto): List<AvvisoSeguito> {
        if (primo) {
            primo = false
            fermata = r.prossima
            binario = r.binarioProssima
            ritardoAvvisato = r.ritardo
            soppressoAvvisato = r.soppresso
            return emptyList()
        }
        val avvisi = mutableListOf<AvvisoSeguito>()
        if (r.soppresso && !soppressoAvvisato) {
            soppressoAvvisato = true
            avvisi += AvvisoSeguito(
                "${r.sigla} · ${Testi.t(Chiave.SOPPRESSO)}",
                Testi.t(Chiave.AVVISO_SOPPRESSO, r.sigla),
            )
        }
        val nuovoBinario = r.binarioProssima
        if (r.prossima == fermata && nuovoBinario != null && binario != null && nuovoBinario != binario) {
            avvisi += AvvisoSeguito(
                "${r.sigla} · ${Testi.t(Chiave.BINARIO_CAMBIATO)}",
                Testi.t(Chiave.AVVISO_BINARIO, r.prossima ?: "", nuovoBinario),
            )
        }
        if (r.prossima != fermata) fermata = r.prossima
        if (nuovoBinario != null) binario = nuovoBinario
        if (r.ritardo >= ritardoAvvisato + 5) {
            ritardoAvvisato = r.ritardo
            avvisi += AvvisoSeguito(
                "${r.sigla} · ${Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString())}",
                Testi.t(Chiave.RITARDO_LUNGO, r.ritardo.toString()) + " · " + Testi.t(Chiave.ARRIVO_PREVISTO, r.arrivo),
            )
        } else if (r.ritardo < ritardoAvvisato) {
            ritardoAvvisato = r.ritardo
        }
        return avvisi
    }
}
