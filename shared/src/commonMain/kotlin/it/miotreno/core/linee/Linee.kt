package it.miotreno.core.linee

import it.miotreno.core.testi.Lingua
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.cos

/** Che cosa si vede dal finestrino, nell'ordine di tools/linee/costruisci_linee.py. */
enum class GenereLuogo { MARE, LAGUNA, LAGO, MONTAGNA, CASTELLO, ABBAZIA, SANTUARIO, ARCHEOLOGIA, VILLA, FARO, TORRE, PONTE, ISOLA, BORGO }

class LuogoVisto internal constructor(val genere: GenereLuogo, val importanza: Int, val latitudine: Double, val longitudine: Double, private val nomi: Map<Lingua, String>) {
    /** Il nome nella lingua dell'app, se è diverso da quello italiano. Vuoto per il mare. */
    fun nome(lingua: Lingua): String = nomi[lingua] ?: nomi[Lingua.EN].takeIf { lingua != Lingua.IT } ?: nomi[Lingua.IT] ?: ""
}

/** Una cosa che si vede da un tratto: da [inizio] per [lungo] metri, a destra o a sinistra nel verso del tratto. */
internal class VistaTratto(val inizio: Int, val lungo: Int, val luogo: Int, val destra: Boolean)

/** Un pezzo di binario fra due bivi o fermate. */
internal class TrattoLinea(
    val da: Int,
    val a: Int,
    val metri: Int,
    val secondi: Double,
    val secondiVeloce: Double,
    val direzioneDa: Double,
    val direzioneA: Double,
    /** Latitudine e longitudine, a coppie, in centomillesimi di grado. */
    val punti: IntArray,
    /** Inizio e lunghezza, a coppie, in metri. */
    val gallerie: IntArray,
    val viste: List<VistaTratto>,
    /** Un byte a chilometro: quanto si alzano le montagne a sinistra (bit 0-1) e a destra (2-3). */
    val monti: ByteArray,
)

/** Un tratto percorso, dritto o al contrario. */
data class TrattoPercorso(val tratto: Int, val alContrario: Boolean)

/** La strada di un treno fra due fermate. */
class PercorsoLinea internal constructor(val passi: List<TrattoPercorso>, val metri: Int, val secondi: Double)

/**
 * Le linee vere: dove passano i binari, le gallerie e quello che si vede, da che lato. Costruito in CI da tools/linee/costruisci_linee.py con i dati di
 * OpenStreetMap, Wikidata e Copernicus; il formato «MTL1» è descritto lì. Sta nell'app accanto all'orario.
 */
