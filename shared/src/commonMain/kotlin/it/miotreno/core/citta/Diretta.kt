package it.miotreno.core.citta

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import it.miotreno.core.fonti.LettoreProtobuf
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

// I ritardi veri dei mezzi: i flussi GTFS-Realtime delle aziende che dicono dove sono i loro bus.

/** Come si chiamano le linee e le fermate del pacchetto in un flusso in tempo reale. */
internal class FlussoVivo(val corse: String, val posizioni: String, val fonte: String, val linee: Map<String, Int>, val fermate: Map<String, Int>)

/** Il file «<città>.vivo» accanto al pacchetto (formato «MTV1», descritto in tools/citta/costruisci_citta.py). */
internal class NomiVivi(val flussi: List<FlussoVivo>) {
    companion object {
        const val FORMATO = "MTV1"
        private const val MASSIMO = 4 * 1024 * 1024

        /** Null se non è integro o non è di [rete]: i posti devono stare nei suoi limiti. */
        fun leggi(dati: ByteArray, rete: ReteUrbana): NomiVivi? = runCatching {
            require(dati.decodeToString(0, 4) == FORMATO)
            val lunghezza = (0..3).fold(0) { v, i -> v or ((dati[4 + i].toInt() and 0xFF) shl (8 * i)) }
            require(lunghezza in 1..MASSIMO)
            val b = Estrai.deflate(dati, 8, lunghezza)
            var p = 0
            fun v(): Int {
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
            fun testo(): String {
                val n = v()
                return b.decodeToString(p, p + n).also { p += n }
            }
            NomiVivi(List(v().also { require(it in 1..20) }) {
                val corse = testo()
                val posizioni = testo()
                val fonte = testo()
                require(corse.startsWith("https://") && (posizioni.isEmpty() || posizioni.startsWith("https://")))
                val linee = HashMap<String, Int>()
                repeat(v()) { linee[testo()] = v().also { require(it in rete.linee.indices) } }
                val fermate = HashMap<String, Int>()
                var posto = 0
                repeat(v()) {
                    val nome = testo()
                    posto += v()
                    require(posto in rete.fermate.indices)
                    fermate[nome] = posto
                }
                FlussoVivo(corse, posizioni, fonte, linee, fermate)
            })
        }.getOrNull()
    }
}

/** Che cosa si sa di un mezzo a una fermata: i minuti di [ritardo] (sotto zero se è in anticipo), se è già [passato], se non passa. */
class StatoVivo(val ritardo: Int, val passato: Boolean, val soppresso: Boolean)

/** I mezzi di una città che in questo momento dicono dove sono. */
class Diretta internal constructor(
    /** Il giorno (dal 1970-01-01) per cui valgono gli orari delle [corse]. */
    internal val giorno: Int,
    val quandoMs: Long,
    /** Chi dà i ritardi: «Roma Mobilità». */
    val fonti: List<String>,
    private val corse: Map<Long, Corsa>,
) {
    /** Per ogni fermata del percorso il ritardo in minuti, o [PASSATA], [SALTATA]. */
    internal class Corsa(val ritardi: IntArray, val soppressa: Boolean) {
        /** Il ritardo di adesso: alla prossima fermata. */
        val adesso: Int get() = ritardi.firstOrNull { it != PASSATA && it != SALTATA } ?: 0
        val finita: Boolean get() = ritardi.all { it == PASSATA }
    }

    val quante: Int get() = corse.size

    internal fun corsa(profilo: Int, partenza: Int): Corsa? = corse[chiave(profilo, partenza)]

    /** Null se di quel mezzo si sa solo l'orario. */
    internal fun stato(profilo: Int, partenza: Int, posto: Int): StatoVivo? {
        val c = corsa(profilo, partenza) ?: return null
        val r = c.ritardi.getOrNull(posto) ?: return null
        return StatoVivo(if (r == PASSATA || r == SALTATA) 0 else r, r == PASSATA, c.soppressa || r == SALTATA)
    }

    /** Gli orari di [g] con i mezzi spostati del loro ritardo e senza quelli soppressi: così la ricerca conta quello che succede davvero. */
    internal fun applica(g: ReteUrbana.Giornata, profili: Int): ReteUrbana.Giornata {
        if (corse.isEmpty()) return g
        val inizio = IntArray(profili + 1)
        val partenze = IntArray(g.partenze.size)
        val ritardi = IntArray(g.partenze.size)
        var n = 0
        for (p in 0 until profili) {
            inizio[p] = n
            for (i in g.inizio[p] until g.inizio[p + 1]) {
                val c = corsa(p, g.partenze[i])
                if (c != null && (c.soppressa || c.finita)) continue
                val r = c?.adesso
                val m = g.partenze[i] + (r ?: 0)
                // Resta in ordine: un bus in ritardo può finire dietro a quello dopo.
                var j = n++
                while (j > inizio[p] && partenze[j - 1] > m) {
                    partenze[j] = partenze[j - 1]
                    ritardi[j] = ritardi[j - 1]
                    j--
                }
                partenze[j] = m
                ritardi[j] = r ?: ReteUrbana.Giornata.SOLO_ORARIO
            }
        }
        inizio[profili] = n
        return ReteUrbana.Giornata(inizio, partenze.copyOf(n), ritardi.copyOf(n))
    }

    internal companion object {
        const val PASSATA = Int.MIN_VALUE
        const val SALTATA = Int.MIN_VALUE + 1

        fun chiave(profilo: Int, partenza: Int): Long = (profilo.toLong() shl 16) or (partenza + 4_000).toLong()
    }
}

/** Una corsa come la scrive il flusso. Gli istanti in secondi, i ritardi in secondi; null se non ci sono. */
internal class CorsaDelFlusso(
    val linea: String, val inizio: String?, val data: String?, val soppressa: Boolean, val ritardo: Int?, val fermate: List<FermataDelFlusso>,
    val id: String = "", val dove: Punto? = null,
) {
    fun con(m: MezzoDelFlusso) = CorsaDelFlusso(linea.ifEmpty { m.linea }, inizio, data, soppressa, ritardo, fermate, id, m.dove)
}

/** [posto]: che fermata è della corsa, da 1; serve dove il flusso non ne scrive il nome (Torino). */
internal class FermataDelFlusso(val fermata: String, val quando: Long?, val ritardo: Int?, val saltata: Boolean, val senzaDati: Boolean, val posto: Int = 0)

/** Dov'è un mezzo e che linea fa, dal flusso delle posizioni. */
internal class MezzoDelFlusso(val linea: String, val dove: Punto?)

/** Legge i flussi (gtfs-realtime.proto) e dà ogni corsa a quella dell'orario sul telefono. */
internal object InterpreteDiretta {
    private const val CANCELLATA = 3
    private const val TOLTA = 7

