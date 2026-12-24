package it.miotreno.core.primoultimo

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.tratte.OrarioTratta
import kotlinx.coroutines.CancellationException

/** Un treno estremo della giornata e quello vicino (penultimo o secondo). */
data class Estremo(val soluzione: Soluzione, val vicino: Soluzione?)

/**
 * «Primo e ultimo treno» (tavola M3-PrimoUltimo): l'ultimo treno di un giorno e il primo del giorno dopo,
 * dall'orario della tratta ([OrarioTratta]). Come per le ferrovie, la giornata va dalle 3 alle 3: il treno delle 0:20 è l'ultimo di
 * stasera, non il primo di domani.
 */
object PrimoUltimo {
    private const val ORA = 3_600_000L
    private const val GIORNO = 24 * ORA

    /** L'ora in cui comincia la giornata dei treni. */
    const val INIZIO_ORE = 3
    private const val INIZIO = INIZIO_ORE * ORA

    /** Pagine al massimo per arrivare a fine giornata. */
    private const val PAGINE = 6

    /** Gli ultimi due treni che partono nel giorno [mezzanotteMs] (fra le soluzioni date). */
    fun ultimi(soluzioni: List<Soluzione>, mezzanotteMs: Long): Estremo? {
        val delGiorno = soluzioni.filter { it.partenzaMs in mezzanotteMs + INIZIO until mezzanotteMs + INIZIO + GIORNO }
            .distinctBy { it.partenzaMs to it.tratte.map { t -> t.numero } }
            .sortedBy { it.partenzaMs }
        val ultimo = delGiorno.lastOrNull() ?: return null
        return Estremo(ultimo, delGiorno.getOrNull(delGiorno.size - 2))
    }

    /** I primi due treni del giorno [mezzanotteMs]. */
    fun primi(soluzioni: List<Soluzione>, mezzanotteMs: Long): Estremo? {
        val delGiorno = soluzioni.filter { it.partenzaMs in mezzanotteMs + INIZIO until mezzanotteMs + INIZIO + GIORNO }
            .distinctBy { it.partenzaMs to it.tratte.map { t -> t.numero } }
            .sortedBy { it.partenzaMs }
        val primo = delGiorno.firstOrNull() ?: return null
        return Estremo(primo, delGiorno.getOrNull(1))
    }

    /** L'ultimo treno del giorno: si scorre l'orario dalla sera fino alle 3 di notte. */
    @Throws(Exception::class)
    suspend fun ultimo(orario: OrarioTratta, mezzanotteMs: Long): Estremo? {
        for (inizio in listOf(20 * ORA, 14 * ORA, 5 * ORA)) {
            val trovate = scorri(orario, mezzanotteMs + inizio, mezzanotteMs + INIZIO + GIORNO)
            ultimi(trovate, mezzanotteMs)?.let { return it }
        }
        return null
    }

    @Throws(Exception::class)
    suspend fun primo(orario: OrarioTratta, mezzanotteMs: Long): Estremo? = primi(orario.soluzioni(mezzanotteMs + INIZIO), mezzanotteMs)

    private suspend fun scorri(orario: OrarioTratta, daMs: Long, fineMs: Long): List<Soluzione> {
        val tutte = mutableListOf<Soluzione>()
        var da = daMs
        repeat(PAGINE) {
            val pagina = try {
                orario.soluzioni(da)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (tutte.isEmpty()) throw e else return tutte
            }
            if (pagina.isEmpty()) return tutte
            tutte += pagina
            val ultima = pagina.maxOf { it.partenzaMs }
            if (ultima >= fineMs || ultima < da) return tutte
            da = ultima + 60_000L
        }
        return tutte
    }
}
