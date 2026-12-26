package it.miotreno.core.tratte

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.fonti.colTreno
import it.miotreno.core.modello.Stazione
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * L'orario fra due stazioni, una pagina alla volta: quello di lefrecce.it, se vende quelle stazioni, più i treni che non
 * ha dall'orario sul telefono (Italo, ferrovie regionali, Riviera francese), come in [ProssimiTreni]. Così primo e ultimo
 * treno, sveglia e assistente funzionano anche da Nizza o da Ostia.
 */
class OrarioTratta private constructor(private val leFrecce: LeFrecce, private val ids: Pair<Long, Long>?, private val da: Stazione, private val a: Stazione) {
    /** I viaggi da [partenzaMs] in poi, in ordine; un errore solo se nessuno dei due orari ne dà. */
    @Throws(Exception::class)
    suspend fun soluzioni(partenzaMs: Long): List<Soluzione> {
        val calcolate = withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.soluzioni(da.codice, a.codice, partenzaMs).orEmpty() }
        val vendute = try {
            ids?.let { (idDa, idA) -> leFrecce.soluzioni(idDa, idA, partenzaMs).colTreno() }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (calcolate.isEmpty()) throw e else emptyList()
        }
        return ProssimiTreni.unisci(vendute, calcolate)
    }

    companion object {
        /** null se nessuno dei due orari conosce le stazioni. */
        @Throws(Exception::class)
        suspend fun fra(leFrecce: LeFrecce, da: Stazione, a: Stazione): OrarioTratta? {
            val sulTelefono = ProssimiTreni.calcolo != null
            val ids = if (!sulTelefono || ViaggiaTreno.conosce(da.codice) && ViaggiaTreno.conosce(a.codice)) {
                try {
                    leFrecce.idDi(da)?.let { idDa -> leFrecce.idDi(a)?.let { idDa to it } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (sulTelefono) null else throw e
                }
            } else {
                null
            }
            return if (ids == null && !sulTelefono) null else OrarioTratta(leFrecce, ids, da, a)
        }
    }
}
