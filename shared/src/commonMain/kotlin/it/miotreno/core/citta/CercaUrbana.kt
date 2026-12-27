package it.miotreno.core.citta

import it.miotreno.core.citta.ReteUrbana.Companion.punto
import kotlin.math.ceil

/** Un pezzo di viaggio in città, in minuti dalla mezzanotte del giorno cercato. [linea] null: a piedi. */
data class PezzoUrbano(
    val linea: LineaUrbana?,
    /** Dove va il mezzo («Rebibbia»). */
    val verso: String,
    /** Le fermate dove si sale e si scende; vuoti alle estremità del viaggio (l'indirizzo, la stazione). */
    val da: String,
    val a: String,
    val parte: Int,
    val arriva: Int,
    /** Quante fermate, compresa quella dove si scende. */
    val fermate: Int,
    /** I metri di strada, a piedi. */
    val metri: Int,
    val puntoDa: Punto,
    val puntoA: Punto,
    val indicativo: Boolean = false,
    /** Con la diretta: di quanti minuti il mezzo è in ritardo, già contati in [parte] e [arriva]; null se si sa solo l'orario. */
    val ritardo: Int? = null,
    /** Quale corsa è nel pacchetto, e dove si sale e si scende: serve per guardarla di nuovo in diretta. */
    internal val profilo: Int = -1,
    internal val partenza: Int = 0,
    internal val postoDa: Int = 0,
    internal val postoA: Int = 0,
)

/** Un viaggio in città: [parte] quando si esce, [arriva] quando si è là. */
data class ViaggioUrbano(val pezzi: List<PezzoUrbano>) {
    val parte: Int get() = pezzi.first().parte
    val arriva: Int get() = pezzi.last().arriva
    val mezzi: Int get() = pezzi.count { it.linea != null }
}

/**
 * Come si cammina: il passo e quanto al massimo per ogni tratto, dalle preferenze di viaggio. Il massimo vale se c'è un'altra
 * strada: chi abita a venti minuti dalla prima fermata deve comunque arrivarci.
 */
data class Cammino(val metriMinuto: Int = 60, val massimoMinuti: Int = 15) {
    /** I minuti per [metri] in linea d'aria. */
    fun minuti(metri: Double): Int = ceil(metri * ReteUrbana.GIRO / metriMinuto).toInt()

    /** Il massimo per un tratto, in metri in linea d'aria. */
    val metri: Double get() = massimoMinuti * metriMinuto / ReteUrbana.GIRO
}

/**
 * Cerca il viaggio in città con metro, tram, bus e un po' di strada a piedi (RAPTOR: un giro per ogni mezzo preso). In avanti
 * trova l'arrivo più presto partendo a una certa ora; all'indietro l'uscita più tardi per arrivare entro un'ora.
 */
class CercaUrbana internal constructor(val rete: ReteUrbana, internal val vivi: NomiVivi?) {
    constructor(rete: ReteUrbana) : this(rete, null)

    /** Le fermate con chi ci passa. */
    val fermate: Fermate by lazy { Fermate(rete) }

    /** I mezzi in diretta di cui tenere conto nelle ricerche, messi e tolti da chi le fa; null: solo l'orario. */
    internal var diretta: Diretta? = null

    /** Le fermate vicine a ogni fermata, a piedi: si calcolano la prima volta che servono. */
    private val piedi = arrayOfNulls<IntArray>(rete.fermate.size)

    var cammino = Cammino()
        set(valore) {
            if (valore != field) piedi.fill(null)
            field = valore
        }

    /** [da] → [a] partendo dalle [minuti] del [giorno] (dal 1970-01-01), o null. */
    fun parti(da: Punto, a: Punto, giorno: Int, minuti: Int): ViaggioUrbano? {
        val primo = Ricerca(da, a, giorno, minuti, avanti = true).viaggio() ?: return null
        // Per arrivare alla stessa ora spesso si può uscire dopo, senza aspettare a un cambio.
        val dopo = arriva(da, a, giorno, primo.arriva) ?: return primo
        return if (dopo.parte >= minuti && peso(dopo) < peso(primo)) dopo else primo
    }

