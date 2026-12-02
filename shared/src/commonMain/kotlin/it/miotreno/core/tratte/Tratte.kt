package it.miotreno.core.tratte

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable

/** Una tratta salvata, es. Casa → Lavoro. Si sincronizza con gli altri dispositivi. */
@Serializable
data class Tratta(
    val id: String,
    val da: Stazione,
    val a: Stazione,
) {
    /** "Roma Ostiense → Roma Tiburtina". */
    val nome: String get() = "${da.nomeBello} → ${a.nomeBello}"

    /** La stessa tratta al contrario (per il ritorno). */
    fun ritorno(): Tratta = Tratta("$id-ritorno", a, da)
}

/** Una soluzione della tratta con il ritardo attuale del primo treno, se si conosce. */
data class ProssimoTreno(
    val soluzione: Soluzione,
    /** null = ViaggiaTreno non lo sa (treno non ancora partito o non trovato). */
    val ritardo: Int?,
    val soppresso: Boolean,
    val binario: String?,
)

object ProssimiTreni {
    /**
     * Le prossime soluzioni della tratta da lefrecce.it, con il ritardo del primo treno da ViaggiaTreno.
     */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun cerca(
        leFrecce: LeFrecce,
        viaggiaTreno: ViaggiaTreno,
        tratta: Tratta,
        quanti: Int,
    ): List<ProssimoTreno> = coroutineScope {
        val idDa = async { leFrecce.idDi(tratta.da) }
        val idA = async { leFrecce.idDi(tratta.a) }
        val da = idDa.await() ?: return@coroutineScope emptyList()
        val a = idA.await() ?: return@coroutineScope emptyList()
        val soluzioni = leFrecce.soluzioni(da, a, adessoMs()).take(quanti)
        soluzioni.map { s ->
            async {
                val numero = s.tratte.firstOrNull()?.numero
                val andamento = if (numero == null) null else try {
                    viaggiaTreno.andamentoDiOggi(numero)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                val fermata = andamento?.fermate?.firstOrNull { f ->
                    LeFrecce.somiglianza(f.nome, tratta.da.nome) > 0.85
                }
                ProssimoTreno(
                    soluzione = s,
                    ritardo = andamento?.let { if (it.nonPartito && it.ritardo == 0) null else it.ritardo },
                    soppresso = andamento?.soppresso == true || fermata?.soppressa == true,
                    binario = fermata?.binario,
                )
            }
        }.awaitAll()
    }
}
