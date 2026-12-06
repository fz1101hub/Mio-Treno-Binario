package it.miotreno.core.orario

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma

/**
 * Il calcolo dei viaggi sul telefono, come in Binario: Connection Scan sull'orario ufficiale ([Orario]).
 * Per un giorno di servizio mette in fila le connessioni (due fermate consecutive di una corsa) delle corse di
 * quel giorno, della sera prima (dopo mezzanotte) e del giorno dopo, e cerca l'arrivo più presto; poi riparte un
 * minuto dopo la partenza trovata, per dare più soluzioni. Solo orari programmati: ritardi e binari arrivano dopo,
 * dalle fonti dal vivo.
 */
class Pianificatore(private val orario: Orario) {
    private var giornoInMemoria = Int.MIN_VALUE
    private var connessioni: Connessioni? = null

    /**
     * Fino a [quante] soluzioni da [da] ad [a] (codici ViaggiaTreno) che partono da [partenzaMs] in poi, entro
     * [finestraOre] ore. Vuota se una delle due stazioni non è nell'orario o l'orario non copre quel giorno.
     */
    fun soluzioni(da: String, a: String, partenzaMs: Long, quante: Int = 6, finestraOre: Int = 12): List<Soluzione> {
        val origine = orario.nodo(da) ?: return emptyList()
        val arrivo = orario.nodo(a) ?: return emptyList()
        if (origine == arrivo) return emptyList()
        val d = OraRoma.daEpoch(partenzaMs)
        val giorno = OraRoma.giorniDaData(d.anno, d.mese, d.giorno).toInt()
        if (giorno < orario.primoGiorno || giorno > orario.ultimoGiorno) return emptyList()
        val c = connessioniDel(giorno)
        val inizio = d.ora * 60 + d.minuto
        val trovati = mutableListOf<Viaggio>()
        var t = inizio
        var giri = 0
        while (giri++ < quante * 4 && t <= inizio + finestraOre * 60) {
            val v = cerca(c, origine, arrivo, t) ?: break
            if (v.partenza > inizio + finestraOre * 60) break
            trovati += v
            t = v.partenza + 1
        }
        // Più soluzioni che finiscono con lo stesso treno: resta quella con meno cambi e, a parità, che parte dopo.
        val perUltimo = trovati.distinctBy { it.chiave }.groupBy { it.ultimo }.values
            .map { gruppo -> gruppo.minWith(compareBy<Viaggio> { it.tratte.size }.thenByDescending { it.partenza }) }
        // Una soluzione che parte prima, arriva dopo e non ha meno cambi di un'altra non serve.
        val utili = perUltimo.filter { v ->
            perUltimo.none { w ->
                w !== v && w.partenza >= v.partenza && w.arrivo <= v.arrivo && w.tratte.size <= v.tratte.size &&
                    (w.partenza > v.partenza || w.arrivo < v.arrivo || w.tratte.size < v.tratte.size)
            }
        }
        return utili.sortedBy { it.partenza }.take(quante).map { soluzione(it, giorno, c) }
    }

    private class Connessioni(
        val ordine: IntArray,
        val corsa: IntArray,
        val scarto: IntArray,
        val fermata: IntArray,
        val partenza: IntArray,
    )

    /** Un viaggio trovato: le tratte come coppie (connessione di salita, connessione di discesa). */
    private class Viaggio(val tratte: List<Pair<Int, Int>>, val partenza: Int, val arrivo: Int, val chiave: String, val ultimo: String)

