package it.miotreno.core.citta

import it.miotreno.core.tempo.OraRoma
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sqrt

/** I mezzi di una città, con i numeri del pacchetto (tools/citta/costruisci_citta.py). */
enum class ModoUrbano { TRAM, METRO, BUS, BATTELLO, FUNICOLARE, ASCENSORE, NAVETTA }

/** Un'azienda di trasporto: [nome] è quello scritto sui biglietti («ATAC»), vuoto se non si sa. */
data class AziendaUrbana(val nome: String, val attribuzione: String)

/**
 * Una linea: [nome] «B», «64»; [intero] se «Metro B» non basta («Marconi Express»); [colore] RGB, o null; [ultimo] il posto
 * dell'ultimo giorno con l'orario pubblicato.
 */
data class LineaUrbana(val modo: ModoUrbano, val nome: String, val intero: String, val azienda: AziendaUrbana, val colore: Int?, internal val ultimo: Int = 0)

data class FermataUrbana(val nome: String, val latitudine: Double, val longitudine: Double)

/** Un punto della città. */
data class Punto(val latitudine: Double, val longitudine: Double)

/**
 * La rete dei mezzi di una città con i suoi orari, dal pacchetto «MTU2» che la CI prepara ogni settimana dai dati di chi li
 * pubblica (il formato è descritto in tools/citta/costruisci_citta.py). Le corse che fanno lo stesso percorso con gli stessi
 * tempi sono un «profilo»: le fermate, i minuti dalla prima e l'elenco delle partenze.
 */
