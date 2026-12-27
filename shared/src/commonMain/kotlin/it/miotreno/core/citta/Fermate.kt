package it.miotreno.core.citta

import it.miotreno.core.citta.ReteUrbana.Companion.punto
import it.miotreno.core.tempo.OraRoma
import kotlinx.serialization.Serializable
import kotlin.math.ceil

/** Una fermata tra i preferiti, o quella aperta: con il nome e il punto si ritrova anche negli orari della settimana dopo. */
@Serializable
data class FermataSalvata(val nome: String, val latitudine: Double, val longitudine: Double) {
    val punto: Punto get() = Punto(latitudine, longitudine)

    /** Diversa per ogni fermata, uguale anche se il punto si sposta di qualche passo. */
    val chiave: String get() = Fermate.chiave(nome) + "@" + centesimi(latitudine) + "," + centesimi(longitudine)

    private fun centesimi(x: Double): String = (x * 100 + 0.5).toInt().toString()
}

/** Una fermata per chi aspetta: tutte le paline con lo stesso nome a pochi passi l'una dall'altra. */
class Fermata internal constructor(
    val nome: String,
    val punto: Punto,
    /** I mezzi che ci passano, la metro per prima. */
    val modi: List<ModoUrbano>,
    /** In linea d'aria da chi guarda; null se non si sa dov'è. */
    val metri: Double?,
    internal val paline: List<Int>,
) {
    val salvata: FermataSalvata get() = FermataSalvata(nome, punto.latitudine, punto.longitudine)
}

/** Un mezzo che passa: [previstoMs] è l'ora dell'orario, [ritardo] i minuti in più quando il mezzo dice dov'è (null: non lo dice). */
data class Passaggio(
    val linea: LineaUrbana,
    val verso: String,
    val previstoMs: Long,
    val ritardo: Int? = null,
    val soppresso: Boolean = false,
    /** La corsa nel pacchetto e il posto nel percorso: servono per la diretta. */
    internal val profilo: Int = -1,
    internal val partenza: Int = 0,
    internal val posto: Int = -1,
) {
    /** Quando passa davvero, per quanto se ne sa. */
    val ms: Long get() = previstoMs + (ritardo ?: 0) * 60_000L
}

/** Le fermate di una città e i mezzi che ci passano, dall'orario sul telefono. */
class Fermate(val rete: ReteUrbana) {
    /** Le paline messe insieme: a quale fermata appartiene ognuna, e le paline di ogni fermata. */
    private val fermataDi = IntArray(rete.fermate.size)
    private val paline = ArrayList<List<Int>>()
    private val nomi = Array(rete.fermate.size) { pulito(rete.fermate[it].nome) }

    init {
        for (stesse in rete.fermate.indices.groupBy { chiave(nomi[it]) }.values) {
            val gruppi = ArrayList<MutableList<Int>>()
            for (f in stesse) {
                val vicini = gruppi.filter { g -> g.any { ReteUrbana.metri(rete.fermate[it].punto, rete.fermate[f].punto) <= STESSA_FERMATA_METRI } }
                gruppi.removeAll(vicini)
                gruppi += (vicini.flatten() + f).toMutableList()
            }
            for (g in gruppi) {
                for (f in g) fermataDi[f] = paline.size
                paline += g
            }
        }
    }

    private fun fermata(i: Int, da: Punto?): Fermata {
        val p = paline[i]
        val piuVicina = if (da == null) p.first() else p.minBy { ReteUrbana.metri(da, rete.fermate[it].punto) }
        val modi = p.flatMap { f -> (rete.passaggiInizio[f] until rete.passaggiInizio[f + 1]).map { rete.linee[rete.percorsoLinea[rete.passaggiPercorso[it]]].modo } }
        val punto = rete.fermate[piuVicina].punto
        return Fermata(nomi[piuVicina], punto, modi.distinct().sortedBy { ORDINE.indexOf(it) }, da?.let { ReteUrbana.metri(it, punto) }, p)
    }