    private fun connessioniDel(giorno: Int): Connessioni {
        connessioni?.let { if (giornoInMemoria == giorno) return it }
        val corsa = Interi()
        val scarto = Interi()
        val fermata = Interi()
        val partenza = Interi()
        for (k in 0 until orario.corse) {
            for (giorniPrima in -1..1) {
                if (!orario.attiva(k, giorno + giorniPrima)) continue
                val spostamento = giorniPrima * 1440
                val prima = orario.corsaPrima[k]
                for (i in prima until prima + orario.corsaFermate[k] - 1) {
                    val p = orario.fermataPartenza[i] + spostamento
                    if (p < 0 || p > 3 * 1440) continue
                    corsa += k
                    scarto += giorniPrima
                    fermata += i
                    partenza += p
                }
            }
        }
        val chiavi = LongArray(partenza.n) { (partenza[it].toLong() shl 32) or it.toLong() }
        chiavi.sort()
        val c = Connessioni(
            ordine = IntArray(chiavi.size) { (chiavi[it] and 0xFFFFFFFFL).toInt() },
            corsa = corsa.array(),
            scarto = scarto.array(),
            fermata = fermata.array(),
            partenza = partenza.array(),
        )
        connessioni = c
        giornoInMemoria = giorno
        return c
    }

    private fun cerca(c: Connessioni, origine: Int, destinazione: Int, inizio: Int): Viaggio? {
        val nodi = orario.nodi.size
        val prestissimo = IntArray(nodi) { INFINITO }
        val pronto = IntArray(nodi) { INFINITO }
        val salita = IntArray(nodi) { -1 }
        val discesa = IntArray(nodi) { -1 }
        prestissimo[origine] = inizio
        pronto[origine] = inizio
        val salitaCorsa = HashMap<Int, Int>()
        // La prima connessione che parte da [inizio] in poi.
        var basso = 0
        var alto = c.ordine.size
        while (basso < alto) {
            val m = (basso + alto) ushr 1
            if (c.partenza[c.ordine[m]] < inizio) basso = m + 1 else alto = m
        }
        for (posto in basso until c.ordine.size) {
            val k = c.ordine[posto]
            val p = c.partenza[k]
            if (p > prestissimo[destinazione]) break
            val i = c.fermata[k]
            val spostamento = c.scarto[k] * 1440
            val istanza = c.corsa[k] * 3 + c.scarto[k] + 1
            val da = orario.fermataNodo[i]
            val a = orario.fermataNodo[i + 1]
            var entrata = salitaCorsa[istanza]
            if (entrata == null && pronto[da] <= p && (orario.fermataVincoli[i].toInt() and 1) == 0) {
                entrata = k
                salitaCorsa[istanza] = k
            }
            if (entrata == null) continue
            val arrivo = orario.fermataArrivo[i + 1] + spostamento
            if ((orario.fermataVincoli[i + 1].toInt() and 2) == 0 && arrivo < prestissimo[a]) {
                prestissimo[a] = arrivo
                pronto[a] = arrivo + CAMBIO_MINUTI
                salita[a] = entrata
                discesa[a] = k
            }
        }
        if (prestissimo[destinazione] == INFINITO) return null
        val tratte = ArrayList<Pair<Int, Int>>()
        var nodo = destinazione
        var giri = 0
        while (nodo != origine && giri++ < 12) {
            val s = salita[nodo]
            val e = discesa[nodo]
            if (s < 0 || e < 0) return null
            tratte.add(0, s to e)
            nodo = orario.fermataNodo[c.fermata[s]]
        }
        if (nodo != origine) return null
        val partenza = c.partenza[tratte.first().first]
        val chiave = tratte.joinToString("|") { (s, e) -> "${c.corsa[s]}@${c.partenza[s]}>${c.fermata[e]}" }
        val ultimo = tratte.last().let { (s, _) -> "${c.corsa[s]}/${c.scarto[s]}" }
        return Viaggio(tratte, partenza, prestissimo[destinazione], chiave, ultimo)
    }

