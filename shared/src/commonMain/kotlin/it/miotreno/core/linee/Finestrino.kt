package it.miotreno.core.linee

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Una fermata del viaggio: [codice] come nell'orario, quando il treno arriva e riparte, e quanto doveva stare fermo secondo l'orario. */
data class FermataLinea(val codice: String, val nome: String, val arrivoMs: Long, val partenzaMs: Long, val sostaMs: Long = partenzaMs - arrivoMs)

/** Una cosa che si vede: da quando a quando, da che lato nel verso in cui va il treno in quel momento. [luogo] null è un'inversione. */
data class CosaVista(val luogo: LuogoVisto, val inizioMs: Long, val fineMs: Long, val destra: Boolean, /** Il lato rispetto a com'era il treno alla partenza. */ val destraAllaPartenza: Boolean, val alBuio: Boolean, /** Conta per scegliere il posto: non dopo un pezzo di linea sconosciuto. */ val conta: Boolean = true)

/** Una galleria, o [quante] una dopo l'altra con pochi secondi di luce in mezzo: allora [metri] è la somma. */
data class GalleriaVista(val inizioMs: Long, val fineMs: Long, val metri: Int, val quante: Int = 1)

/** Il treno riparte al contrario da [stazione]: destra e sinistra si scambiano. */
data class InversioneVista(val stazione: String, val quandoMs: Long)

/** Quanto vale un lato, e quello che conta di più. */
data class LatoVista(val punti: Double, val cose: List<CosaVista>, val minutiMare: Int)

/** Quello che succede fuori dal finestrino in un viaggio. */
class ViaggioVisto internal constructor(
    val cose: List<CosaVista>,
    val gallerie: List<GalleriaVista>,
    val inversioni: List<InversioneVista>,
    /** Lato alla partenza: sinistra e destra. */
    val sinistra: LatoVista,
    val destra: LatoVista,
    /** Minuti con il sole in faccia, seduti a sinistra o a destra (come alla partenza). */
    val soleSinistra: Int,
    val soleDestra: Int,
    /** Minuti di viaggio di cui si conosce la linea, e quanti al buio. */
    val minuti: Int,
    val minutiBuio: Int,
    val metri: Int,
    /** Tutte le fermate sono su linee conosciute. */
    val completo: Boolean,
    /** I tratti percorsi, con il verso: per la mappa delle linee fatte. */
    val passi: List<TrattoPercorso>,
    /** La direzione con cui il treno arriva all'ultima fermata, in duecentocinquantaseiesimi di giro; null se l'ultimo pezzo non si conosce. */
    val rottaArrivo: Int? = null,
    /**
     * Dalla partenza all'arrivo il treno è ripartito al contrario un numero dispari di volte: chi era in testa è in coda. null se in mezzo c'è un pezzo
     * che non si conosce (lo Stretto, con il treno sul traghetto).
     */
    val girato: Boolean? = false,
    /** La fermata dove comincia il pezzo che non si conosce, se dopo la linea si conosce di nuovo: il posto consigliato vale fin lì. */
    val finoA: String? = null,
) {
    /** Per la vista conviene la destra (true), la sinistra (false), o è uguale (null). */
    val latoVista: Boolean? get() {
        val piu = maxOf(sinistra.punti, destra.punti)
        val scarto = destra.punti - sinistra.punti
        return if (piu < MINIMO_PUNTI || abs(scarto) < maxOf(MINIMO_SCARTO, piu * QUOTA_SCARTO)) null else scarto > 0
    }

    /** Per stare all'ombra conviene la destra (true), la sinistra (false), o è uguale (null). */
    val latoOmbra: Boolean? get() {
        val piu = maxOf(soleSinistra, soleDestra)
        val scarto = soleSinistra - soleDestra
        return if (piu < MINIMO_SOLE || abs(scarto) < maxOf(MINIMO_SOLE, piu / 4)) null else scarto > 0
    }

    private companion object {
        const val MINIMO_PUNTI = 4.0
        const val MINIMO_SCARTO = 3.0
        const val QUOTA_SCARTO = 0.22
        const val MINIMO_SOLE = 8
    }
}

/**
 * Che cosa si vede dal treno, da che parte, e dove batte il sole: si mette il treno sulla linea vera minuto per minuto, fra una fermata e l'altra. Tutto
 * sul telefono, senza rete.
 */
object Finestrino {
    private val VELOCI = setOf("FR", "FA", "FB", "ITA", "ITALO", "EC", "TGV", "INOUI", "OUIGO")
    private const val FERMARSI = 40_000.0
    /** Fino a cinque minuti di sosta, se c'è una strada che tira dritto il treno fa quella; fino a tre non fa in tempo a invertire in nessun caso. */
    private const val TIRA_DRITTO = 5 * 60_000L
    private const val SOSTA_BREVE = 3 * 60_000L
    /** Quanto può essere più lunga la strada che evita l'inversione: il raccordo di Pisa sono quasi quattro chilometri. */
    private const val GIRO_MASSIMO = 8_000