    fun corse(dati: ByteArray): List<CorsaDelFlusso> {
        val fuori = ArrayList<CorsaDelFlusso>()
        val m = LettoreProtobuf(dati)
        while (m.avanti()) {
            if (m.campo != 2) { m.salta(); continue }
            val entita = m.dentro()
            // Una voce rotta non ferma le altre.
            runCatching { while (entita.avanti()) if (entita.campo == 3) fuori += corsa(entita.dentro()) else entita.salta() }
        }
        return fuori
    }

    /** Il flusso delle posizioni: per ogni corsa la linea e dov'è il mezzo. */
    fun mezzi(dati: ByteArray): Map<String, MezzoDelFlusso> {
        val fuori = HashMap<String, MezzoDelFlusso>()
        val m = LettoreProtobuf(dati)
        while (m.avanti()) {
            if (m.campo != 2) { m.salta(); continue }
            val entita = m.dentro()
            runCatching {
                while (entita.avanti()) {
                    if (entita.campo != 4) { entita.salta(); continue }
                    val v = entita.dentro()
                    var id = ""
                    var linea = ""
                    var dove: Punto? = null
                    while (v.avanti()) when (v.campo) {
                        1 -> v.dentro().let { c -> while (c.avanti()) if (c.campo == 1) id = c.testo() else if (c.campo == 5) linea = c.testo() else c.salta() }
                        2 -> dove = punto(v.dentro())
                        else -> v.salta()
                    }
                    if (id.isNotEmpty()) fuori[id] = MezzoDelFlusso(linea, dove)
                }
            }
        }
        return fuori
    }

