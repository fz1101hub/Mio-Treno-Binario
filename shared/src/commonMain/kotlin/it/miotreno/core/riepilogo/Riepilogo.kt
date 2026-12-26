package it.miotreno.core.riepilogo

import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta

/** Titolo e testo di una notifica. */
data class TestoNotifica(
    val titolo: String,
    val testo: String,
)

/**
 * Funzione «Riepilogo del mattino»: nei giorni feriali alle 7:30 i prossimi treni della prima tratta,
 * con il Piano B se serve. Nessun server: lo prepara il telefono.
 */
object Riepilogo {
    const val ORA = 7
    const val MINUTO = 30

    /** Il prossimo giorno feriale (lunedì–venerdì, feste escluse) alle 7:30 ora italiana, dopo [adessoMs]. */
    fun prossimoMs(adessoMs: Long): Long {
        var giorno = adessoMs
        repeat(14) {
            val d = OraRoma.daEpoch(giorno)
            val candidato = OraRoma.aEpoch(d.anno, d.mese, d.giorno, ORA, MINUTO)
            if (d.giornoSettimana <= 5 && candidato > adessoMs && !OraRoma.festivo(candidato)) return candidato
            giorno += 86_400_000L
        }
        return adessoMs + 86_400_000L
    }

    /** I prossimi [quanti] giorni feriali alle 7:30, per chi deve programmarli in anticipo (iPhone). */
    fun prossimi(adessoMs: Long, quanti: Int): List<Long> {
        val elenco = mutableListOf<Long>()
        var dopo = adessoMs
        repeat(quanti) {
            val p = prossimoMs(dopo)
            elenco += p
            dopo = p + 60_000L
        }
        return elenco
    }

    /** La notifica con i treni veri. */
    fun conTreni(tratta: Tratta, treni: List<ProssimoTreno>): TestoNotifica {
        val righe = treni.take(3).map { p ->
            val ritardo = p.ritardo
            val stato = when {
                p.soppresso -> Testi.t(Chiave.SOPPRESSO)
                ritardo == null -> ""
                ritardo > 0 -> Testi.t(Chiave.RITARDO_MINUTI, ritardo.toString())
                else -> Testi.t(Chiave.IN_ORARIO)
            }
            val treno = p.soluzione.tratte.firstOrNull()?.nomeTreno ?: ""
            listOf(p.soluzione.partenza, treno, stato, p.binario?.let { Testi.t(Chiave.BINARIO, it) } ?: "")
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }
        val corpo = buildList {
            if (righe.isEmpty()) add(Testi.t(Chiave.NESSUN_TRENO)) else addAll(righe)
            PianoB.cerca(treni)?.let { add(it.messaggio) }
        }
        return TestoNotifica(Testi.t(Chiave.RIEPILOGO_TITOLO, tratta.nomeBreve), corpo.joinToString("\n"))
    }

    /** La notifica preparata in anticipo, quando non si possono scaricare i treni (iPhone senza aggiornamento in background). */
    fun generica(tratta: Tratta): TestoNotifica =
        TestoNotifica(Testi.t(Chiave.RIEPILOGO_TITOLO, tratta.nomeBreve), Testi.t(Chiave.RIEPILOGO_GENERICO))
}
