package it.miotreno.core.preferenze

import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import kotlinx.serialization.Serializable

/** Come mettere prima le soluzioni: di base nell'ordine in cui partono, come nella tavola dei risultati. */
enum class Ordine { PARTENZA, VELOCI, CAMBI, PIEDI }

/** Il passo a piedi, in metri al minuto (come nella tavola: lenta 50, normale 60, veloce 75). */
enum class Passo(val metriAlMinuto: Int) { LENTO(50), NORMALE(60), VELOCE(75) }

/** I tipi di treno che si possono preferire o evitare. */
enum class TipoPreferenza { FRECCE, INTERCITY, REGIONALI, ITALO, BUS, NOTTE }

/** 0 indifferente, 1 preferito, 2 evitato (un tocco li fa girare). */
@Serializable
data class PreferenzeViaggio(
    val ordine: Ordine = Ordine.PARTENZA,
    val passo: Passo = Passo.NORMALE,
    /** Minuti a piedi al massimo per ogni tratto (5, 10, 15, 20), se c'è un'altra strada. */
    val piedi: Int = 15,
    /** All'inizio nessuna preferenza: i bus sostitutivi non si nascondono a chi non l'ha chiesto. */
    val tipi: Map<TipoPreferenza, Int> = emptyMap(),
    val sedia: Boolean = false,
    val bici: Boolean = false,
    /** I minuti che servono per cambiare treno (5, 10, 15, 20). */
    val cambio: Int = 10,
) {
    fun stato(tipo: TipoPreferenza): Int = tipi[tipo] ?: INDIFFERENTE

    /** Il tipo dopo un tocco: indifferente → preferito → evitato → indifferente. */
    fun tocca(tipo: TipoPreferenza): PreferenzeViaggio = copy(tipi = tipi + (tipo to (stato(tipo) + 1) % 3))

    /** «10 minuti al tuo passo sono circa 600 m». */
    val metriAPiedi: Int get() = piedi * passo.metriAlMinuto

    companion object {
        const val INDIFFERENTE = 0
        const val PREFERITO = 1
        const val EVITATO = 2

        /** Le preferenze di partenza («Ripristina»), per Swift che non ha gli argomenti predefiniti. */
        val predefinite = PreferenzeViaggio()

        fun tipoDi(t: Tappa): TipoPreferenza {
            val s = t.sigla.trim().uppercase()
            val c = t.categoria.lowercase()
            return when {
                s == "BUS" || c.contains("bus") -> TipoPreferenza.BUS
                s in setOf("ICN", "EN") || c.contains("notte") -> TipoPreferenza.NOTTE
                s.startsWith("IT") || c.contains("italo") -> TipoPreferenza.ITALO
                s in setOf("FR", "FA", "FB", "ES") || c.startsWith("freccia") -> TipoPreferenza.FRECCE
                s in setOf("IC", "EC") || c.startsWith("intercity") || c.startsWith("eurocity") -> TipoPreferenza.INTERCITY
                else -> TipoPreferenza.REGIONALI
            }
        }

        /** Applica i tipi alle soluzioni: toglie quelle con un tipo evitato (se ne resta almeno una) e le mette in ordine ([Ordine]), prima quelle con un tipo preferito. */
        fun applica(soluzioni: List<Soluzione>, p: PreferenzeViaggio): List<Soluzione> {
            val senzaEvitati = soluzioni.filter { s -> s.tratte.none { p.stato(tipoDi(it)) == EVITATO } }
            val base = senzaEvitati.ifEmpty { soluzioni }
            val ordine: Comparator<Soluzione> = when (p.ordine) {
                Ordine.PARTENZA -> compareBy { it.partenzaMs }
                Ordine.VELOCI -> compareBy { it.durataStimata }
                Ordine.CAMBI -> compareBy { it.cambi }
                Ordine.PIEDI -> compareBy { minutiAPiedi(it) }
            }
            return base.sortedWith(compareBy<Soluzione> { s -> if (s.tratte.any { p.stato(tipoDi(it)) == PREFERITO }) 0 else 1 }.then(ordine).thenBy { it.partenzaMs })
        }

        /** I minuti a piedi di un viaggio: in città e fra una stazione e l'altra. */
        fun minutiAPiedi(s: Soluzione): Int =
            (s.prima + s.dopo).filter { it.tipo == TipoTratto.PIEDI }.sumOf { ((it.arrivoMs - it.partenzaMs) / 60_000L).toInt() } +
                s.tratte.sumOf { it.piediPrimaMinuti ?: 0 } + (s.tratte.lastOrNull()?.piediDopoMinuti ?: 0)
    }
}
