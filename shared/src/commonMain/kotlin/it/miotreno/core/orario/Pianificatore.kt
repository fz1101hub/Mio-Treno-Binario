package it.miotreno.core.orario

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma

/**
 * Il calcolo dei viaggi sul telefono, come in Binario: Connection Scan sull'orario ufficiale ([Orario]).
 * Per un giorno di servizio mette in fila le connessioni (due fermate consecutive di una corsa) delle corse di
 * quel giorno, della sera prima (dopo mezzanotte) e del giorno dopo, e cerca l'arrivo più presto; poi riparte un
 * minuto dopo la partenza trovata, per dare più soluzioni. Si cambia treno nella stessa stazione con i minuti del nodo
 * (5, 10 nei grandi nodi) o a piedi fra stazioni vicine (la ferrovia del posto accanto a quella di RFI). A parità di
 * partenza vince la corsa della ferrovia del posto. Solo orari programmati: ritardi e binari arrivano dopo, dalle fonti
 * dal vivo.
 */
class Pianificatore(private val orario: Orario) {
    private var giornoInMemoria = Int.MIN_VALUE
    private var connessioni: Connessioni? = null

    /**
     * Fino a [quante] soluzioni da [da] ad [a] (codici dei nodi) che partono da [partenzaMs] in poi, entro [finestraOre]
     * ore. Vuota se una delle due stazioni non è nell'orario o l'orario non copre quel giorno.
     */
    fun soluzioni(da: String, a: String, partenzaMs: Long, quante: Int = 6, finestraOre: Int = 12): List<Soluzione> =
        // Un orario rovinato non deve chiudere l'app: resta quello che dicono le altre fonti.
        runCatching { calcola(da, a, partenzaMs, quante, finestraOre) }.getOrDefault(emptyList())

    private fun calcola(da: String, a: String, partenzaMs: Long, quante: Int, finestraOre: Int): List<Soluzione> {
        val origine = orario.nodo(da) ?: return emptyList()
        val arrivo = orario.nodo(a) ?: return emptyList()
        if (origine == arrivo) return emptyList()
        val d = OraRoma.daEpoch(partenzaMs)
        val giorno = OraRoma.giorniDaData(d.anno, d.mese, d.giorno).toInt()
        if (giorno < orario.primoGiorno || giorno >= orario.primoGiorno + orario.giorni) return emptyList()
        val c = connessioniDel(giorno)
        val inizio = d.ora * 60 + d.minuto
        val trovati = mutableListOf<Viaggio>()
        var t = inizio
        var giri = 0
        while (giri++ < quante * 4 && t <= inizio + finestraOre * 60) {
            val v = cerca(c, origine, arrivo, t) ?: break
            if (v.partenza > inizio + finestraOre * 60) break
            // Come Binario: niente attese di ore a un cambio (MAXIMUM_CHANGE_WAIT_MINUTES).
            if (v.attesaMassima <= ATTESA_MASSIMA) trovati += v
            t = v.partenzaTreno + 1
        }
        // Niente giri lunghissimi quando c'è di meglio: al massimo il doppio della più veloce, o due ore in più.
        val veloce = trovati.minOfOrNull { it.arrivo - it.partenza } ?: return emptyList()
        trovati.retainAll { it.arrivo - it.partenza <= maxOf(2 * veloce, veloce + 120) }
        // Più soluzioni che finiscono con lo stesso treno: resta quella con meno cambi e, a parità, che parte dopo.
        val perUltimo = trovati.distinctBy { it.chiave }.groupBy { it.ultimo }.values
            .map { gruppo -> gruppo.minWith(compareBy<Viaggio> { it.treni.size }.thenByDescending { it.partenza }) }
        // Una soluzione che parte prima, arriva dopo e non ha meno cambi di un'altra non serve.
        val utili = perUltimo.filter { v ->
            perUltimo.none { w ->
                w !== v && w.partenza >= v.partenza && w.arrivo <= v.arrivo && w.treni.size <= v.treni.size &&
                    (w.partenza > v.partenza || w.arrivo < v.arrivo || w.treni.size < v.treni.size)
            }
        }
        return utili.sortedBy { it.partenza }.take(quante).map { soluzione(it, giorno, origine, arrivo) }
    }

    private class Connessioni(
        val ordine: IntArray,
        val corsa: IntArray,
        val scarto: IntArray,
        val fermata: IntArray,
        val partenza: IntArray,
    )

    /**
     * Un treno del viaggio: la corsa del giorno [scarto] (-1, 0, +1), la fermata dove si sale [sale] e dove si scende
     * [scende] (indici di fermata dell'orario), con i minuti a piedi prima (0 se nessuno).
     */
    private inner class Treno(val corsa: Int, val scarto: Int, val sale: Int, val scende: Int, val piediPrima: Int) {
        val partenza: Int get() = orario.fermataPartenza[sale] + scarto * 1440
        val arrivo: Int get() = orario.fermataArrivo[scende] + scarto * 1440
    }