    /** La strada di un treno [sigla] fra due fermate, in [minuti]: quella veloce se è un treno veloce, o se sulla linea normale non farebbe in tempo. */
    fun strada(linee: Linee, da: String, a: String, sigla: String, minuti: Double): PercorsoLinea? {
        val veloce = linee.percorso(da, a, true)
        if (sigla.substringBefore(' ') in VELOCI) return veloce
        val normale = linee.percorso(da, a, false) ?: return veloce
        return if (veloce != null && minuti > 3 && normale.secondi / 60 > minuti * 1.12 && veloce.secondi < normale.secondi) veloce else normale
    }

    /**
     * Le strade fra le fermate [note], una per coppia (null se non si sa). Un treno che sta fermo due minuti non inverte: se le due strade più corte lo
     * farebbero invertire, si cerca prima una strada che tira dritto (il raccordo di Pisa), poi si prova senza la fermata, che allora nel catalogo è nel
     * posto sbagliato (a Soccavo e a Piave sono scambiate): in quel caso si toglie da [note].
     */
    internal fun strade(linee: Linee, sigla: String, note: MutableList<FermataLinea>): List<PercorsoLinea?> {
        fun minuti(da: FermataLinea, a: FermataLinea) = (a.arrivoMs - da.partenzaMs).coerceAtLeast(0) / 60_000.0
        fun fra(da: FermataLinea, a: FermataLinea) = strada(linee, da.codice, a.codice, sigla, minuti(da, a))
        val veloce = sigla.substringBefore(' ') in VELOCI
        val vie = note.zipWithNext { a, b -> fra(a, b) }.toMutableList()
        var i = 1
        while (i < vie.size) {
            val p = vie[i - 1]
            val q = vie[i]
            // Un treno veloce con la stessa ora due volte (Italo, certi giorni) non dice quanto sta fermo: a Roma Termini inverte davvero.
            val ferma = note[i].sostaMs <= TIRA_DRITTO && (note[i].sostaMs > 0 || !veloce)
            if (p == null || q == null || !ferma || !linee.inverte(p, q)) { i++; continue }
            val dopo = linee.dritto(p, note[i].codice, note[i + 1].codice, veloce)?.takeIf { it.metri <= q.metri + GIRO_MASSIMO }
            val prima = linee.drittoPrima(note[i - 1].codice, note[i].codice, q, veloce)?.takeIf { x ->
                x.metri <= p.metri + GIRO_MASSIMO && vie.getOrNull(i - 2).let { v -> v == null || linee.inverte(v, x) == linee.inverte(v, p) }
            }
            if (dopo != null && (prima == null || dopo.metri - q.metri <= prima.metri - p.metri)) { vie[i] = dopo; i++; continue }
            if (prima != null) { vie[i - 1] = prima; i++; continue }
            // Dove la sosta non è scritta (certe ferrovie mettono la stessa ora) ci vuole più prudenza.
            val senza = if (note[i].sostaMs > SOSTA_BREVE) null else fra(note[i - 1], note[i + 1])
            if (senza != null && p.metri + q.metri - senza.metri in -1_000..(if (note[i].sostaMs <= 0) 2_500 else 6_000)) {
                note.removeAt(i)
                vie[i - 1] = senza
                vie.removeAt(i)
                // Tolta una, la fermata prima può sembrare un'inversione: si riguarda.
                i = (i - 1).coerceAtLeast(1)
                continue
            }
            i++
        }
        return vie
    }