    private fun punto(m: LettoreProtobuf): Punto? {
        var la = 0f
        var lo = 0f
        while (m.avanti()) when (m.campo) {
            1 -> la = m.decimale()
            2 -> lo = m.decimale()
            else -> m.salta()
        }
        return if (la == 0f || lo == 0f) null else Punto(la.toDouble(), lo.toDouble())
    }

    private fun corsa(m: LettoreProtobuf): CorsaDelFlusso {
        var id = ""
        var linea = ""
        var inizio: String? = null
        var data: String? = null
        var soppressa = false
        var ritardo: Int? = null
        val fermate = ArrayList<FermataDelFlusso>()
        while (m.avanti()) when (m.campo) {
            1 -> {
                val v = m.dentro()
                while (v.avanti()) when (v.campo) {
                    1 -> id = v.testo()
                    2 -> inizio = v.testo()
                    3 -> data = v.testo()
                    4 -> soppressa = v.intero().toInt().let { it == CANCELLATA || it == TOLTA }
                    5 -> linea = v.testo()
                    else -> v.salta()
                }
            }
            2 -> fermate += fermata(m.dentro())
            5 -> ritardo = m.intero().toInt()
            else -> m.salta()
        }
        return CorsaDelFlusso(linea, inizio, data, soppressa, ritardo, fermate, id)
    }

    private fun fermata(m: LettoreProtobuf): FermataDelFlusso {
        var nome = ""
        var arrivo: Pair<Long?, Int?> = null to null
        var partenza: Pair<Long?, Int?> = null to null
        var stato = 0
        var posto = 0
        while (m.avanti()) when (m.campo) {
            1 -> posto = m.intero().toInt()
            2 -> arrivo = evento(m.dentro())
            3 -> partenza = evento(m.dentro())
            4 -> nome = m.testo()
            5 -> stato = m.intero().toInt()
            else -> m.salta()
        }
        // Chi aspetta vuole sapere quando il mezzo arriva: la partenza vale se l'arrivo non c'è (al capolinea).
        return FermataDelFlusso(nome, arrivo.first ?: partenza.first, arrivo.second ?: partenza.second, stato == 1, stato == 2, posto)
    }

    private fun evento(m: LettoreProtobuf): Pair<Long?, Int?> {
        var ritardo: Int? = null
        var quando: Long? = null
        while (m.avanti()) when (m.campo) {
            1 -> ritardo = m.intero().toInt()
            2 -> quando = m.intero().takeIf { it > 0 }
            else -> m.salta()
        }
        // A cavallo di mezzanotte c'è chi conta un giorno in più o in meno.
        return quando to ritardo?.let { if (it > MEZZO_GIORNO) it - GIORNO else if (it < -MEZZO_GIORNO) it + GIORNO else it }
    }