    /** Le fermate intorno a [punto], dalla più vicina: quelle a pochi minuti o, se non ce ne sono, le prime che si trovano. */
    fun vicine(punto: Punto, quante: Int = 8): List<Fermata> {
        for (metri in listOf(VICINE_METRI, LONTANE_METRI)) {
            val f = rete.vicine(punto, metri).map { fermataDi[it.first] }.distinct().map { fermata(it, punto) }
                // Dove si può solo scendere non si aspetta niente.
                .filter { x -> x.paline.any { p -> siSale(p) } }.sortedBy { it.metri }
            if (f.isNotEmpty()) return f.take(quante)
        }
        return emptyList()
    }

    private fun siSale(f: Int) = (rete.passaggiInizio[f] until rete.passaggiInizio[f + 1]).any { !ultima(rete.passaggiPercorso[it], rete.passaggiPosto[it]) }

    private fun ultima(percorso: Int, posto: Int) = rete.percorsoInizio[percorso] + posto + 1 >= rete.percorsoInizio[percorso + 1]

    /** Una fermata salvata, negli orari di adesso; null se non c'è più. */
    fun trova(f: FermataSalvata, da: Punto? = null): Fermata? {
        val c = chiave(f.nome)
        return rete.vicine(f.punto, RITROVA_METRI).filter { chiave(nomi[it.first]) == c }.minByOrNull { it.second }?.let { fermata(fermataDi[it.first], da) }
    }

    /** Le fermate che si chiamano come [testo]: tutte le parole, anche a metà; prima quelle che cominciano così, poi le più vicine. */
    fun cerca(testo: String, da: Punto? = null, quante: Int = 20): List<Fermata> {
        val parole = chiave(testo).split(' ').filter { it.isNotEmpty() }
        if (parole.isEmpty() || parole.sumOf { it.length } < 2) return emptyList()
        return paline.indices.mapNotNull { i ->
            val nome = " " + chiave(nomi[paline[i].first()])
            if (parole.any { " $it" !in nome } || paline[i].none { siSale(it) }) null else i to nome.startsWith(" " + parole.joinToString(" "))
        }.map { (i, prima) -> fermata(i, da) to prima }
            .sortedWith(compareBy({ !it.second }, { it.first.metri ?: 0.0 }, { it.first.nome })).take(quante).map { it.first }
    }

    /** Chi passa da [f] da adesso in poi, con i ritardi di [diretta]: un bus in ritardo resta finché non è passato, uno in anticipo va via prima. */
    fun prossimi(f: Fermata, adessoMs: Long, diretta: Diretta?): List<Passaggio> {
        val minuto = adessoMs - adessoMs % 60_000L
        return passaggi(f, adessoMs, if (diretta == null) 0 else INDIETRO).mapNotNull { p ->
            val s = diretta?.stato(p.profilo, p.partenza, p.posto) ?: return@mapNotNull p
            if (s.passato) null else p.copy(ritardo = if (s.soppresso) null else s.ritardo, soppresso = s.soppresso)
        }.filter { it.ms >= minuto }.sortedBy { it.ms }
    }