    private fun soluzione(v: Viaggio, giorno: Int, c: Connessioni): Soluzione {
        val tappe = v.tratte.map { (s, e) ->
            val corsa = c.corsa[s]
            val spostamento = c.scarto[s] * 1440
            val i = c.fermata[s]
            val j = c.fermata[e] + 1
            val partenzaMs = istante(giorno, orario.fermataPartenza[i] + spostamento)
            val arrivoMs = istante(giorno, orario.fermataArrivo[j] + spostamento)
            val sigla = orario.sigla(corsa)
            Tappa(
                origine = orario.nodi[orario.fermataNodo[i]].nome,
                destinazione = orario.nodi[orario.fermataNodo[j]].nome,
                partenzaMs = partenzaMs,
                arrivoMs = arrivoMs,
                partenza = OraRoma.oraMinuti(partenzaMs),
                arrivo = OraRoma.oraMinuti(arrivoMs),
                sigla = sigla,
                categoria = NomiTreni.lungo(sigla),
                numero = orario.numero(corsa),
            )
        }
        val prima = tappe.first()
        val ultima = tappe.last()
        val minuti = ((ultima.arrivoMs - prima.partenzaMs) / 60_000L).toInt()
        return Soluzione(
            origine = prima.origine,
            destinazione = ultima.destinazione,
            partenzaMs = prima.partenzaMs,
            arrivoMs = ultima.arrivoMs,
            partenza = prima.partenza,
            arrivo = ultima.arrivo,
            durata = if (minuti >= 60) "${minuti / 60}h ${minuti % 60}min" else "${minuti}min",
            tratte = tappe,
            prezzoCentesimi = null,
            stato = STATO,
        )
    }

    /** Minuti dalla mezzanotte di [giorno] (anche oltre 24:00 o negativi) in millisecondi, con l'ora legale giusta. */
    private fun istante(giorno: Int, minuti: Int): Long {
        val g = giorno + minuti.floorDiv(1440)
        val m = minuti.mod(1440)
        val (anno, mese, giornoMese) = OraRoma.daGiorni(g.toLong())
        return OraRoma.aEpoch(anno, mese, giornoMese, m / 60, m % 60)
    }

    /** Un elenco di interi che cresce, senza scatole. */
    private class Interi {
        private var dati = IntArray(1024)
        var n = 0
            private set

        operator fun plusAssign(x: Int) {
            if (n == dati.size) dati = dati.copyOf(n * 2)
            dati[n++] = x
        }

        operator fun get(i: Int): Int = dati[i]

        fun array(): IntArray = dati.copyOf(n)
    }

    companion object {
        private const val INFINITO = Int.MAX_VALUE / 2

        /** Il tempo minimo per cambiare treno nella stessa stazione. */
        const val CAMBIO_MINUTI = 5

        /** [Soluzione.stato] delle soluzioni calcolate sul telefono: orario programmato, senza prezzo. */
        const val STATO = "ORARIO"
    }
}

/** Pianifica: le soluzioni di lefrecce (con il prezzo) più quelle calcolate sul telefono che lefrecce non ha. */
object UnisciSoluzioni {
    private const val STESSA_CORSA_MS = 60 * 60_000L

    /**
     * Le soluzioni di [lefrecce] più quelle del [telefono] con una sequenza di treni che lefrecce non ha (Italo, cambi
     * fra imprese). Se lefrecce ha risposto, quelle del telefono si fermano alla sua ultima partenza: le altre arrivano
     * con «altre soluzioni», così l'elenco resta in ordine.
     */
    fun unisci(lefrecce: List<Soluzione>, telefono: List<Soluzione>): List<Soluzione> {
        val limite = lefrecce.maxOfOrNull { it.partenzaMs } ?: Long.MAX_VALUE
        val aggiunte = telefono.filter { s ->
            s.partenzaMs <= limite && lefrecce.none { l ->
                l.tratte.map { it.numero } == s.tratte.map { it.numero } &&
                    kotlin.math.abs(l.partenzaMs - s.partenzaMs) <= STESSA_CORSA_MS
            }
        }
        return (lefrecce + aggiunte).sortedBy { it.partenzaMs }
    }
}
