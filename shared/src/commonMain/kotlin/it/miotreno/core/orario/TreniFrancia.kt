package it.miotreno.core.orario

import it.miotreno.core.fonti.Francia
import it.miotreno.core.tempo.OraRoma

/**
 * Un treno che passa il confine francese: si mostra dalla fermata [sale] alla fermata [scende] di [corsa]. [lungo]: i
 * treni di Parigi (Fréjus), non i TER della Riviera.
 */
data class TrenoFrancia(val corsa: CorsaOrario, val sale: Int, val scende: Int, val lungo: Boolean) {
    val da: FermataOrario get() = corsa.fermate[sale]
    val a: FermataOrario get() = corsa.fermate[scende]
    val parteMs: Long get() = da.partenzaMs ?: corsa.giornoMs

    /** La prima fermata nel Paese d'arrivo. */
    val primaOltre: FermataOrario
        get() {
            val partenzaOltre = Francia.oltreconfine(corsa.fermate.first().codice)
            return corsa.fermate.firstOrNull { Francia.oltreconfine(it.codice) != partenzaOltre } ?: a
        }

    /** L'ultima partenza prima del confine: dopo, il treno non serve più a chi parte da questo Paese. */
    val ultimaPrimaMs: Long
        get() {
            val partenzaOltre = Francia.oltreconfine(corsa.fermate.first().codice)
            return corsa.fermate.lastOrNull { Francia.oltreconfine(it.codice) == partenzaOltre }?.partenzaMs ?: parteMs
        }
}

/** I treni fra l'Italia e la Francia nell'orario sul telefono: Milano–Torino–Parigi e Ventimiglia–Monaco–Nizza. */
object TreniFrancia {
    private const val VENTIMIGLIA = "S04501"
    private const val TORINO = "S00035"

    /** Dove finisce (o comincia) il pezzo che si mostra: la prima che c'è. */
    private val RIVIERA = listOf("NC000551", "S75648", "NC000556")
    private val OLTRE_FREJUS = listOf("NC001074", "NC000228")

    /** Un treno in ritardo può partire dopo: si tiene ancora per un po', finché non si sa. */
    private const val TOLLERANZA_MS = 40 * 60_000L

    /**
     * I treni verso la Francia (o verso l'Italia con [versoItalia]) da [adessoMs] in poi: al massimo [lunghi] di Parigi e
     * [riviera] della Riviera, nell'ordine di partenza. Quelli di Parigi ci sono finché non hanno passato il confine; i
     * TER anche se dovevano partire da poco, perché possono essere in ritardo: decide chi conosce il ritardo.
     */
    fun prossimi(o: Orario, versoItalia: Boolean, adessoMs: Long, lunghi: Int, riviera: Int): List<TrenoFrancia> {
        val ventimiglia = o.nodo(VENTIMIGLIA)
        val torino = o.nodo(TORINO)
        val coste = RIVIERA.mapNotNull(o::nodo)
        val lontane = OLTRE_FREJUS.mapNotNull(o::nodo)
        // Le corse che passano da un nodo di qua e uno di là, nel verso chiesto: si guardano una volta sola. Ci sono anche
        // gli autobus che SNCF mette al posto dei TER.
        val utili = (0 until o.corse).filter { k ->
            (!o.bus(k) || o.packDi(k).id == Francia.PACK) && (nelVerso(o, k, ventimiglia, coste, versoItalia) || nelVerso(o, k, torino, lontane, versoItalia))
        }
        val oggi = OraRoma.daEpoch(adessoMs).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
        val treni = (-1..2).flatMap { g -> utili.filter { o.attiva(it, oggi + g) }.mapNotNull { treno(o.corsaIntera(it, oggi + g), versoItalia) } }
            .distinctBy { it.corsa.numero to it.parteMs }
            .sortedBy { it.parteMs }
        return treni.filter { it.lungo && it.ultimaPrimaMs >= adessoMs }.take(lunghi) +
            treni.filter { !it.lungo && it.parteMs >= adessoMs - TOLLERANZA_MS }.take(riviera)
    }

    private fun nelVerso(o: Orario, corsa: Int, qua: Int?, la: List<Int>, versoItalia: Boolean): Boolean {
        if (qua == null) return false
        val prima = o.corsaPrima[corsa]
        var postoQua = -1
        var postoLa = -1
        for (i in prima until prima + o.corsaFermate[corsa]) {
            val n = o.fermataNodo[i]
            if (n == qua) postoQua = i else if (n in la) postoLa = i
        }
        return postoQua >= 0 && postoLa >= 0 && (postoLa < postoQua) == versoItalia
    }

    private fun treno(c: CorsaOrario, versoItalia: Boolean): TrenoFrancia? {
        fun posto(codice: String) = c.fermate.indexOfFirst { it.codice == codice }.takeIf { it >= 0 }
        val ventimiglia = posto(VENTIMIGLIA)
        val costa = RIVIERA.firstNotNullOfOrNull(::posto)
        if (ventimiglia != null && costa != null) {
            return if (versoItalia) TrenoFrancia(c, costa, ventimiglia, false) else TrenoFrancia(c, ventimiglia, costa, false)
        }
        return if (posto(TORINO) != null) TrenoFrancia(c, 0, c.fermate.lastIndex, true) else null
    }
}