class Linee private constructor(
    val giorno: Int,
    val luoghi: List<LuogoVisto>,
    private val stazioni: Map<String, IntArray>,
    private val nodi: Int,
    internal val tratti: List<TrattoLinea>,
) {
    /** Per ogni nodo gli stati (tratto * 2, più uno se al contrario) che ne partono. */
    private val uscite: Array<IntArray> = run {
        val conto = IntArray(nodi)
        for (t in tratti) { conto[t.da]++; conto[t.a]++ }
        val fuori = Array(nodi) { IntArray(conto[it]) }
        tratti.forEachIndexed { i, t ->
            fuori[t.da][--conto[t.da]] = i * 2
            fuori[t.a][--conto[t.a]] = i * 2 + 1
        }
        fuori
    }
    /** Le strade già cercate. Si chiede da più thread insieme: la mappa non cambia mai, se ne fa una nuova. */
    @Volatile
    private var fatti: Map<Triple<String, String, Boolean>, PercorsoLinea?> = emptyMap()

    val metriTotali: Long = tratti.sumOf { it.metri.toLong() }

    fun conosce(codice: String): Boolean = codice in stazioni

    private fun arrivo(stato: Int) = tratti[stato shr 1].let { if (stato and 1 == 0) it.a else it.da }
    private fun direzioneInizio(stato: Int) = tratti[stato shr 1].let { if (stato and 1 == 0) it.direzioneDa else (it.direzioneA + 128) % 256 }
    private fun direzioneFine(stato: Int) = tratti[stato shr 1].let { if (stato and 1 == 0) it.direzioneA else (it.direzioneDa + 128) % 256 }

    /**
     * La strada fra due fermate una dopo l'altra (codici come in [it.miotreno.core.orario.Orario]), senza inversioni in mezzo: per i treni [veloce] conta
     * l'alta velocità, per gli altri la linea normale. null se una delle due non è su una linea conosciuta.
     */
    fun percorso(da: String, a: String, veloce: Boolean): PercorsoLinea? {
        val quale = Triple(da, a, veloce)
        // Una lettura sola: intanto un altro thread può mettere al suo posto una mappa che questa voce non ce l'ha.
        val note = fatti
        if (quale in note) return note[quale]
        return cerca(da, a, veloce).also { fatti = fatti + (quale to it) }
    }

    /**
     * La strada da [da] ad [a] di un treno che a [da] è arrivato con [prima] e tira dritto: a Pisa chi va da Genova a Livorno esce dall'altra parte e fa
     * il giro del raccordo. null se senza invertire non si arriva.
     */
    internal fun dritto(prima: PercorsoLinea, da: String, a: String, veloce: Boolean): PercorsoLinea? = cerca(da, a, veloce, direzioneFine(stato(prima.passi.last())))

    /** Lo stesso, ma è la strada prima della fermata che cambia: da [da] ad [a], per ripartire dritto con [dopo]. */
    internal fun drittoPrima(da: String, a: String, dopo: PercorsoLinea, veloce: Boolean): PercorsoLinea? =
        cerca(a, da, veloce, (direzioneInizio(stato(dopo.passi.first())) + 128) % 256)?.let { p ->
            PercorsoLinea(p.passi.asReversed().map { TrattoPercorso(it.tratto, !it.alContrario) }, p.metri, p.secondi)
        }

    private fun stato(p: TrattoPercorso) = p.tratto * 2 + if (p.alContrario) 1 else 0

    /** Con [verso] il treno parte solo in quella direzione. */
    private fun cerca(da: String, a: String, veloce: Boolean, verso: Double? = null): PercorsoLinea? {
        val partenze = stazioni[da] ?: return null
        val arrivi = stazioni[a]?.toHashSet() ?: return null
        val costo = DoubleArray(tratti.size * 2) { Double.MAX_VALUE }
        val prima = IntArray(tratti.size * 2) { -1 }
        val chiuso = BooleanArray(tratti.size * 2)
        val coda = Coda()
        fun secondi(stato: Int) = tratti[stato shr 1].let { if (veloce) it.secondiVeloce else it.secondi }
        for (n in partenze) for (s in uscite[n]) {
            if (verso != null && angolo(direzioneInizio(s), verso) > SVOLTA_MASSIMA) continue
            val c = secondi(s)
            if (c < costo[s]) { costo[s] = c; coda.metti(c, s) }
        }
        while (true) {
            val s = coda.togli()
            if (s < 0) return null
            if (chiuso[s]) continue
            chiuso[s] = true
            val n = arrivo(s)
            if (n in arrivi) {
                val giro = ArrayList<TrattoPercorso>()
                var x = s
                while (x >= 0) { giro += TrattoPercorso(x shr 1, x and 1 == 1); x = prima[x] }
                giro.reverse()
                return PercorsoLinea(giro, giro.sumOf { tratti[it.tratto].metri }, costo[s])
            }
            if (costo[s] > MASSIMO_SECONDI) return null
            for (v in uscite[n]) {
                if (chiuso[v] || v shr 1 == s shr 1) continue
                val g = angolo(direzioneInizio(v), direzioneFine(s))
                if (g > SVOLTA_MASSIMA) continue
                val c = costo[s] + secondi(v) + g * 0.15
                if (c < costo[v]) { costo[v] = c; prima[v] = s; coda.metti(c, v) }
            }
        }
    }

    internal fun rottaFinale(p: TrattoPercorso): Int = direzioneFine(stato(p)).toInt()

    /** Fra due percorsi uno dopo l'altro il treno riparte da dove è arrivato: a Milano Centrale, a Firenze, a Roma Termini. */
    internal fun inverte(prima: PercorsoLinea, dopo: PercorsoLinea): Boolean =
        angolo(direzioneInizio(stato(dopo.passi.first())), direzioneFine(stato(prima.passi.last()))) > INVERSIONE

    /** Una coda con priorità piccola: qui non c'è quella di Java. */
    private class Coda {
        private var chiavi = DoubleArray(256)
        private var valori = IntArray(256)
        private var n = 0

        fun metti(k: Double, v: Int) {
            if (n == chiavi.size) { chiavi = chiavi.copyOf(n * 2); valori = valori.copyOf(n * 2) }
            var i = n++
            while (i > 0) {
                val p = (i - 1) shr 1
                if (chiavi[p] <= k) break
                chiavi[i] = chiavi[p]; valori[i] = valori[p]
                i = p
            }
            chiavi[i] = k; valori[i] = v
        }

        fun togli(): Int {
            if (n == 0) return -1
            val fuori = valori[0]
            val k = chiavi[--n]
            val v = valori[n]
            var i = 0
            while (true) {
                var f = 2 * i + 1
                if (f >= n) break
                if (f + 1 < n && chiavi[f + 1] < chiavi[f]) f++
                if (k <= chiavi[f]) break
                chiavi[i] = chiavi[f]; valori[i] = valori[f]
                i = f
            }
            if (n > 0) { chiavi[i] = k; valori[i] = v }
            return fuori
        }
    }

    companion object {
        /** Il formato che questo codice legge. */
        const val FORMATO = "MTL1"
        private const val MASSIMO_SECONDI = 12 * 3600.0
        /** In duecentocinquantaseiesimi di giro: i binari non fanno angoli. */
        private const val SVOLTA_MASSIMA = 38.0
        private const val INVERSIONE = 72.0

        private fun angolo(a: Double, b: Double): Double = abs(a - b).let { if (it > 128) 256 - it else it }

        /** Le linee dai byte del file, o null se non è un file [FORMATO] integro. */
        fun leggi(dati: ByteArray): Linee? = runCatching { Lettore(dati).linee() }.getOrNull()

        internal fun km(la1: Double, lo1: Double, la2: Double, lo2: Double): Double {
            val dx = (lo1 - lo2) * 111.32 * cos((la1 + la2) / 2 * kotlin.math.PI / 180)
            val dy = (la1 - la2) * 110.574
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
    }

    private class Lettore(private val b: ByteArray) {
        private var p = 0
        private fun u8(): Int = b[p++].toInt() and 0xFF
        private fun i32(): Int = u8() or (u8() shl 8) or (u8() shl 16) or (u8() shl 24)
        private fun n(): Int {
            var v = 0
            var s = 0
            while (true) {
                val x = u8()
                v = v or ((x and 127) shl s)
                if (x < 128) return v
                s += 7
                require(s < 32)
            }
        }
        private fun z(): Int = n().let { if (it and 1 == 0) it shr 1 else -((it + 1) shr 1) }
        private fun testo(): String { val l = n(); val s = b.decodeToString(p, p + l); p += l; return s }

        fun linee(): Linee {
            require(b.decodeToString(0, 4) == FORMATO)
            p = 4
            val giorno = i32()
            val lingue = listOf(Lingua.IT, Lingua.EN, Lingua.FR, Lingua.ES, Lingua.DE, Lingua.PT)
            val luoghi = List(n()) {
                val genere = GenereLuogo.entries[u8()]
                val importanza = u8()
                val la = i32() / 1e5
                val lo = i32() / 1e5
                LuogoVisto(genere, importanza, la, lo, List(u8()) { lingue[u8()] to testo() }.toMap())
            }
            val stazioni = HashMap<String, IntArray>()
            repeat(n()) { stazioni[testo()] = IntArray(n()) { n() } }
            var massimo = -1
            val tratti = List(n()) {
                val da = n()
                val a = n()
                massimo = maxOf(massimo, da, a)
                val metri = n()
                val normale = n() / 10.0
                val veloce = n() / 10.0
                val dirDa = u8().toDouble()
                val dirA = u8().toDouble()
                val quanti = n()
                val punti = IntArray(quanti * 2)
                punti[0] = i32()
                punti[1] = i32()
                for (i in 1 until quanti) { punti[2 * i] = punti[2 * i - 2] + z(); punti[2 * i + 1] = punti[2 * i - 1] + z() }
                val gallerie = IntArray(n() * 2)
                var fine = 0
                for (i in gallerie.indices step 2) {
                    val inizio = fine + z()
                    val lungo = n()
                    gallerie[i] = inizio * 10
                    gallerie[i + 1] = lungo * 10
                    fine = inizio + lungo
                }
                val viste = List(n()) {
                    val inizio = n() * 100
                    val lungo = n() * 100
                    val k = n()
                    require(k shr 1 < luoghi.size)
                    VistaTratto(inizio, lungo, k shr 1, k and 1 == 1)
                }
                val celle = n()
                val monti = b.copyOfRange(p, p + celle)
                p += celle
                TrattoLinea(da, a, metri, normale, veloce, dirDa, dirA, punti, gallerie, viste, monti)
            }
            require(p == b.size && stazioni.values.all { s -> s.all { it in 0..massimo } })
            return Linee(giorno, luoghi, stazioni, massimo + 1, tratti)
        }
    }
}
