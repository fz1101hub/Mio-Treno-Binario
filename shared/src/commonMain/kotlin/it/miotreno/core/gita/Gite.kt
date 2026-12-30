package it.miotreno.core.gita

import it.miotreno.core.citta.Punto
import it.miotreno.core.citta.ReteUrbana
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.modello.NomiTreni

/** Che cosa si cerca in «Dove vado in giornata»: da dove, quando, quanto al massimo in treno e per che ora si torna. */
data class SceltaGita(
    val da: Stazione,
    /** Il giorno (dal 1970-01-01), e i minuti dalla mezzanotte fra cui stare via. */
    val giorno: Int,
    val dalle: Int,
    val entro: Int,
    val massimoMinuti: Int,
    /** I treni che non si vogliono prendere, dalle preferenze di viaggio. */
    val evitati: Set<TipoPreferenza> = emptySet(),
)

/** Un treno diretto: «Regionale 12345», alle 8:12, alle 9:17. */
data class TrenoGita(val nome: String, val parteMs: Long, val arrivaMs: Long)

/** Un posto dove si può andare e tornare in giornata senza cambi. */
data class Meta(
    val stazione: Stazione,
    /** Quanto ci mette il treno più veloce. */
    val minuti: Int,
    /** Il primo treno utile e l'ultimo per tornare. */
    val andata: TrenoGita,
    val ritorno: TrenoGita,
    /** Quanto conta il posto: 2 se ci ferma l'alta velocità, 1 un Intercity, 0 solo i regionali. */
    val peso: Int = 0,
    val metri: Double = 0.0,
) {
    /** I minuti che restano là. */
    val permanenza: Int get() = ((ritorno.parteMs - andata.arrivaMs) / 60_000L).toInt()
    /** Quanto ci mette il treno dell'andata, che non è sempre il più veloce. */
    val minutiAndata: Int get() = ((andata.arrivaMs - andata.parteMs) / 60_000L).toInt()
}

/** Un posto a metà strada: [mia] è il viaggio di chi usa l'app, [altra] quello dell'altra persona. */
data class Incontro(val mia: Meta, val altra: Meta) {
    /** I minuti in cui ci sono tutti e due. */
    val insieme: Int get() = ((minOf(mia.ritorno.parteMs, altra.ritorno.parteMs) - maxOf(mia.andata.arrivaMs, altra.andata.arrivaMs)) / 60_000L).toInt()
    val piuLungo: Int get() = maxOf(mia.minuti, altra.minuti)
    val differenza: Int get() = kotlin.math.abs(mia.minuti - altra.minuti)
}

/**
 * «Dove vado in giornata»: le stazioni raggiungibili con un treno diretto da cui si riesce a tornare, con un passaggio solo
 * dell'orario sul telefono. Dove manca l'orario di un'impresa (i regionali dell'Emilia-Romagna) mancano anche quelle mete.
 */
object Gite {
    /** Almeno due ore e mezza sul posto: meno non vale il viaggio. */
    const val PERMANENZA_MINUTI = 150

    /** Più vicino non è una gita: è la stazione dopo, o un'altra della stessa città. */
    private const val VICINO_METRI = 12_000.0

    private val NON_METE = listOf("AEROPORTO", "P.C.", "P.M.", "BIVIO/", "AIRPORT")

    private class Raccolta {
        var minuti = Int.MAX_VALUE
        var andata: Triple<Int, Int, Int>? = null
        var ritorno: Triple<Int, Int, Int>? = null
    }

    fun cerca(o: Orario, s: SceltaGita): List<Meta> {
        val casa = o.nodo(s.da.codice) ?: return emptyList()
        val punto = Punto(o.nodi[casa].latitudine, o.nodi[casa].longitudine)
        val mete = HashMap<Int, Raccolta>()
        val pesi = IntArray(o.nodi.size)
        for (k in 0 until o.corse) {
            if (o.bus(k) || !o.attiva(k, s.giorno)) continue
            val prima = o.corsaPrima[k]
            val fine = prima + o.corsaFermate[k]
            val peso = peso(tipo(o, k))
            if (peso > 0) for (i in prima until fine) o.fermataNodo[i].let { pesi[it] = maxOf(pesi[it], peso) }
            val qui = (prima until fine).firstOrNull { o.fermataNodo[it] == casa } ?: continue
            if (s.evitati.isNotEmpty() && tipo(o, k) in s.evitati) continue
            val vincoli = o.fermataVincoli
            val parte = o.fermataPartenza[qui]
            if (vincoli[qui].toInt() and 1 == 0 && parte >= s.dalle) for (i in qui + 1 until fine) {
                val arriva = o.fermataArrivo[i]
                if (arriva - parte > s.massimoMinuti) break
                if (arriva > s.entro || vincoli[i].toInt() and 2 != 0) continue
                val r = mete.getOrPut(o.fermataNodo[i]) { Raccolta() }
                r.minuti = minOf(r.minuti, arriva - parte)
                if (r.andata.let { it == null || arriva < it.third }) r.andata = Triple(k, parte, arriva)
            }
            val arriva = o.fermataArrivo[qui]
            if (vincoli[qui].toInt() and 2 == 0 && arriva <= s.entro) for (i in qui - 1 downTo prima) {
                val la = o.fermataPartenza[i]
                if (arriva - la > s.massimoMinuti) break
                if (la < s.dalle || vincoli[i].toInt() and 1 != 0) continue
                val r = mete.getOrPut(o.fermataNodo[i]) { Raccolta() }
                if (r.ritorno.let { it == null || la > it.second }) r.ritorno = Triple(k, la, arriva)
            }
        }
        fun treno(t: Triple<Int, Int, Int>): TrenoGita {
            val nome = listOfNotNull(NomiTreni.lungo(o.sigla(t.first)), o.numero(t.first)?.toString()).joinToString(" ")
            return TrenoGita(nome, Orario.istante(s.giorno, t.second), Orario.istante(s.giorno, t.third))
        }
        return mete.mapNotNull { (n, r) ->
            val andata = r.andata ?: return@mapNotNull null
            val ritorno = r.ritorno ?: return@mapNotNull null
            val nodo = o.nodi[n]
            if (ritorno.second - andata.third < PERMANENZA_MINUTI || nodo.codice.isEmpty()) return@mapNotNull null
            // I posti di servizio e gli aeroporti non sono mete.
            if (NON_METE.any { it in nodo.nome.uppercase() }) return@mapNotNull null
            // Di qualche stazione non si sa dov'è: potrebbe essere quella accanto.
            if (nodo.latitudine == 0.0 && nodo.longitudine == 0.0) return@mapNotNull null
            val metri = ReteUrbana.metri(punto, Punto(nodo.latitudine, nodo.longitudine))
            if (metri < VICINO_METRI) return@mapNotNull null
            Meta(Stazione(nodo.codice, nodo.nome), r.minuti, treno(andata), treno(ritorno), pesi[n], metri)
        }.sortedWith(compareByDescending<Meta> { it.peso }.thenByDescending { it.metri })
    }