    /** Le corse di [flusso] riconosciute nell'orario di oggi: la chiave è il profilo e l'ora di partenza. */
    fun abbina(rete: ReteUrbana, flusso: FlussoVivo, corse: List<CorsaDelFlusso>, adessoMs: Long, fuori: MutableMap<Long, Diretta.Corsa>) {
        val d = OraRoma.daEpoch(adessoMs)
        val giorno = OraRoma.giorniDaData(d.anno, d.mese, d.giorno).toInt()
        val giornata = rete.giornata(giorno) ?: return
        val mezzanotte = adessoMs / 1000 - adessoMs / 1000 % 60 - (d.ora * 60 + d.minuto) * 60L
        for (c in corse) {
            val linea = flusso.linee[c.linea] ?: continue
            var fermate = c.fermate.mapNotNull { f -> if (f.senzaDati) null else flusso.fermate[f.fermata]?.let { it to f } }
            val inizio = c.inizio?.let { minuti(it, c.data, giorno) }
            val posti = if (fermate.isEmpty()) c.fermate.filter { !it.senzaDati && it.fermata.isEmpty() && it.posto > 0 } else emptyList()
            val trovata = when {
                fermate.isNotEmpty() -> conFermate(rete, giornata, linea, inizio, fermate, mezzanotte)
                posti.isNotEmpty() -> conPosti(rete, giornata, linea, inizio, posti, c.dove)
                else -> diInizio(rete, giornata, linea, inizio).singleOrNull()
            } ?: continue
            val (percorso, profilo, partenza) = trovata
            if (posti.isNotEmpty()) fermate = posti.map { rete.fila[rete.percorsoInizio[percorso] + it.posto - 1] to it }
            ritardi(rete, percorso, profilo, partenza, c, fermate, mezzanotte)?.let { fuori[Diretta.chiave(profilo, partenza)] = it }
        }
    }

    /** «26:07:00» del 26 dicembre: i minuti dalla mezzanotte di oggi. */
    private fun minuti(inizio: String, data: String?, oggi: Int): Int? {
        val p = inizio.split(':').mapNotNull { it.trim().toIntOrNull() }
        if (p.size < 2) return null
        val del = data?.takeIf { it.length == 8 }?.toIntOrNull()?.let { OraRoma.giorniDaData(it / 10_000, it / 100 % 100, it % 100).toInt() } ?: oggi
        return p[0] * 60 + p[1] + (del - oggi) * 1440
    }

    /** Le corse della linea che partono a quell'ora. Senza fermate (una soppressa, o non ancora partita) vale solo se è una. */
    private fun diInizio(rete: ReteUrbana, g: ReteUrbana.Giornata, linea: Int, inizio: Int?): List<Triple<Int, Int, Int>> {
        if (inizio == null) return emptyList()
        val trovate = ArrayList<Triple<Int, Int, Int>>()
        for (p in 0 until rete.percorsi) if (rete.percorsoLinea[p] == linea) for (pr in rete.percorsoProfili[p] until rete.percorsoProfili[p + 1]) {
            for (i in g.inizio[pr] until g.inizio[pr + 1]) if (g.partenze[i] == inizio) trovate += Triple(p, pr, inizio)
        }
        return trovate.distinct()
    }

    /**
     * Dove il flusso dice solo «la quinta fermata»: la corsa è quella della linea che parte a quell'ora. Se ce ne sono due, una
     * per verso, è quella la cui prossima fermata è vicina al mezzo; se non si capisce, resta l'orario.
     */
    private fun conPosti(rete: ReteUrbana, g: ReteUrbana.Giornata, linea: Int, inizio: Int?, posti: List<FermataDelFlusso>, dove: Punto?): Triple<Int, Int, Int>? {
        val ultimo = posti.maxOf { it.posto }
        val trovate = diInizio(rete, g, linea, inizio).filter { (p) -> rete.percorsoInizio[p + 1] - rete.percorsoInizio[p] >= ultimo }
        if (trovate.size < 2) return trovate.singleOrNull()
        if (dove == null) return null
        val lontano = trovate.map { t ->
            val f = rete.fermate[rete.fila[rete.percorsoInizio[t.first] + posti.first().posto - 1]]
            t to ReteUrbana.metri(dove, Punto(f.latitudine, f.longitudine))
        }.sortedBy { it.second }
        return lontano[0].first.takeIf { lontano[0].second < VICINO_METRI && lontano[1].second > lontano[0].second * 2 + 200 }
    }