    fun calcola(linee: Linee, sigla: String, fermate: List<FermataLinea>): ViaggioVisto? {
        val note = fermate.filter { linee.conosce(it.codice) }.toMutableList()
        if (note.size < 2) return null
        val conosciute = note.size == fermate.size
        val vie = strade(linee, sigla, note)
        val cose = ArrayList<CosaVista>()
        val gallerie = ArrayList<GalleriaVista>()
        val inversioni = ArrayList<InversioneVista>()
        val passi = ArrayList<TrattoPercorso>()
        val punti = DoubleArray(2)
        val sole = DoubleArray(2)
        var minuti = 0.0
        var buio = 0.0
        var metri = 0
        var girato = false
        var prima: PercorsoLinea? = null
        var completo = conosciute
        // Dopo un pezzo sconosciuto non si sa più com'è girato il treno: quello che si vede dopo non fa scegliere un posto.
        var buco: String? = null
        var finoA: String? = null
        for (i in vie.indices) {
            val da = note[i]
            val a = note[i + 1]
            // Due fermate nello stesso minuto: l'orario è arrotondato, il treno mezzo minuto ce lo mette.
            val durata = (a.arrivoMs - da.partenzaMs).coerceAtLeast(30_000L).toDouble()
            val p = vie[i]
            if (p == null) { completo = false; prima = null; if (passi.isNotEmpty() && buco == null) buco = da.nome; continue }
            finoA = buco
            val perso = finoA != null
            if (prima != null && linee.inverte(prima, p)) {
                girato = !girato
                inversioni += InversioneVista(da.nome, da.partenzaMs)
            }
            prima = p
            passi += p.passi
            metri += p.metri
            // Il tempo si divide come andrebbe un treno su quei binari, con un po' in più per partire e fermarsi.
            val veloce = sigla.substringBefore(' ') in VELOCI
            val fermarsi = min(FERMARSI, durata * 0.12)
            val passo = (durata - 2 * fermarsi) / p.passi.sumOf { x -> linee.tratti[x.tratto].let { if (veloce) it.secondiVeloce else it.secondi } }.coerceAtLeast(1.0)
            var ora = da.partenzaMs + fermarsi
            for (x in p.passi) {
                val t = linee.tratti[x.tratto]
                val dura = (if (veloce) t.secondiVeloce else t.secondi) * passo
                fun quando(m: Double): Long = (ora + dura * (if (x.alContrario) 1 - m / t.metri else m / t.metri).coerceIn(0.0, 1.0)).toLong()
                for (g in t.gallerie.indices step 2) {
                    val uno = quando(t.gallerie[g].toDouble())
                    val due = quando((t.gallerie[g] + t.gallerie[g + 1]).toDouble())
                    gallerie += GalleriaVista(minOf(uno, due), maxOf(uno, due), t.gallerie[g + 1])
                }
                for (v in t.viste) {
                    val uno = quando(v.inizio.toDouble())
                    val due = quando((v.inizio + v.lungo).toDouble())
                    val destra = v.destra != x.alContrario
                    cose += CosaVista(linee.luoghi[v.luogo], minOf(uno, due), maxOf(uno, due), destra, destra != girato, false, !perso)
                }
                // Il sole e le montagne, un chilometro alla volta.
                val celle = maxOf(1, (t.metri + 999) / 1000)
                val dentro = BooleanArray(celle)
                for (g in t.gallerie.indices step 2) for (c in 0 until celle) {
                    val m = (c + 0.5) * t.metri / celle
                    if (m >= t.gallerie[g] && m <= t.gallerie[g] + t.gallerie[g + 1]) dentro[c] = true
                }
                for (c in 0 until celle) {
                    val m = (c + 0.5) * t.metri / celle
                    val quanto = dura / celle / 60_000
                    minuti += quanto
                    val (la, lo, rotta) = punto(t, m, x.alContrario)
                    val s = Sole.posizione(quando(m), la, lo)
                    if (s.altezza < CREPUSCOLO) { buio += quanto; continue }
                    if (dentro[c] || perso) continue
                    val byte = if (c < t.monti.size) t.monti[c].toInt() and 0xFF else 0
                    val monteDestra = (if (x.alContrario) byte and 3 else byte shr 2 and 3) * quanto * PESO_MONTI
                    val monteSinistra = (if (x.alContrario) byte shr 2 and 3 else byte and 3) * quanto * PESO_MONTI
                    punti[if (girato) 0 else 1] += monteDestra
                    punti[if (girato) 1 else 0] += monteSinistra
                    if (s.altezza in SOLE_BASSO..SOLE_ALTO) {
                        val angolo = (s.azimut - rotta).mod(360.0)
                        if (abs(sin(angolo * PI / 180)) > 0.35) sole[if ((angolo < 180) != girato) 1 else 0] += quanto
                    }
                }
                ora += dura
            }
        }
        if (passi.isEmpty()) return null
        val unite = unisci(cose).map { it.copy(alBuio = Sole.posizione((it.inizioMs + it.fineMs) / 2, ITALIA_LAT, ITALIA_LON).altezza < CREPUSCOLO) }
        val pesi = unite.map { c -> if (c.alBuio || !c.conta) 0.0 else valore(c) }
        for ((c, v) in unite.zip(pesi)) punti[if (c.destraAllaPartenza) 1 else 0] += v
        fun lato(destra: Boolean): LatoVista {
            val sue = unite.zip(pesi).filter { it.first.destraAllaPartenza == destra && it.second > 0 }
            return LatoVista(
                punti[if (destra) 1 else 0],
                sue.groupBy { it.first.luogo }.map { (_, v) -> v.maxBy { it.second }.first to v.sumOf { it.second } }.sortedByDescending { it.second }.map { it.first },
                sue.filter { it.first.luogo.genere == GenereLuogo.MARE }.sumOf { it.first.fineMs - it.first.inizioMs }.let { (it / 60_000L).toInt() },
            )
        }
        return ViaggioVisto(
            unite, unisciGallerie(gallerie), inversioni, lato(false), lato(true), sole[0].toInt(), sole[1].toInt(), minuti.toInt(), buio.toInt(), metri, completo, passi,
            if (vie.last() == null || fermate.last().codice != note.last().codice) null else linee.rottaFinale(passi.last()), if (vie.any { it == null }) null else girato, finoA,
        )
    }