    private fun peso(v: ViaggioUrbano): Int = v.arriva - v.parte + v.mezzi * PESO_CAMBIO + v.pezzi.sumOf { if (it.linea == null) (it.arriva - it.parte) / 2 else 0 }

    /** [da] → [a] arrivando entro le [minuti] del [giorno], uscendo il più tardi possibile. */
    fun arriva(da: Punto, a: Punto, giorno: Int, minuti: Int): ViaggioUrbano? = Ricerca(a, da, giorno, minuti, avanti = false).viaggio()

    /**
     * Come [arriva], ma uscendo alla stessa ora si prende la strada migliore: cercando all'indietro si può restare sul bus una
     * fermata di troppo e tornare a piedi alla stazione.
     */
    fun entro(da: Punto, a: Punto, giorno: Int, minuti: Int): ViaggioUrbano? {
        val v = arriva(da, a, giorno, minuti) ?: return null
        val diretto = Ricerca(da, a, giorno, v.parte, avanti = true).viaggio() ?: return v
        return if (diretto.arriva <= minuti && peso(diretto) < peso(v)) diretto else v
    }

    /**
     * Quanti minuti servono da [da] a ognuno dei [punti] uscendo alle [minuti], attese comprese (o, con [avanti] falso, da
     * ognuno dei [punti] a [da] arrivando entro le [minuti]): per scegliere la stazione. -1 se non ci si arriva.
     */
    fun minutiPer(da: Punto, punti: List<Punto>, giorno: Int, minuti: Int, avanti: Boolean): IntArray {
        val r = Ricerca(da, null, giorno, minuti, avanti)
        return IntArray(punti.size) { r.versoPunto(punti[it])?.first ?: -1 }
    }

    private fun vicineA(s: Int): IntArray = piedi[s] ?: run {
        val vicine = rete.vicine(rete.fermate[s].punto, minOf(CAMBIO_METRI, cammino.metri)).filter { it.first != s }
        IntArray(vicine.size * 2) { i -> vicine[i / 2].let { (f, m) -> if (i % 2 == 0) f else cammino.minuti(m) } }.also { piedi[s] = it }
    }