    /**
     * Chi passa da [f] secondo l'orario, da [indietro] minuti fa (un bus in ritardo deve ancora arrivare) alla mattina dopo e per dodici
     * ore al massimo, in ordine di ora. Una corsa che ferma a due paline della stessa fermata conta una volta.
     */
    fun passaggi(f: Fermata, adessoMs: Long, indietro: Int = 0): List<Passaggio> {
        val d = OraRoma.daEpoch(adessoMs)
        val adesso = d.ora * 60 + d.minuto
        val giornata = rete.giornata(OraRoma.giorniDaData(d.anno, d.mese, d.giorno).toInt()) ?: return emptyList()
        val minutoMs = adessoMs - adessoMs % 60_000L
        val trovati = ArrayList<Passaggio>()
        val visti = HashSet<Long>()
        for (palina in f.paline) for (q in rete.passaggiInizio[palina] until rete.passaggiInizio[palina + 1]) {
            val p = rete.passaggiPercorso[q]
            val posto = rete.passaggiPosto[q]
            if (ultima(p, posto) || !visti.add(p.toLong() shl 16 or posto.toLong())) continue
            // La stessa corsa ferma anche a una palina prima di questa fermata: si sale lì.
            val inizio = rete.percorsoInizio[p]
            if ((maxOf(0, posto - 2) until posto).any { rete.fila[inizio + it] in f.paline }) continue
            // Finisce qui fra una o due fermate: non porta da nessuna parte.
            val fine = rete.percorsoInizio[p + 1] - 1
            if (fine - (inizio + posto) <= 2 && rete.fila[fine] in f.paline) continue
            val linea = rete.linee[rete.percorsoLinea[p]]
            for (profilo in rete.percorsoProfili[p] until rete.percorsoProfili[p + 1]) {
                val dopo = rete.tempi[rete.profiloTempi[profilo] + posto]
                for (i in giornata.inizio[profilo] until giornata.inizio[profilo + 1]) {
                    val m = giornata.partenze[i] + dopo
                    if (m < adesso - indietro || m > minOf(ULTIMO_MINUTO, adesso + ORIZZONTE)) continue
                    trovati += Passaggio(linea, rete.percorsoVerso[p], minutoMs + (m - adesso) * 60_000L, profilo = profilo, partenza = giornata.partenze[i], posto = posto)
                }
            }
        }
        // Due percorsi della stessa linea con la stessa ora e direzione sono lo stesso mezzo scritto due volte.
        return trovati.sortedBy { it.previstoMs }.distinctBy { Triple(it.linea.nome + it.linea.intero + it.linea.modo, it.verso, it.previstoMs) }
    }

    companion object {
        /** Le paline di una fermata: a Termini o a una stazione della metro distano anche duecento metri. */
        private const val STESSA_FERMATA_METRI = 250.0

        /** Sei minuti a piedi; dove non c'è niente si guarda fino a venti. */
        private const val VICINE_METRI = 320.0
        private const val LONTANE_METRI = 1_000.0
        private const val RITROVA_METRI = 500.0

        /** Le sei del mattino dopo: oltre, l'orario è quello del giorno seguente. */
        private const val ULTIMO_MINUTO = 1_800

        /** Dodici ore: alle quattro di notte non serve sapere quando passa il notturno della notte dopo. */
        private const val ORIZZONTE = 720

        /** Di quanti minuti può essere in ritardo un bus che deve ancora passare. */
        private const val INDIETRO = 90
        private val ORDINE = listOf(ModoUrbano.METRO, ModoUrbano.TRAM, ModoUrbano.BUS, ModoUrbano.BATTELLO, ModoUrbano.FUNICOLARE, ModoUrbano.NAVETTA, ModoUrbano.ASCENSORE)
        private const val ACCENTI = "àáâäèéêëìíîïòóôöùúûü"
        private const val SENZA = "aaaaeeeeiiiioooouuuu"

        /** Le sigle in fondo al nome non dicono niente a chi aspetta: «(H)» le pedane, «(1)» e «(A)» il lato della strada. */
        private val SIGLA = Regex("\\s*\\((?:[A-Za-z]|\\d|M[a-cA-C]\\d?(?:\\s*-\\s*[A-Za-z]{2,3})?)\\)$")

        internal fun pulito(nome: String): String = nome.replace(SIGLA, "").trim().ifEmpty { nome }

        /** «P.le» e «Ple», «L.go» e «Lgo»: nello stesso orario si trovano scritti nei due modi. */
        private val ABBREVIATO = Regex("\\b([a-z])\\.(le|zza|za|go|ta|tta|te)\\b")

        /** Per confrontare i nomi: minuscole, senza accenti né segni. */
        internal fun chiave(nome: String): String = buildString {
            for (c in nome.lowercase().replace(ABBREVIATO, "$1$2")) {
                val i = ACCENTI.indexOf(c)
                val x = if (i >= 0) SENZA[i] else c
                if (x.isLetterOrDigit()) append(x) else if (isNotEmpty() && last() != ' ') append(' ')
            }
        }.trim()

        /** I minuti a piedi per [metri] in linea d'aria, con il passo di «Quando uscire». */
        fun minutiAPiedi(metri: Double, metriMinuto: Int): Int = maxOf(1, ceil(metri * ReteUrbana.GIRO / metriMinuto).toInt())
    }
}