    /**
     * «A metà strada»: le stazioni che due persone, da due città, raggiungono con un treno diretto mettendoci più o meno lo stesso, e
     * da cui tornano tutte e due in giornata. Prima quelle dove il viaggio più lungo è corto e i due si somigliano. Chi
     * arriverebbe molto prima prende il treno che arriva più vicino all'altro.
     */
    fun aMetaStrada(o: Orario, s: SceltaGita, altra: Stazione): List<Incontro> {
        val loro = cerca(o, s.copy(da = altra)).associateBy { it.stazione.codice }
        return cerca(o, s).mapNotNull { mia ->
            val sua = loro[mia.stazione.codice] ?: return@mapNotNull null
            Incontro(mia, sua).takeIf { it.insieme >= PERMANENZA_MINUTI && it.differenza <= maxOf(DIFFERENZA_MASSIMA, it.piuLungo / 2) }
        }.sortedWith(compareBy<Incontro> { it.piuLungo + it.differenza / 2 - it.mia.peso * 12 }.thenBy { it.mia.stazione.nome })
            .let { unaPerCitta(o, it) }.take(MASSIMO_INCONTRI).map { i ->
                val quando = maxOf(i.mia.andata.arrivaMs, i.altra.andata.arrivaMs)
                Incontro(piuTardi(o, s, s.da, i.mia, quando), piuTardi(o, s, altra, i.altra, quando))
            }
    }

    /** Milano Centrale, Lambrate e Greco sono lo stesso posto: resta la stazione che conviene di più. */
    private fun unaPerCitta(o: Orario, incontri: List<Incontro>): List<Incontro> {
        val tenuti = ArrayList<Triple<String, Punto, Incontro>>()
        for (i in incontri) {
            val nodo = o.nodo(i.mia.stazione.codice)?.let { o.nodi[it] } ?: continue
            val punto = Punto(nodo.latitudine, nodo.longitudine)
            val citta = NomiStazioni.citta(i.mia.stazione.nomeBello)
            if (tenuti.none { (c, p, _) -> c == citta && ReteUrbana.metri(p, punto) < VICINO_METRI }) tenuti += Triple(citta, punto, i)
        }
        return tenuti.map { it.third }
    }

    /** Lo stesso viaggio con l'ultimo treno che arriva entro [quando]: non si aspetta l'altro per ore. */
    private fun piuTardi(o: Orario, s: SceltaGita, da: Stazione, m: Meta, quando: Long): Meta {
        if (m.andata.arrivaMs == quando) return m
        val treno = o.diretti(da.codice, m.stazione.codice, m.andata.parteMs, quando).filter { d ->
            val t = d.tratte.first()
            d.arrivoMs <= quando && d.durataMinuti <= s.massimoMinuti && PreferenzeViaggio.tipoDi(t).let { it != TipoPreferenza.BUS && it !in s.evitati }
        }.maxWithOrNull(compareBy<Soluzione> { it.arrivoMs }.thenBy { it.partenzaMs }) ?: return m
        val t = treno.tratte.first()
        return m.copy(andata = TrenoGita(listOfNotNull(t.categoria.ifEmpty { t.sigla }, t.numero?.toString()).joinToString(" "), treno.partenzaMs, treno.arrivoMs))
    }

    /** Fino a tre quarti d'ora di differenza va sempre bene; per i viaggi lunghi, fino a metà di quello più lungo. */
    private const val DIFFERENZA_MASSIMA = 45
    private const val MASSIMO_INCONTRI = 14

    /** I posti dove fermano i treni a lunga percorrenza vengono prima; poi, a parità, i più lontani: le fermate dei pendolari per ultime. */
    private fun peso(t: TipoPreferenza): Int = when (t) {
        TipoPreferenza.FRECCE, TipoPreferenza.ITALO -> 2
        TipoPreferenza.INTERCITY, TipoPreferenza.NOTTE -> 1
        else -> 0
    }

    private fun tipo(o: Orario, corsa: Int): TipoPreferenza = o.sigla(corsa).let { s -> PreferenzeViaggio.tipoDi(Tappa("", "", 0L, 0L, "", "", s, NomiTreni.lungo(s), null)) }
}