    /** La corsa della linea che ferma lì a quell'ora: l'orario è il tempo previsto meno il ritardo, o si conta dalla partenza. */
    private fun conFermate(
        rete: ReteUrbana, g: ReteUrbana.Giornata, linea: Int, inizio: Int?, fermate: List<Pair<Int, FermataDelFlusso>>, mezzanotte: Long,
    ): Triple<Int, Int, Int>? {
        val (prima, f) = fermate.first()
        val ultima = fermate.last().first
        val orario = if (f.quando != null && f.ritardo != null) minuto(f.quando - f.ritardo, mezzanotte) else null
        if (orario == null && inizio == null) return null
        var meglio: Triple<Int, Int, Int>? = null
        var scarto = TOLLERANZA * 10 + 1
        for (q in rete.passaggiInizio[prima] until rete.passaggiInizio[prima + 1]) {
            val p = rete.passaggiPercorso[q]
            if (rete.percorsoLinea[p] != linea) continue
            val posto = rete.passaggiPosto[q]
            val base = rete.percorsoInizio[p]
            // La strada che resta deve finire dove dice il flusso, o almeno passarci.
            if (ultima != prima && (base + posto + 1 until rete.percorsoInizio[p + 1]).none { rete.fila[it] == ultima }) continue
            for (pr in rete.percorsoProfili[p] until rete.percorsoProfili[p + 1]) {
                val dopo = rete.tempi[rete.profiloTempi[pr] + posto]
                for (i in g.inizio[pr] until g.inizio[pr + 1]) {
                    val partenza = g.partenze[i]
                    // La partenza scritta nel flusso decide fra due corse vicine; senza, quella con l'orario più simile.
                    val diInizio = inizio?.let { abs(partenza - it) }
                    val s = when {
                        orario == null -> diInizio!! * 10
                        else -> abs(partenza + dopo - orario) * 10 + minOf(diInizio ?: 0, 9)
                    }
                    if (s < scarto) {
                        scarto = s
                        meglio = Triple(p, pr, partenza)
                    }
                }
            }
        }
        return meglio
    }

    private fun minuto(secondi: Long, mezzanotte: Long): Int = (secondi - mezzanotte).floorDiv(60L).toInt()

    private fun ritardi(
        rete: ReteUrbana, percorso: Int, profilo: Int, partenza: Int, c: CorsaDelFlusso, fermate: List<Pair<Int, FermataDelFlusso>>, mezzanotte: Long,
    ): Diretta.Corsa? {
        val base = rete.percorsoInizio[percorso]
        val quante = rete.percorsoInizio[percorso + 1] - base
        val r = IntArray(quante) { Diretta.PASSATA }
        if (fermate.isEmpty()) {
            if (!c.soppressa && c.ritardo == null) return null
            r.fill((c.ritardo ?: 0).floorDiv(60))
            return Diretta.Corsa(r, c.soppressa)
        }
        var posto = 0
        var ultimo: Int? = null
        for ((f, dati) in fermate) {
            var x = if (dati.fermata.isEmpty()) maxOf(posto, dati.posto - 1) else posto
            while (x < quante && rete.fila[base + x] != f) x++
            if (x == quante) continue
            val previsto = partenza + rete.tempi[rete.profiloTempi[profilo] + x]
            val ritardo = when {
                dati.saltata -> Diretta.SALTATA
                dati.quando != null -> minuto(dati.quando, mezzanotte) - previsto
                dati.ritardo != null -> dati.ritardo.floorDiv(60)
                else -> ultimo ?: 0
            }
            // Oltre due ore non è un ritardo: è un'altra corsa, o un dato sbagliato.
            if (ritardo != Diretta.SALTATA && abs(ritardo) > MASSIMO_MINUTI) return null
            // Le fermate in mezzo tengono il ritardo di quella prima.
            ultimo?.let { u -> for (y in posto until x) r[y] = u }
            r[x] = ritardo
            if (ritardo != Diretta.SALTATA) ultimo = ritardo
            posto = x + 1
        }
        ultimo?.let { u -> for (y in posto until quante) r[y] = u }
        return Diretta.Corsa(r, c.soppressa)
    }

