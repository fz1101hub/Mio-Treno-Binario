package it.miotreno.core.tratte

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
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

    /** Il nome corto delle tavole: "Roma → Torino", "Ostiense → Trastevere". */
    val nomeBreve: String get() = NomiStazioni.tratta(da.nomeBello, a.nomeBello)

    /** La stessa tratta al contrario (per il ritorno). */
    fun ritorno(): Tratta = Tratta("$id-ritorno", a, da)

    /** Il verso giusto per l'ora: la mattina l'andata, dalle 13 il ritorno (casa → lavoro, lavoro → casa). */
    fun versoDelMomento(adessoMs: Long): Tratta = if (OraRoma.daEpoch(adessoMs).ora >= ORA_RITORNO) ritorno() else this

    /** Come [versoDelMomento], ma solo se l'impostazione «Dalle 13 mostra il ritorno» è accesa. */
    fun versoDelMomento(adessoMs: Long, girare: Boolean): Tratta = if (girare) versoDelMomento(adessoMs) else this

    companion object {
        const val ORA_RITORNO = 13

        /** L'id della tratta salvata da cui viene [id], anche se è stata girata per il ritorno. */
        fun idSalvata(id: String): String = id.removeSuffix("-girata").removeSuffix("-ritorno")
    }
}

/** Una soluzione della tratta con il ritardo attuale del primo treno, se si conosce. */
data class ProssimoTreno(
    val soluzione: Soluzione,
    /** null = ViaggiaTreno non lo sa (treno non ancora partito o non trovato). */
    val ritardo: Int?,
    val soppresso: Boolean,
    val binario: String?,
    /** Il binario di prima, se quello effettivo è diverso dal programmato. */
    val binarioPrima: String? = null,
    /** Il binario è quello effettivo (confermato), non solo il programmato. */
    val binarioConfermato: Boolean = false,
    /** Codice ViaggiaTreno della stazione di partenza, per le statistiche. */
    val codiceStazione: String? = null,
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
                    binarioPrima = fermata?.let { f ->
                        val effettivo = f.binarioEffettivo
                        val programmato = f.binarioProgrammato
                        if (effettivo != null && programmato != null && effettivo != programmato) programmato else null
                    },
                    binarioConfermato = fermata?.binarioEffettivo != null,
                    codiceStazione = fermata?.codice ?: tratta.da.codice,
                )
            }
        }.awaitAll()
    }
}

/** Funzione «Piano B»: se il primo treno salta o ha molto ritardo, quale prendere invece. */
data class PianoB(
    /** Il treno che ha il problema. */
    val problema: ProssimoTreno,
    /** Il treno da prendere al suo posto. */
    val alternativa: ProssimoTreno,
) {
    /** Il consiglio in una frase, nella lingua dell'app. */
    val messaggio: String
        get() {
            val treno = alternativa.soluzione.tratte.firstOrNull()?.nomeTreno ?: ""
            return if (problema.soppresso) {
                Testi.t(Chiave.ALTERNATIVA_SOPPRESSO, problema.soluzione.partenza, alternativa.soluzione.partenza, treno)
            } else {
                Testi.t(
                    Chiave.ALTERNATIVA_RITARDO,
                    problema.soluzione.partenza,
                    (problema.ritardo ?: 0).toString(),
                    alternativa.soluzione.partenza,
                    treno,
                )
            }
        }

    companion object {
        /** Da quanti minuti di ritardo si propone un'alternativa. */
        const val SOGLIA_MINUTI = 30

        /**
         * Guarda il primo treno della lista: se è soppresso, propone il primo successivo regolare; se ha
         * almeno [SOGLIA_MINUTI] di ritardo, propone un successivo solo se arriva davvero prima.
         */
        fun cerca(treni: List<ProssimoTreno>): PianoB? {
            val primo = treni.firstOrNull() ?: return null
            val ritardoPrimo = primo.ritardo ?: 0
            if (!primo.soppresso && ritardoPrimo < SOGLIA_MINUTI) return null
            val arrivoPrimo = if (primo.soppresso) Long.MAX_VALUE else primo.soluzione.arrivoMs + ritardoPrimo * 60_000L
            val alternativa = treni.drop(1).firstOrNull { t ->
                !t.soppresso && t.soluzione.arrivoMs + (t.ritardo ?: 0) * 60_000L < arrivoPrimo
            } ?: return null
            return PianoB(primo, alternativa)
        }
    }
}
