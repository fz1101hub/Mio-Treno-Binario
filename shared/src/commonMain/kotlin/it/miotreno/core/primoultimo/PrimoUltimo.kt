package it.miotreno.core.primoultimo

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import kotlinx.coroutines.CancellationException

/** Un treno estremo della giornata e quello vicino (penultimo o secondo). */
data class Estremo(val soluzione: Soluzione, val vicino: Soluzione?)

/**
 * «Primo e ultimo treno» (tavola M3-PrimoUltimo): l'ultimo treno di un giorno e il primo del giorno dopo,
 * dall'orario di lefrecce.it.
 */
object PrimoUltimo {
    private const val ORA = 3_600_000L
    private const val GIORNO = 24 * ORA

    /** Pagine al massimo per arrivare a fine giornata. */
    private const val PAGINE = 6

    /** Gli ultimi due treni che partono nel giorno [mezzanotteMs] (fra le soluzioni date). */
    fun ultimi(soluzioni: List<Soluzione>, mezzanotteMs: Long): Estremo? {
        val delGiorno = soluzioni.filter { it.partenzaMs in mezzanotteMs until mezzanotteMs + GIORNO }
            .distinctBy { it.partenzaMs to it.tratte.map { t -> t.numero } }
            .sortedBy { it.partenzaMs }
        val ultimo = delGiorno.lastOrNull() ?: return null
        return Estremo(ultimo, delGiorno.getOrNull(delGiorno.size - 2))
    }

    /** I primi due treni del giorno [mezzanotteMs]. */
    fun primi(soluzioni: List<Soluzione>, mezzanotteMs: Long): Estremo? {
        val delGiorno = soluzioni.filter { it.partenzaMs in mezzanotteMs until mezzanotteMs + GIORNO }
            .distinctBy { it.partenzaMs to it.tratte.map { t -> t.numero } }
            .sortedBy { it.partenzaMs }
        val primo = delGiorno.firstOrNull() ?: return null
        return Estremo(primo, delGiorno.getOrNull(1))
    }

    /** L'ultimo treno del giorno: si scorre l'orario dalla sera finché non si passa la mezzanotte. */
    suspend fun ultimo(leFrecce: LeFrecce, idDa: Long, idA: Long, mezzanotteMs: Long): Estremo? {
        for (inizio in listOf(20 * ORA, 14 * ORA, 5 * ORA)) {
            val trovate = scorri(leFrecce, idDa, idA, mezzanotteMs + inizio, mezzanotteMs + GIORNO)
            ultimi(trovate, mezzanotteMs)?.let { return it }
        }
        return null
    }

    suspend fun primo(leFrecce: LeFrecce, idDa: Long, idA: Long, mezzanotteMs: Long): Estremo? =
        primi(leFrecce.soluzioni(idDa, idA, mezzanotteMs), mezzanotteMs)

    private suspend fun scorri(leFrecce: LeFrecce, idDa: Long, idA: Long, daMs: Long, fineMs: Long): List<Soluzione> {
        val tutte = mutableListOf<Soluzione>()
        var da = daMs
        repeat(PAGINE) {
            val pagina = try {
                leFrecce.soluzioni(idDa, idA, da)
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
