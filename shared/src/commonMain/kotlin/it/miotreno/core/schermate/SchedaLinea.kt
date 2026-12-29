package it.miotreno.core.schermate

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.abs

// «Com'è la linea adesso» in «Le tue partenze», uguale su Android e iPhone.

enum class LivelloLinea { REGOLARE, RALLENTATA, IN_RITARDO }

/** «Sulla linea 4 treni su 7 con oltre 10 minuti di ritardo». */
data class StatoLinea(val testo: String, val livello: LivelloLinea)

object LineaAdesso {
    /** Ogni quanto si riguarda: la linea cambia più piano del prossimo treno. */
    const val OGNI_MS = 4 * 60_000L

    /** Oltre questi minuti un treno conta come in ritardo. */
    private const val SOGLIA = 10
    private const val ORA_MS = 3_600_000L
    private const val MINUTO = 60_000L

    /**
     * I treni diretti da [da] ad [a] che in questo momento sono per strada, o sono arrivati nell'ultima ora: quali sono lo dice l'orario sul
     * telefono, come stanno il tabellone degli arrivi di [a] (due richieste) e, per quelli già arrivati, che dal tabellone spariscono,
     * ViaggiaTreno treno per treno. Null se non si sa.
     */
    @Throws(Exception::class)
    suspend fun stato(viaggiaTreno: ViaggiaTreno, da: Stazione, a: Stazione, adessoMs: Long): StatoLinea? {
        if (!ViaggiaTreno.conosce(da.codice) || !ViaggiaTreno.conosce(a.codice)) return null
        return try {
            val diretti = withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.orario?.diretti(da.codice, a.codice, adessoMs - 12 * ORA_MS, adessoMs) }.orEmpty()
                .filter { it.arrivoMs >= adessoMs - ORA_MS }
            // Con un treno solo non si può dire niente della linea.
            if (diretti.size < MINIMO) return null
            val righe = coroutineScope {
                listOf(adessoMs - ORA_MS, adessoMs).map { ms -> async { viaggiaTreno.tabellone(TipoTabellone.ARRIVI, a.codice, ms) } }.flatMap { it.await() }
            }
            val arrivati = coroutineScope {
                diretti.filter { riga(it, righe) == null }.takeLast(DA_CHIEDERE).map { s ->
                    async {
                        try {
                            s.tratte.first().let { t -> t.numero?.let { n -> ViaggiaTreno.scegli(viaggiaTreno.andamentiPerSigla(t.sigla, n), t) }?.let { s to it } }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.awaitAll()
            }.filterNotNull()
            conta(diretti, righe + arrivati.mapNotNull { (s, x) -> comeRiga(s, x, a) }, adessoMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private const val MINIMO = 2

    /** Quanti treni si chiedono uno per uno. */
    private const val DA_CHIEDERE = 4

    private fun riga(s: Soluzione, righe: List<RigaTabellone>): RigaTabellone? =
        righe.firstOrNull { it.numero == s.tratte.firstOrNull()?.numero && abs(it.orarioMs - s.arrivoMs) <= 10 * MINUTO }

    /** Il treno di [s] come sarebbe sul tabellone degli arrivi di [a]. */
    private fun comeRiga(s: Soluzione, x: Andamento, a: Stazione): RigaTabellone? {
        val t = s.tratte.first()
        val f = x.fermate.firstOrNull { it.codice == a.codice } ?: return null
        return RigaTabellone(
            numero = t.numero ?: return null, categoria = t.sigla, sigla = t.nomeTreno, luogo = t.origine, orarioMs = s.arrivoMs, orario = s.arrivo,
            ritardo = if (f.arrivoRealeMs != null) f.ritardo else x.ritardo,
            binarioProgrammato = null, binarioEffettivo = null, soppresso = x.soppresso || f.soppressa, inStazione = false, codiceOrigine = x.codiceOrigine,
            dataPartenzaMs = x.dataPartenzaMs, nonPartito = x.nonPartito,
        )
    }

    internal fun conta(diretti: List<Soluzione>, righe: List<RigaTabellone>, adessoMs: Long): StatoLinea? {
        var guardati = 0
        var tardi = 0
        var soppressi = 0
        for (s in diretti.distinctBy { it.tratte.firstOrNull()?.numero }) {
            val r = riga(s, righe) ?: continue
            if (r.soppresso) {
                soppressi++
                continue
            }
            // Doveva già essere partito e ViaggiaTreno non l'ha ancora visto: se è passato poco, non si sa.
            val fermo = r.nonPartito && r.ritardo == 0
            if (fermo && adessoMs - s.partenzaMs <= SOGLIA * MINUTO) continue
            guardati++
            if (fermo || r.ritardo > SOGLIA) tardi++
        }
        if (guardati + soppressi < MINIMO) return null
        val ritardi = when {
            guardati == 0 -> null
            tardi == 0 -> Testi.t(if (guardati == 1) Chiave.LINEA_UNO_REGOLARE else Chiave.LINEA_REGOLARE, guardati.toString())
            tardi == 1 -> Testi.t(Chiave.LINEA_UN_RITARDO, guardati.toString())
            else -> Testi.t(Chiave.LINEA_RITARDI, tardi.toString(), guardati.toString())
        }
        val saltati = when (soppressi) {
            0 -> null
            1 -> Testi.t(Chiave.LINEA_UN_SOPPRESSO)
            else -> Testi.t(Chiave.LINEA_SOPPRESSI, soppressi.toString())
        }
        val male = tardi + soppressi
        return StatoLinea(
            listOfNotNull(ritardi, saltati).joinToString(" · "),
            when {
                male == 0 -> LivelloLinea.REGOLARE
                male * 5 >= (guardati + soppressi) * 2 -> LivelloLinea.IN_RITARDO
                else -> LivelloLinea.RALLENTATA
            },
        )
    }
}
