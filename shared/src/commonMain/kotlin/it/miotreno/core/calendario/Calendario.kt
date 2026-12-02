package it.miotreno.core.calendario

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.LocalitaLeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Un appuntamento del calendario del telefono (letto sul dispositivo, non esce dal telefono). */
data class Appuntamento(val titolo: String, val luogo: String, val inizioMs: Long)

/** Il treno proposto per arrivare in tempo a un appuntamento in un'altra città. */
data class Proposta(
    val appuntamento: Appuntamento,
    val citta: String,
    val soluzione: Soluzione,
) {
    /** "Lunedì 7/12 alle 10:00 · Milano". */
    val quando: String get() = "${OraRoma.data(appuntamento.inizioMs)} ${OraRoma.oraMinuti(appuntamento.inizioMs)} · $citta"

    /** "FR 9518 alle 7:10, arrivo 10:05 · 1 cambio". */
    val treno: String
        get() = Testi.t(
            Chiave.CALENDARIO_TRENO,
            soluzione.tratte.firstOrNull()?.nomeTreno ?: "",
            soluzione.partenza,
            soluzione.arrivo,
        )
}

/**
 * Funzione «Calendario»: per gli appuntamenti dei prossimi giorni in un'altra città propone il treno
 * dalla stazione di casa (la partenza della prima tratta) che arriva almeno [MARGINE_MINUTI] prima.
 * Al motore orari va solo il nome della città, mai il titolo o l'indirizzo.
 */
object Calendario {
    const val GIORNI = 14
    const val MARGINE_MINUTI = 30
    const val MASSIMO = 5

    /**
     * Le parole del luogo che possono essere la città, dalla più probabile: "Via Roma 1, 20121 Milano MI, Italia"
     * → ["Milano", "Via Roma"]. La parte con il CAP viene prima.
     */
    fun candidati(luogo: String): List<String> {
        val parti = luogo.split(',', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val conCap = parti.filter { Regex("\\b\\d{5}\\b").containsMatchIn(it) }
        val ordinate = conCap + parti.filterNot { it in conCap }
        return ordinate.mapNotNull { parte ->
            parte
                .replace(Regex("\\b\\d{5}\\b"), " ")
                .replace(Regex("\\b[A-Z]{2}\\b"), " ") // sigla della provincia
                .replace(Regex("\\d+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .takeIf { it.length >= 3 && it.lowercase() !in PAESI && !it.lowercase().startsWith("via ") && !it.lowercase().startsWith("piazza ") }
        }.distinct().take(3)
    }

    private val PAESI = setOf("italia", "italy", "italie", "italien")

    /** La località lefrecce della città, se il nome torna bene. */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun citta(leFrecce: LeFrecce, luogo: String): LocalitaLeFrecce? {
        for (candidato in candidati(luogo)) {
            val trovate = leFrecce.cercaLocalita(candidato)
            val buona = trovate.firstOrNull { l ->
                val nome = l.nome.substringBefore('(').trim()
                LeFrecce.somiglianza(nome, candidato) > 0.8
            }
            if (buona != null) return buona
        }
        return null
    }

    /** Stessa città: "Roma Termini" e "Roma (Tutte le stazioni)". */
    fun stessaCitta(casa: Stazione, citta: LocalitaLeFrecce): Boolean {
        val primaCasa = casa.nomeBello.split(' ').first()
        val primaCitta = citta.nome.substringBefore('(').trim().split(' ').first()
        return LeFrecce.somiglianza(primaCasa, primaCitta) > 0.9
    }

    /** Fra le soluzioni, la più tarda che arriva almeno [MARGINE_MINUTI] prima dell'appuntamento. */
    fun scegli(soluzioni: List<Soluzione>, inizioMs: Long): Soluzione? =
        soluzioni.filter { it.arrivoMs <= inizioMs - MARGINE_MINUTI * 60_000L }.maxByOrNull { it.partenzaMs }

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun proponi(leFrecce: LeFrecce, casa: Stazione, appuntamento: Appuntamento): Proposta? {
        val citta = citta(leFrecce, appuntamento.luogo) ?: return null
        if (stessaCitta(casa, citta)) return null
        val idCasa = leFrecce.idDi(casa) ?: return null
        val soluzioni = leFrecce.soluzioni(idCasa, citta.id, appuntamento.inizioMs - 5 * 3_600_000L)
        val scelta = scegli(soluzioni, appuntamento.inizioMs) ?: return null
        return Proposta(appuntamento, citta.nome.substringBefore('(').trim(), scelta)
    }

    /** Gli appuntamenti da guardare: con un luogo, nei prossimi [GIORNI] giorni, i primi [MASSIMO]. */
    fun daGuardare(appuntamenti: List<Appuntamento>, adessoMs: Long): List<Appuntamento> =
        appuntamenti
            .filter { it.luogo.isNotBlank() && it.inizioMs > adessoMs + 2 * 3_600_000L && it.inizioMs < adessoMs + GIORNI * 86_400_000L }
            .sortedBy { it.inizioMs }
            .take(MASSIMO)
}