    private const val VICINO_METRI = 1_500.0
    private const val TOLLERANZA = 2
    private const val MASSIMO_MINUTI = 150
    private const val GIORNO = 86_400
    private const val MEZZO_GIORNO = 43_200
}

/** Scarica i flussi, ognuno al massimo ogni mezzo minuto e solo mentre qualcuno guarda. */
class FonteDiretta internal constructor(private val cliente: () -> HttpClient, internal var adesso: () -> Long = ::adessoMs) {
    /** Un flusso già letto: quando, che cosa diceva, la data che gli dà il server e quanto pesava. */
    private class Preso(val quandoMs: Long, val corse: List<CorsaDelFlusso>?, val modificato: String? = null, val byte: Int = 0) {
        /** Di giorno un flusso può pesare molto più che di notte: più è pesante, meno spesso si rilegge. */
        val vale: Long get() = if (byte <= LEGGERO) FRESCO_MS else if (byte <= PESANTE) 2 * FRESCO_MS else 4 * FRESCO_MS
    }

    private val blocco = Mutex()
    private val presi = HashMap<String, Preso>()
    private var client: HttpClient? = null

    /** I mezzi in diretta della città di [c]; null dove nessuno li dice, o se in questo momento non rispondono. */
    suspend fun per(c: CercaUrbana): Diretta? {
        val vivi = c.vivi ?: return null
        return withContext(Dispatchers.Default) {
            blocco.withLock {
                val ora = adesso()
                val corse = HashMap<Long, Diretta.Corsa>()
                val fonti = ArrayList<String>()
                for (f in vivi.flussi) {
                    val preso = presi[f.corse]?.takeIf { ora - it.quandoMs in 0..it.vale } ?: scarica(f, presi[f.corse], ora).also { presi[f.corse] = it }
                    if (preso.corse.isNullOrEmpty()) continue
                    InterpreteDiretta.abbina(c.rete, f, preso.corse, ora, corse)
                    if (f.fonte !in fonti) fonti += f.fonte
                }
                if (corse.isEmpty()) null else Diretta(giornoDi(ora), vivi.flussi.mapNotNull { presi[it.corse]?.quandoMs }.max(), fonti, corse)
            }
        }
    }

    /** Se dall'ultima volta non è cambiato niente, il server lo dice senza rimandare tutto. */
    private suspend fun scarica(f: FlussoVivo, prima: Preso?, ora: Long): Preso = try {
        val x = client ?: cliente().also { client = it }
        val r = x.get(f.corse) { prima?.takeIf { it.corse != null }?.modificato?.let { header(HttpHeaders.IfModifiedSince, it) } }
        when {
            r.status == HttpStatusCode.NotModified && prima != null -> Preso(ora, prima.corse, prima.modificato, prima.byte)
            r.status.isSuccess() -> r.readRawBytes().let { Preso(ora, conLinea(x, f, InterpreteDiretta.corse(it)), r.headers[HttpHeaders.LastModified], it.size) }
            else -> Preso(ora, null)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Preso(ora, null)
    }

    /** A Torino le corse non dicono la linea: la dice il flusso delle posizioni. */
    private suspend fun conLinea(x: HttpClient, f: FlussoVivo, corse: List<CorsaDelFlusso>): List<CorsaDelFlusso> {
        if (f.posizioni.isEmpty() || corse.none { it.linea.isEmpty() && it.id.isNotEmpty() }) return corse
        val r = x.get(f.posizioni)
        if (!r.status.isSuccess()) return corse
        val mezzi = InterpreteDiretta.mezzi(r.readRawBytes())
        return corse.map { c -> mezzi[c.id]?.let(c::con) ?: c }
    }

    private fun giornoDi(ms: Long): Int = OraRoma.daEpoch(ms).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno).toInt() }

    private companion object {
        const val FRESCO_MS = 28_000L
        const val LEGGERO = 200_000
        const val PESANTE = 600_000
    }
}