    /** Un minuto di mare vale tre; un castello famoso visto per un attimo vale quanto un minuto di lago. */
    private fun valore(c: CosaVista): Double {
        val minuti = (c.fineMs - c.inizioMs) / 60_000.0
        return when (c.luogo.genere) {
            GenereLuogo.MARE, GenereLuogo.LAGUNA -> minuti * 3.0
            GenereLuogo.LAGO -> minuti * (1.5 + c.luogo.importanza / 160.0)
            GenereLuogo.MONTAGNA -> min(minuti, 12.0) * c.luogo.importanza / 260.0
            else -> min(1.0 + minuti, 4.0) * c.luogo.importanza / 160.0
        }
    }

    /** La stessa cosa vista da due tratti di seguito, o sparita per meno di un minuto e mezzo, è una sola. */
    private fun unisci(cose: List<CosaVista>): List<CosaVista> {
        val fuori = ArrayList<CosaVista>()
        for (gruppo in cose.groupBy { Pair(it.luogo, it.destra) }.values) {
            var ultima: CosaVista? = null
            for (c in gruppo.sortedBy { it.inizioMs }) {
                val u = ultima
                ultima = if (u != null && u.destraAllaPartenza == c.destraAllaPartenza && c.inizioMs - u.fineMs < BUCO) u.copy(fineMs = maxOf(u.fineMs, c.fineMs)) else { if (u != null) fuori += u; c }
            }
            if (ultima != null) fuori += ultima
        }
        return fuori.sortedBy { it.inizioMs }
    }

    /** Due gallerie a pochi secondi l'una dall'altra, per chi telefona, sono una. */
    private fun unisciGallerie(g: List<GalleriaVista>): List<GalleriaVista> {
        val fuori = ArrayList<GalleriaVista>()
        for (x in g.sortedBy { it.inizioMs }) {
            val u = fuori.lastOrNull()
            if (u != null && x.inizioMs - u.fineMs < 8_000) {
                // Attaccate: la stessa galleria, divisa fra due tratti della linea.
                val stessa = x.inizioMs - u.fineMs < 700
                fuori[fuori.size - 1] = GalleriaVista(u.inizioMs, maxOf(u.fineMs, x.fineMs), u.metri + x.metri, u.quante + if (stessa) 0 else 1)
            } else {
                fuori += x
            }
        }
        return fuori
    }

    /** Latitudine, longitudine e rotta (gradi da nord, in senso orario) a [metri] dall'inizio del tratto. */
    private fun punto(t: TrattoLinea, metri: Double, alContrario: Boolean): Triple<Double, Double, Double> {
        var fatti = 0.0
        val p = t.punti
        val n = p.size / 2
        for (i in 1 until n) {
            val lungo = Linee.km(p[2 * i - 2] / 1e5, p[2 * i - 1] / 1e5, p[2 * i] / 1e5, p[2 * i + 1] / 1e5) * 1000
            if (fatti + lungo >= metri || i == n - 1) {
                val f = if (lungo > 0) ((metri - fatti) / lungo).coerceIn(0.0, 1.0) else 0.0
                val la1 = p[2 * i - 2] / 1e5
                val lo1 = p[2 * i - 1] / 1e5
                val la2 = p[2 * i] / 1e5
                val lo2 = p[2 * i + 1] / 1e5
                val rotta = atan2((lo2 - lo1) * cos(la1 * PI / 180), la2 - la1) * 180 / PI + if (alContrario) 180 else 0
                return Triple(la1 + (la2 - la1) * f, lo1 + (lo2 - lo1) * f, rotta.mod(360.0))
            }
            fatti += lungo
        }
        return Triple(p[0] / 1e5, p[1] / 1e5, 0.0)
    }

    private const val BUCO = 90_000L
    private const val PESO_MONTI = 0.3
    /** Sotto i quattro gradi sotto l'orizzonte dal finestrino si vede il proprio riflesso. */
    private const val CREPUSCOLO = -4.0
    private const val SOLE_BASSO = 2.0
    private const val SOLE_ALTO = 62.0
    private const val ITALIA_LAT = 42.5
    private const val ITALIA_LON = 12.5
}
