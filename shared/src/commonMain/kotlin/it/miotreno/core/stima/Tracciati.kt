package it.miotreno.core.stima

import it.miotreno.core.orario.Orario
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Dove passano i binari fra due fermate lontane. L'orario non ha i tracciati, ma ha le stazioni in mezzo, dove fermano gli altri treni: fra Roma e
 * Napoli un Frecciarossa va dritto, e la linea passa da Frosinone e Cassino, trenta chilometri più in là della retta.
 */
internal class Tracciati(private val o: Orario) {
    private val n = o.nodi.size

    private val vicini: Array<IntArray> = run {
        val insiemi = arrayOfNulls<HashSet<Int>>(n)
        for (k in 0 until o.corse) {
            if (o.bus(k)) continue
            val prima = o.corsaPrima[k]
            for (i in prima until prima + o.corsaFermate[k] - 1) {
                val a = o.fermataNodo[i]
                val b = o.fermataNodo[i + 1]
                if (a == b || km(a, b) > SALTO_MASSIMO) continue
                (insiemi[a] ?: HashSet<Int>().also { insiemi[a] = it }).add(b)
                (insiemi[b] ?: HashSet<Int>().also { insiemi[b] = it }).add(a)
            }
        }
        Array(n) { insiemi[it]?.toIntArray() ?: IntArray(0) }
    }
    private val percorsi = HashMap<Long, List<IntArray>>()

    fun km(a: Int, b: Int): Double {
        val dx = (o.nodi[a].longitudine - o.nodi[b].longitudine) * 111.32 * cos((o.nodi[a].latitudine + o.nodi[b].latitudine) / 2 * PI / 180)
        val dy = (o.nodi[a].latitudine - o.nodi[b].latitudine) * 110.57
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Le strade da [a] a [b] lungo i binari, stazione per stazione, estremi compresi: la più corta e, se c'è, un'altra davvero diversa (da Roma a Napoli
     * si passa da Formia o da Cassino). Vuoto se non se ne trova una ragionevole.
     */
    fun percorsi(a: Int, b: Int): List<IntArray> = percorsi.getOrPut(a.toLong() shl 32 or b.toLong()) {
        val prima = cerca(a, b, emptySet())
        if (prima.isEmpty()) return@getOrPut emptyList()
        val usate = prima.toSet()
        val seconda = cerca(a, b, usate)
        listOf(prima) + listOfNotNull(seconda.takeIf { s -> s.count { it !in usate } * 3 > s.size && lungo(s) <= lungo(prima) * QUASI_UGUALE })
    }

    private fun lungo(p: IntArray): Double = (1 until p.size).sumOf { km(p[it - 1], p[it]) }

    /** Fra due strade si preferisce quella con le fermate più fitte, che segue meglio la linea; passare da [evitate] costa di più. */
    private fun cerca(a: Int, b: Int, evitate: Set<Int>): IntArray {
        val dritto = km(a, b)
        val massimo = dritto * 1.6 + 15
        val costo = HashMap<Int, Double>()
        val prima = HashMap<Int, Int>()
        val chiusi = HashSet<Int>()
        val aperti = ArrayList<Int>()
        costo[a] = 0.0
        aperti += a
        while (aperti.isNotEmpty()) {
            val i = aperti.indices.minByOrNull { costo.getValue(aperti[it]) + km(aperti[it], b) } ?: break
            val qui = aperti.removeAt(i)
            if (qui == b) {
                val fuori = ArrayList<Int>()
                var p: Int? = b
                while (p != null) {
                    fuori += p
                    p = prima[p]
                }
                return fuori.reversed().toIntArray()
            }
            if (!chiusi.add(qui)) continue
            for (v in vicini[qui]) {
                if (v in chiusi || km(a, v) + km(v, b) > massimo) continue
                val d = km(qui, v)
                val c = costo.getValue(qui) + d * (1 + d * 0.01) * if (v in evitate) 1.8 else 1.0
                if (c < (costo[v] ?: Double.MAX_VALUE)) {
                    if (v !in costo) aperti += v
                    costo[v] = c
                    prima[v] = qui
                }
            }
        }
        return IntArray(0)
    }

    companion object {
        /** Un salto più lungo non dice dove passa la linea. */
        private const val SALTO_MASSIMO = 40.0

        /** Un'altra strada conta solo se è lunga più o meno uguale: da Roma a Firenze nessuno passa da Grosseto. */
        private const val QUASI_UGUALE = 1.15
    }
}