    /**
     * I tempi sono «costi» che crescono dall'inizio della ricerca: minuti dopo la partenza in avanti, minuti prima
     * dell'arrivo all'indietro. Così il calcolo è uno solo.
     */
    private inner class Ricerca(private val inizio: Punto, private val fine: Punto?, private val giorno: Int, private val minuti: Int, private val avanti: Boolean) {
        private val n = rete.fermate.size
        private val giornata = rete.giornata(giorno)?.let { g -> diretta?.takeIf { it.giorno == giorno }?.applica(g, rete.profili) ?: g }

        /** Per ogni giro il costo a cui si è alla fermata, e come: il profilo e la partenza presi, o la fermata da cui si cammina. */
        private val costo = Array(GIRI + 1) { IntArray(n) { INFINITO } }

        /** Il costo a cui ci si arriva con il mezzo: le camminate cominciano sempre da qui. */
        private val costoMezzo = Array(GIRI + 1) { IntArray(n) { INFINITO } }
        private val profilo = Array(GIRI + 1) { IntArray(n) { NIENTE } }
        private val partenza = Array(GIRI + 1) { IntArray(n) }
        private val ritardo = Array(GIRI + 1) { IntArray(if (diretta == null) 0 else n) }
        private val salita = Array(GIRI + 1) { IntArray(n) }
        private val discesa = Array(GIRI + 1) { IntArray(n) }
        private val aPiediDa = Array(GIRI + 1) { IntArray(n) { NIENTE } }
        private val migliore = IntArray(n) { INFINITO }

        /** Le fermate da cui si raggiunge a piedi la fine, con i minuti. */
        private val verso: List<Pair<Int, Int>> = fine?.let { p -> aPiedi(p) }.orEmpty()
        private var arrivo = INFINITO

        private fun aPiedi(p: Punto): List<Pair<Int, Int>> =
            rete.vicine(p, minOf(ACCESSO_METRI, cammino.metri)).ifEmpty { rete.vicine(p, ACCESSO_METRI) }
                .ifEmpty { rete.vicine(p, ACCESSO_LONTANO).sortedBy { it.second }.take(4) }
                .map { (f, m) -> f to cammino.minuti(m) }

        init {
            if (giornata != null) cerca(giornata)
        }

        private fun cerca(g: ReteUrbana.Giornata) {
            var nuove = BooleanArray(n)
            for ((f, piedi) in aPiedi(inizio)) {
                // Alla prima fermata si è un minuto prima del mezzo; all'indietro da qui si finisce, senza aspettare niente.
                val m = piedi + if (avanti) ANTICIPO else 0
                costo[0][f] = m
                aPiediDa[0][f] = INIZIO
                migliore[f] = m
                nuove[f] = true
            }
            for (giro in 1..GIRI) {
                // Il primo posto da cui ogni percorso va guardato (l'ultimo, all'indietro).
                val primo = IntArray(rete.percorsi) { NIENTE }
                var qualcuno = false
                for (s in 0 until n) if (nuove[s]) for (q in rete.passaggiInizio[s] until rete.passaggiInizio[s + 1]) {
                    val p = rete.passaggiPercorso[q]
                    val posto = rete.passaggiPosto[q]
                    if (primo[p] == NIENTE || (if (avanti) posto < primo[p] else posto > primo[p])) primo[p] = posto
                    qualcuno = true
                }
                if (!qualcuno) break
                val arrivate = BooleanArray(n)
                for (p in 0 until rete.percorsi) if (primo[p] != NIENTE) {
                    for (pr in rete.percorsoProfili[p] until rete.percorsoProfili[p + 1]) scorri(g, giro, p, pr, primo[p], arrivate)
                }
                // Dalle fermate appena raggiunte si cammina a quelle vicine.
                nuove = arrivate.copyOf()
                for (s in 0 until n) if (arrivate[s]) {
                    val c = costoMezzo[giro][s]
                    val vicine = vicineA(s)
                    var i = 0
                    while (i < vicine.size) {
                        val f = vicine[i]
                        val t = c + vicine[i + 1]
                        if (t < migliore[f] && t < arrivo) {
                            migliore[f] = t
                            costo[giro][f] = t
                            aPiediDa[giro][f] = s
                            nuove[f] = true
                        }
                        i += 2
                    }
                }
                for ((f, m) in verso) if (costoMezzo[giro][f] < INFINITO) arrivo = minOf(arrivo, costoMezzo[giro][f] + m + m / 2)
            }
        }

        /** Un profilo: si sale alla prima corsa utile e si segnano le fermate dopo (all'indietro, quelle prima). */
        private fun scorri(g: ReteUrbana.Giornata, giro: Int, percorso: Int, pr: Int, dal: Int, arrivate: BooleanArray) {
            val a = g.inizio[pr]
            val b = g.inizio[pr + 1]
            if (a == b) return
            val base = rete.percorsoInizio[percorso]
            val ultimo = rete.percorsoInizio[percorso + 1] - base - 1
            val tempi = rete.profiloTempi[pr]
            var corsa = NIENTE
            var su = 0
            var i = dal
            while (i in 0..ultimo) {
                val s = rete.fila[base + i]
                val t = rete.tempi[tempi + i].toInt()
                if (corsa != NIENTE) {
                    val c = quanto(g.partenze[corsa] + t)
                    if (c < migliore[s] && c < arrivo) {
                        migliore[s] = c
                        costo[giro][s] = c
                        costoMezzo[giro][s] = c
                        profilo[giro][s] = pr
                        partenza[giro][s] = g.partenze[corsa]
                        g.ritardi?.let { ritardo[giro][s] = it[corsa] }
                        salita[giro][s] = su
                        discesa[giro][s] = i
                        aPiediDa[giro][s] = NIENTE
                        arrivate[s] = true
                    }
                }
                val prima = costo[giro - 1][s]
                // Per cambiare mezzo servono due minuti; dopo una camminata si sale appena arriva.
                if (prima < INFINITO) {
                    val pronto = prima + if (giro > 1) CAMBIO_MINUTI else 0
                    val trovata = if (avanti) dopo(g.partenze, a, b, minuti + pronto - t) else prima(g.partenze, a, b, minuti - pronto - t)
                    if (trovata != NIENTE && quanto(g.partenze[trovata] + t) - pronto <= ATTESA && (corsa == NIENTE || (if (avanti) trovata < corsa else trovata > corsa))) {
                        corsa = trovata
                        su = i
                    }
                }
                if (avanti) i++ else i--
            }
        }

        private fun quanto(m: Int): Int = if (avanti) m - minuti else minuti - m

        private fun dopo(p: IntArray, a: Int, b: Int, m: Int): Int {
            var x = a
            var y = b
            while (x < y) {
                val k = (x + y) ushr 1
                if (p[k] < m) x = k + 1 else y = k
            }
            return if (x < b) x else NIENTE
        }

        private fun prima(p: IntArray, a: Int, b: Int, m: Int): Int {
            var x = a
            var y = b
            while (x < y) {
                val k = (x + y) ushr 1
                if (p[k] <= m) x = k + 1 else y = k
            }
            return if (x > a) x - 1 else NIENTE
        }

        /** Il costo per arrivare a [p] e da dove: (minuti, giro, fermata); fermata [NIENTE] se si va solo a piedi. */
        fun versoPunto(p: Punto, vicine: List<Pair<Int, Int>> = aPiedi(p)): Triple<Int, Int, Int>? {
            val d = ReteUrbana.metri(inizio, p)
            val soloPiedi = if (d <= SOLO_PIEDI_METRI) cammino.minuti(d) else INFINITO
            var meglio: Triple<Int, Int, Int>? = null
            var voto = INFINITO
            for (giro in 1..GIRI) for ((f, m) in vicine) {
                // Si cammina da dove si scende, non da una fermata raggiunta già a piedi.
                val c = if (costoMezzo[giro][f] == INFINITO) continue else costoMezzo[giro][f] + if (avanti) 0 else ANTICIPO
                // Un cambio in più deve far risparmiare qualche minuto, e un minuto a piedi pesa più di uno seduti.
                val v = c + m + m / 2 + (giro - 1) * PESO_CAMBIO
                if (v < voto) {
                    voto = v
                    meglio = Triple(c + m, giro, f)
                }
            }
            return if (soloPiedi < INFINITO && soloPiedi <= (meglio?.first ?: INFINITO) + PESO_CAMBIO) Triple(soloPiedi, 0, NIENTE) else meglio
        }

        fun viaggio(): ViaggioUrbano? {
            val p = fine ?: return null
            val (_, giroFine, fermataFine) = versoPunto(p, verso) ?: return null
            if (fermataFine == NIENTE) {
                val d = ReteUrbana.metri(inizio, p)
                val m = cammino.minuti(d)
                val (da, a) = if (avanti) inizio to p else p to inizio
                val parte = if (avanti) minuti else minuti - m
                return ViaggioUrbano(listOf(PezzoUrbano(null, "", "", "", parte, parte + m, 0, ReteUrbana.strada(d), da, a)))
            }
            // Dalla fine all'inizio della ricerca: un mezzo e una camminata per volta.
            val pezzi = ArrayList<PezzoUrbano>()
            var giro = giroFine
            var s = fermataFine
            pezzi += strada(rete.fermate[s], null, p, orologio(costoMezzo[giro][s] + if (avanti) 0 else ANTICIPO), ReteUrbana.metri(rete.fermate[s].punto, p))
            while (giro > 0) {
                val da = aPiediDa[giro][s]
                if (da != NIENTE && giro < giroFine) {
                    val x = rete.fermate[da]
                    pezzi += strada(x, rete.fermate[s], rete.fermate[s].punto, orologio(costoMezzo[giro][da]), ReteUrbana.metri(x.punto, rete.fermate[s].punto))
                    s = da
                }
                val pr = profilo[giro][s]
                if (pr == NIENTE) return null
                val percorso = percorsoDi(pr)
                val base = rete.percorsoInizio[percorso]
                val i = minOf(salita[giro][s], discesa[giro][s])
                val j = maxOf(salita[giro][s], discesa[giro][s])
                val su = rete.fermate[rete.fila[base + i]]
                val giu = rete.fermate[rete.fila[base + j]]
                val linea = rete.linee[rete.percorsoLinea[percorso]]
                val tempi = rete.profiloTempi[pr]
                val vivo = giornata?.ritardi?.let { ritardo[giro][s] }?.takeIf { it != ReteUrbana.Giornata.SOLO_ORARIO }
                pezzi += PezzoUrbano(
                    linea, rete.percorsoVerso[percorso], su.nome, giu.nome, partenza[giro][s] + rete.tempi[tempi + i], partenza[giro][s] + rete.tempi[tempi + j],
                    j - i, 0, su.punto, giu.punto, rete.indicativo(linea, giorno), vivo, pr, partenza[giro][s] - (vivo ?: 0), i, j,
                )
                s = rete.fila[base + salita[giro][s]]
                giro--
            }
            // La camminata dall'inizio: si esce giusto in tempo per il primo mezzo (o si arriva appena si può).
            val d = ReteUrbana.metri(inizio, rete.fermate[s].punto)
            val m = cammino.minuti(d)
            if (avanti) {
                val parte = pezzi.last().parte - ANTICIPO
                pezzi += PezzoUrbano(null, "", "", rete.fermate[s].nome, parte - m, parte, 0, ReteUrbana.strada(d), inizio, rete.fermate[s].punto)
                pezzi.reverse()
            } else {
                val arriva = pezzi.last().arriva
                pezzi += PezzoUrbano(null, "", rete.fermate[s].nome, "", arriva, arriva + m, 0, ReteUrbana.strada(d), rete.fermate[s].punto, inizio)
            }
            return ViaggioUrbano(pezzi.filter { it.linea != null || it.parte != it.arriva })
        }

        /** Una camminata fra una fermata e un punto; all'indietro va nell'altro verso. */
        private fun strada(da: FermataUrbana, a: FermataUrbana?, punto: Punto, quando: Int, d: Double): PezzoUrbano {
            val m = cammino.minuti(d)
            return if (avanti) PezzoUrbano(null, "", da.nome, a?.nome.orEmpty(), quando, quando + m, 0, ReteUrbana.strada(d), da.punto, punto)
            else PezzoUrbano(null, "", a?.nome.orEmpty(), da.nome, quando - m, quando, 0, ReteUrbana.strada(d), punto, da.punto)
        }

        private fun orologio(costo: Int): Int = if (avanti) minuti + costo else minuti - costo

        private fun percorsoDi(pr: Int): Int {
            var x = 0
            var y = rete.percorsi
            while (y - x > 1) {
                val k = (x + y) ushr 1
                if (rete.percorsoProfili[k] <= pr) x = k else y = k
            }
            return x
        }
    }

    companion object {
        /** Quanti mezzi al massimo. */
        private const val GIRI = 4
        private const val INFINITO = 1_000_000
        private const val NIENTE = -1
        private const val INIZIO = -2

        /** Quanto si cammina, in linea d'aria: fino alla prima fermata (se non ce n'è, un po' di più), fra due mezzi, e in tutto senza mezzi. */
        private const val ACCESSO_METRI = 900.0
        private const val ACCESSO_LONTANO = 1_800.0
        private const val CAMBIO_METRI = 350.0
        private const val SOLO_PIEDI_METRI = 1_600.0
        private const val CAMBIO_MINUTI = 2

        /** Quanti minuti prima del primo mezzo si è alla fermata. */
        private const val ANTICIPO = 1

        /** L'attesa più lunga a una fermata. */
        private const val ATTESA = 90

        /** I minuti che un mezzo in più deve far risparmiare. */
        private const val PESO_CAMBIO = 4
    }
}