    private class Viaggio(
        val treni: List<Treno>,
        /** Quando si parte: il primo treno, o prima se si va a piedi alla sua stazione. */
        val partenza: Int,
        /** La partenza del primo treno come l'ha trovata la ricerca: la successiva riparte da qui. */
        val partenzaTreno: Int,
        val arrivo: Int,
        val piediDopo: Int,
        val chiave: String,
        val ultimo: String,
        /** L'attesa più lunga a un cambio, a piedi esclusi. */
        val attesaMassima: Int,
    )

    private fun connessioniDel(giorno: Int): Connessioni {
        connessioni?.let { if (giornoInMemoria == giorno) return it }
        val corsa = Interi()
        val scarto = Interi()
        val fermata = Interi()
        val partenza = Interi()
        val nazionale = Interi()
        for (k in 0 until orario.corse) {
            val locale = orario.packDi(k).locale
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
                    nazionale += if (locale) 0 else 1
                }
            }
        }
        // In ordine di partenza; alla stessa ora prima la ferrovia del posto, che così vince i treni doppi.
        val chiavi = LongArray(partenza.n) {
            (partenza[it].toLong() shl 32) or (nazionale[it].toLong() shl 30) or it.toLong()
        }
        chiavi.sort()
        val c = Connessioni(
            ordine = IntArray(chiavi.size) { (chiavi[it] and 0x3FFFFFFFL).toInt() },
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
        // tempo: quando si è in un nodo (in treno o a piedi); pronto: da quando si può salire su un treno lì.
        val tempo = IntArray(nodi) { INFINITO }
        val pronto = IntArray(nodi) { INFINITO }
        // Come ci si è arrivati: connessione di salita e di discesa del treno, nodo da cui si è andati a piedi (-1).
        val tempoSalita = IntArray(nodi) { -1 }
        val tempoDiscesa = IntArray(nodi) { -1 }
        val tempoPiedi = IntArray(nodi) { -1 }
        val prontoSalita = IntArray(nodi) { -1 }
        val prontoDiscesa = IntArray(nodi) { -1 }
        val prontoPiedi = IntArray(nodi) { -1 }
        tempo[origine] = inizio
        pronto[origine] = inizio
        for (i in orario.piediInizio[origine] until orario.piediInizio[origine + 1]) {
            val b = orario.piediVerso[i]
            val t = inizio + orario.piediMinuti[i]
            if (t < tempo[b]) { tempo[b] = t; tempoPiedi[b] = origine }
            if (t < pronto[b]) { pronto[b] = t; prontoPiedi[b] = origine }
        }

        fun arriva(a: Int, t: Int, salita: Int, discesa: Int) {
            if (t < tempo[a]) { tempo[a] = t; tempoSalita[a] = salita; tempoDiscesa[a] = discesa; tempoPiedi[a] = -1 }
            val cambioA = orario.nodi[a].cambio
            if (t + cambioA < pronto[a]) {
                pronto[a] = t + cambioA; prontoSalita[a] = salita; prontoDiscesa[a] = discesa; prontoPiedi[a] = -1
            }
            for (i in orario.piediInizio[a] until orario.piediInizio[a + 1]) {
                val b = orario.piediVerso[i]
                val w = orario.piediMinuti[i]
                if (t + w < tempo[b]) { tempo[b] = t + w; tempoSalita[b] = salita; tempoDiscesa[b] = discesa; tempoPiedi[b] = a }
                val r = t + maxOf(w, cambioA, orario.nodi[b].cambio)
                if (r < pronto[b]) { pronto[b] = r; prontoSalita[b] = salita; prontoDiscesa[b] = discesa; prontoPiedi[b] = a }
            }
        }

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
            if (p > tempo[destinazione]) break
            val i = c.fermata[k]
            val istanza = c.corsa[k] * 3 + c.scarto[k] + 1
            var entrata = salitaCorsa[istanza]
            if (entrata == null && pronto[orario.fermataNodo[i]] <= p && (orario.fermataVincoli[i].toInt() and 1) == 0) {
                entrata = k
                salitaCorsa[istanza] = k
            }
            if (entrata == null) continue
            if ((orario.fermataVincoli[i + 1].toInt() and 2) == 0) {
                arriva(orario.fermataNodo[i + 1], orario.fermataArrivo[i + 1] + c.scarto[k] * 1440, entrata, k)
            }
        }
        if (tempo[destinazione] == INFINITO) return null
        // All'indietro dall'arrivo: un treno alla volta, con i tratti a piedi fra l'uno e l'altro.
        val treni = ArrayList<Treno>()
        var salita = tempoSalita[destinazione]
        var discesa = tempoDiscesa[destinazione]
        val piedi = tempoPiedi[destinazione]
        val piediDopo = if (piedi >= 0 && salita >= 0) (orario.minutiAPiedi(piedi, destinazione) ?: return null) else 0
        var giri = 0
        var completo = false
        while (giri++ < 12) {
            if (salita < 0) return null
            val sale = orario.fermataNodo[c.fermata[salita]]
            var piediPrima = 0
            var fine = sale == origine
            if (!fine && prontoSalita[sale] < 0) {
                // Alla stazione del primo treno si va a piedi dalla partenza.
                if (prontoPiedi[sale] != origine) return null
                piediPrima = orario.minutiAPiedi(origine, sale) ?: return null
                fine = true
            }
            val daDove = if (fine) -1 else prontoPiedi[sale]
            if (daDove >= 0) piediPrima = orario.minutiAPiedi(daDove, sale) ?: return null
            treni.add(0, Treno(c.corsa[salita], c.scarto[salita], c.fermata[salita], c.fermata[discesa] + 1, piediPrima))
            if (fine) {
                completo = true
                break
            }
            salita = prontoSalita[sale]
            discesa = prontoDiscesa[sale]
            if (orario.fermataNodo[c.fermata[discesa] + 1] != (if (daDove >= 0) daDove else sale)) return null
        }
        if (!completo || treni.isEmpty()) return null
        // La ricerca dopo riparte dal treno trovato qui, prima di spostare la salita più avanti.
        val partenzaTreno = treni.first().partenza
        treni[0] = saliDopo(treni[0], origine, inizio)
        val partenza = treni.first().partenza - treni.first().piediPrima
        val attesa = treni.zipWithNext { a, b -> b.partenza - b.piediPrima - a.arrivo }.maxOrNull() ?: 0
        val chiave = treni.joinToString("|") { "${it.corsa}@${it.scarto}:${it.sale}>${it.scende}" }
        val ultimo = treni.last().let { "${it.corsa}/${it.scarto}" }
        return Viaggio(treni, partenza, partenzaTreno, tempo[destinazione], piediDopo, chiave, ultimo, attesa)
    }

    /**
     * Sul primo treno si sale all'ultima fermata utile prima di scendere: la partenza stessa, se il treno ci passa, o
     * la stazione vicina raggiungibile a piedi in tempo (per Sorrento da Napoli Centrale si prende la Circumvesuviana a
     * Piazza Garibaldi, non al capolinea di Porta Nolana).
     */
    private fun saliDopo(primo: Treno, origine: Int, inizio: Int): Treno {
        var migliore = primo
        for (i in primo.sale + 1 until primo.scende) {
            if ((orario.fermataVincoli[i].toInt() and 1) != 0) continue
            val nodo = orario.fermataNodo[i]
            val piedi = if (nodo == origine) 0 else orario.minutiAPiedi(origine, nodo) ?: continue
            if (orario.fermataPartenza[i] + primo.scarto * 1440 - piedi >= inizio) {
                migliore = Treno(primo.corsa, primo.scarto, i, primo.scende, piedi)
            }
        }
        return migliore
    }

    private fun soluzione(v: Viaggio, giorno: Int, origine: Int, arrivo: Int): Soluzione {
        val tappe = v.treni.mapIndexed { n, treno ->
            val corsa = treno.corsa
            val i = treno.sale
            val j = treno.scende
            val partenzaMs = istante(giorno, treno.partenza)
            val arrivoMs = istante(giorno, treno.arrivo)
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
                piediPrimaMinuti = treno.piediPrima.takeIf { it > 0 },
                piediDopoMinuti = if (n == v.treni.lastIndex) v.piediDopo.takeIf { it > 0 } else null,
            )
        }
        val partenzaMs = istante(giorno, v.partenza)
        val arrivoMs = istante(giorno, v.arrivo)
        val minuti = ((arrivoMs - partenzaMs) / 60_000L).toInt()
        return Soluzione(
            origine = orario.nodi[origine].nome,
            destinazione = orario.nodi[arrivo].nome,
            partenzaMs = partenzaMs,
            arrivoMs = arrivoMs,
            partenza = OraRoma.oraMinuti(partenzaMs),
            arrivo = OraRoma.oraMinuti(arrivoMs),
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

        /** L'attesa più lunga a un cambio, come in Binario. */
        private const val ATTESA_MASSIMA = 120

        /** [Soluzione.stato] delle soluzioni calcolate sul telefono: orario programmato, senza prezzo. */
        const val STATO = "ORARIO"
    }
}

/** Pianifica: le soluzioni di lefrecce (con il prezzo) più quelle calcolate sul telefono che lefrecce non ha. */
object UnisciSoluzioni {
    private const val STESSA_CORSA_MS = 60 * 60_000L

    /**
     * Le soluzioni di [lefrecce] più quelle del [telefono] con una sequenza di treni che lefrecce non ha (Italo, le
     * ferrovie regionali, cambi fra imprese). Se lefrecce ha risposto, quelle del telefono si fermano alla sua ultima
     * partenza: le altre arrivano con «altre soluzioni», così l'elenco resta in ordine.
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