class ReteUrbana private constructor(
    /** Il primo giorno (dal 1970-01-01) e quanti ne copre. */
    val primoGiorno: Int,
    val giorni: Int,
    val aziende: List<AziendaUrbana>,
    val linee: List<LineaUrbana>,
    val fermate: List<FermataUrbana>,
    private val servizi: LongArray,
    internal val percorsoLinea: IntArray,
    internal val percorsoVerso: Array<String>,
    /** Le fermate del percorso n: da [percorsoInizio][n] a [percorsoInizio][n + 1] in [fila]. */
    internal val percorsoInizio: IntArray,
    internal val fila: IntArray,
    /** I profili del percorso n: da [percorsoProfili][n] a [percorsoProfili][n + 1]. */
    internal val percorsoProfili: IntArray,
    /** I minuti dalla prima fermata del profilo n: da [profiloTempi][n] in [tempi]. */
    internal val profiloTempi: IntArray,
    internal val tempi: ShortArray,
    private val profiloGruppi: IntArray,
    private val gruppoServizio: IntArray,
    private val gruppoInizio: IntArray,
    private val partenze: ShortArray,
) {
    internal val percorsi: Int get() = percorsoLinea.size
    internal val profili: Int get() = profiloTempi.size

    /** I percorsi che passano da ogni fermata, con il posto nella fila. */
    internal val passaggiInizio = IntArray(fermate.size + 1)
    internal val passaggiPercorso: IntArray
    internal val passaggiPosto: IntArray

    init {
        for (f in fila) passaggiInizio[f + 1]++
        for (i in fermate.indices) passaggiInizio[i + 1] += passaggiInizio[i]
        passaggiPercorso = IntArray(fila.size)
        passaggiPosto = IntArray(fila.size)
        val posto = passaggiInizio.copyOf()
        for (p in 0 until percorsi) for (i in percorsoInizio[p] until percorsoInizio[p + 1]) {
            val q = posto[fila[i]]++
            passaggiPercorso[q] = p
            passaggiPosto[q] = i - percorsoInizio[p]
        }
    }

    // Le fermate in caselle di circa 500 metri, per trovare quelle vicine senza guardarle tutte.
    private val caselle: Map<Long, IntArray> = HashMap<Long, MutableList<Int>>().also { m ->
        fermate.forEachIndexed { i, f -> m.getOrPut(casella(f.latitudine, f.longitudine)) { ArrayList() } += i }
    }.mapValues { it.value.toIntArray() }

    private fun casella(lat: Double, lon: Double): Long = ((lat / LATO).toLong() shl 32) or (lon / LATO).toLong()

    /** Le fermate entro [metri] in linea d'aria da un punto, con la distanza. */
    fun vicine(punto: Punto, metri: Double): List<Pair<Int, Double>> {
        val r = ceil(metri / METRI_GRADO / LATO).toInt()
        val rLon = ceil(metri / (METRI_GRADO * cos(punto.latitudine * PI / 180)) / LATO).toInt()
        val trovate = ArrayList<Pair<Int, Double>>()
        for (y in -r..r) for (x in -rLon..rLon) {
            for (i in caselle[casella(punto.latitudine + y * LATO, punto.longitudine + x * LATO)] ?: continue) {
                val d = metri(punto, fermate[i].punto)
                if (d <= metri) trovate += i to d
            }
        }
        return trovate
    }

    /**
     * Gli orari di un giorno: per ogni profilo le partenze, in minuti dalla mezzanotte, comprese quelle della sera prima che
     * girano dopo mezzanotte e quelle della mattina dopo.
     */
    internal class Giornata(
        val inizio: IntArray,
        val partenze: IntArray,
        /** Con la diretta: di quanti minuti è spostata ogni partenza, o [SOLO_ORARIO]; null senza. */
        val ritardi: IntArray? = null,
    ) {
        companion object {
            const val SOLO_ORARIO = Int.MIN_VALUE
        }
    }

    /** Le ultime due; l'elenco si sostituisce intero, perché le fermate e le ricerche possono chiederle insieme. */
    @Volatile
    private var giornate: List<Pair<Int, Giornata>> = emptyList()

    internal fun giornata(giorno: Int): Giornata? {
        giornate.firstOrNull { it.first == giorno }?.let { return it.second }
        val bit = IntArray(3) { nelPacchetto(giorno + it - 1) }
        if (bit[1] < 0) return null
        val inizio = IntArray(profili + 1)
        var tutte = IntArray(partenze.size + 1024)
        var n = 0
        for (p in 0 until profili) {
            inizio[p] = n
            for (g in profiloGruppi[p] until profiloGruppi[p + 1]) {
                val servizio = servizi[gruppoServizio[g]]
                for (s in 0..2) {
                    if (bit[s] < 0 || (servizio shr bit[s]) and 1L == 0L) continue
                    for (i in gruppoInizio[g] until gruppoInizio[g + 1]) {
                        val m = partenze[i].toInt() + (s - 1) * 1440
                        // Della sera prima restano le corse dopo mezzanotte, del giorno dopo quelle fino alle 6.
                        if (s == 0 && m < -180 || s == 2 && m > 1800) continue
                        if (n == tutte.size) tutte = tutte.copyOf(n * 2)
                        tutte[n++] = m
                    }
                }
            }
            tutte.ordina(inizio[p], n)
        }
        inizio[profili] = n
        val g = Giornata(inizio, tutte.copyOf(n))
        giornate = (giornate + (giorno to g)).takeLast(2)
        return g
    }

    /**
     * Il posto di [giorno] nel pacchetto; oltre la fine vale lo stesso giorno dell'ultima settimana, prima dell'inizio -1.
     */
    private fun nelPacchetto(giorno: Int): Int {
        val i = giorno - primoGiorno
        if (i < giorni) return maxOf(i, -1)
        fun festivo(g: Int) = OraRoma.festivo(g * 86_400_000L + 43_200_000L)
        // 1970-01-01 era giovedì: per le feste vale una domenica, per gli altri giorni l'ultimo uguale che non sia una festa.
        val settimana = if (festivo(giorno)) 6 else (giorno + 3) % 7
        val uguali = (giorni - 1 downTo 0).filter { (primoGiorno + it + 3) % 7 == settimana }
        return uguali.firstOrNull { settimana == 6 || !festivo(primoGiorno + it) } ?: uguali.firstOrNull() ?: (giorni - 1)
    }

    /** L'orario di [linea] per [giorno] non è ancora pubblicato: vale quello dell'ultimo giorno uguale. */
    internal fun indicativo(linea: LineaUrbana, giorno: Int): Boolean = giorno - primoGiorno > linea.ultimo

    companion object {
        const val FORMATO = "MTU2"

        /** Le strade allungano di un terzo la linea d'aria. */
        internal const val GIRO = 1.3
        internal const val METRI_GRADO = 111_195.0
        private const val LATO = 0.005

        internal val FermataUrbana.punto: Punto get() = Punto(latitudine, longitudine)

        /** La distanza in linea d'aria, in metri: in una città la terra è piatta. */
        fun metri(a: Punto, b: Punto): Double {
            val dy = (a.latitudine - b.latitudine) * METRI_GRADO
            val dx = (a.longitudine - b.longitudine) * METRI_GRADO * cos((a.latitudine + b.latitudine) / 2 * PI / 180)
            return sqrt(dx * dx + dy * dy)
        }

        /** I metri di strada, arrotondati a dieci. */
        fun strada(metri: Double): Int = (metri * GIRO / 10).toInt() * 10

        /** La rete dai byte del pacchetto, o null se non è integro: ogni riferimento deve stare nei limiti. */
        fun leggi(dati: ByteArray): ReteUrbana? = runCatching {
            require(dati.decodeToString(0, 4) == FORMATO)
            val lunghezza = (0..3).fold(0) { v, i -> v or ((dati[4 + i].toInt() and 0xFF) shl (8 * i)) }
            require(lunghezza in 1..MASSIMO)
            Lettore(Estrai.deflate(dati, 8, lunghezza)).rete()
        }.getOrNull()

        private const val MASSIMO = 16 * 1024 * 1024

        /** Ordina un pezzo dell'array: quasi sempre è già in ordine, a gruppi. */
        private fun IntArray.ordina(da: Int, a: Int) {
            for (i in da + 1 until a) if (this[i] < this[i - 1]) {
                sort(da, a)
                return
            }
        }
    }

    private class Lettore(private val b: ByteArray) {
        private var p = 0

        private fun v(): Int {
            var r = 0
            var s = 0
            while (true) {
                val x = b[p++].toInt()
                r = r or ((x and 127) shl s)
                if (x >= 0) return r
                s += 7
                require(s < 35)
            }
        }

        private fun z(): Int = v().let { (it ushr 1) xor -(it and 1) }

        private fun quanti(): Int = v().also { require(it in 0..b.size) }

        fun rete(): ReteUrbana {
            val primo = v()
            val giorni = v()
            require(giorni in 7..63)
            val testi = Array(quanti()) {
                val n = v()
                b.decodeToString(p, p + n).also { p += n }
            }
            val larghezza = (giorni + 7) / 8
            val servizi = LongArray(quanti()) {
                (0 until larghezza).fold(0L) { x, i -> x or ((b[p++].toLong() and 0xFF) shl (8 * i)) }
            }
            val aziende = List(quanti()) { AziendaUrbana(testi[v()], testi[v()]) }
            val linee = List(quanti()) {
                LineaUrbana(ModoUrbano.entries[v()], testi[v()], testi[v()], aziende[v()], v().let { c -> if (c == 0) null else c - 1 }, v())
            }
            var lat = 0
            var lon = 0
            val fermate = List(quanti()) {
                val nome = testi[v()]
                lat += z()
                lon += z()
                FermataUrbana(nome, lat / 1e5, lon / 1e5)
            }
            val n = quanti()
            val linea = IntArray(n)
            val inizio = IntArray(n + 1)
            val profiliDi = IntArray(n + 1)
            val fila = Interi()
            val profiloTempi = Interi()
            val tempi = Interi()
            val profiloGruppi = Interi()
            val gruppoServizio = Interi()
            val gruppoInizio = Interi()
            val partenze = Interi()
            val verso = Array(n) { i ->
                linea[i] = v().also { require(it < linee.size) }
                val direzione = testi[v()]
                val lunga = quanti()
                require(lunga >= 2)
                inizio[i] = fila.n
                var f = 0
                repeat(lunga) {
                    f += z()
                    require(f in fermate.indices)
                    fila += f
                }
                profiliDi[i] = profiloTempi.n
                repeat(quanti()) {
                    profiloTempi += tempi.n
                    var t = 0
                    tempi += 0
                    repeat(lunga - 1) {
                        t += v()
                        require(t <= 2880)
                        tempi += t
                    }
                    profiloGruppi += gruppoServizio.n
                    repeat(quanti()) {
                        gruppoServizio += v().also { s -> require(s < servizi.size) }
                        gruppoInizio += partenze.n
                        var m = 0
                        repeat(quanti()) {
                            m += v()
                            require(m <= 2880)
                            partenze += m
                        }
                    }
                }
                direzione
            }
            require(p == b.size)
            inizio[n] = fila.n
            profiliDi[n] = profiloTempi.n
            profiloGruppi += gruppoServizio.n
            gruppoInizio += partenze.n
            return ReteUrbana(
                primo, giorni, aziende, linee, fermate, servizi, linea, verso, inizio, fila.array(), profiliDi,
                profiloTempi.array(), tempi.corti(), profiloGruppi.array(), gruppoServizio.array(), gruppoInizio.array(), partenze.corti(),
            )
        }
    }

    private class Interi {
        private var dati = IntArray(1024)
        var n = 0
            private set

        operator fun plusAssign(x: Int) {
            if (n == dati.size) dati = dati.copyOf(n * 2)
            dati[n++] = x
        }

        fun array(): IntArray = dati.copyOf(n)
        fun corti(): ShortArray = ShortArray(n) { dati[it].toShort() }
    }
}
