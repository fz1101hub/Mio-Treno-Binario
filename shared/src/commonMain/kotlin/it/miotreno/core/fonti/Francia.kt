package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orario.CorsaOrario
import it.miotreno.core.orario.FermataOrario
import it.miotreno.core.orario.Orario
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.CalcoloSalvato
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Una fermata nel flusso in tempo reale: gli istanti previsti (con il ritardo) e i ritardi in secondi. */
class FermataViva(val arrivoMs: Long?, val ritardoArrivo: Int, val partenzaMs: Long?, val ritardoPartenza: Int, val saltata: Boolean)

/** Una corsa nel flusso in tempo reale. [data]: «20261224», se c'è. */
class CorsaViva(val id: String, val data: String?, val soppressa: Boolean, val fermate: List<FermataViva>) {
    /** La stessa corsa se gli istanti del flusso sono quelli programmati, a cui va aggiunto il ritardo. */
    internal fun conRitardoAParte() = CorsaViva(id, data, soppressa, fermate.map { f ->
        FermataViva(f.arrivoMs?.plus(f.ritardoArrivo * 1000L), f.ritardoArrivo, f.partenzaMs?.plus(f.ritardoPartenza * 1000L), f.ritardoPartenza, f.saltata)
    })
}

/** Un avviso di SNCF su alcuni treni, nelle lingue in cui l'hanno scritto (codice di lingua → testo). */
data class AvvisoFrancia(val testi: Map<String, String>) {
    fun testo(lingua: String): String = testi[lingua] ?: testi["fr"] ?: testi.values.first()
}

/** Quello che si sa adesso di un treno francese: [vivo] false se c'è solo l'orario programmato. */
class StatoFrancia(val andamento: Andamento, val vivo: Boolean)

/**
 * I treni francesi dell'orario sul telefono (la Riviera, il Fréjus, Milano–Parigi) con i ritardi di SNCF e di Trenitalia
 * France, dai flussi GTFS-Realtime del punto di accesso nazionale francese (transport.data.gouv.fr, licenza ODbL). Le
 * fermate e gli orari vengono dall'orario sul telefono; dove non c'è (widget, orologi) bastano la salita e la discesa del
 * viaggio che si mostra. Il binario di partenza dall'Italia viene dal monitor di RFI.
 */
class Francia(private val client: HttpClient, private val monitor: MonitorRfi?) {
    private val memoria = Mutex()
    private var sncf: Pair<Long, FlussoFrancia>? = null
    private var trenitalia: Pair<Long, FlussoFrancia>? = null
    private var notizie: Pair<Long, Map<Int, AvvisoFrancia>>? = null
    private val monitorati = mutableMapOf<Int, Pair<Long, List<RigaMonitor>>>()

    /** Quando un indirizzo non ha risposto: per mezzo minuto non si riprova, o ogni treno dell'elenco aspetterebbe da capo. */
    private val falliti = mutableMapOf<String, Long>()

    /** Il treno di oggi [numero], se è un treno francese dell'orario sul telefono; null se non lo è o se di lui non si sa più niente. */
    @Throws(Exception::class)
    suspend fun andamento(numero: Int): Andamento? = stato(numero, adessoMs())?.andamento

    suspend fun stato(numero: Int, adessoMs: Long): StatoFrancia? {
        return stato(corsaIntera(numero, adessoMs) ?: return null, adessoMs)
    }

    /** Il treno della [tappa]: con tutte le fermate dove c'è l'orario, altrimenti solo dove si sale e dove si scende. */
    suspend fun stato(tappa: Tappa, adessoMs: Long): StatoFrancia? {
        val numero = tappa.numero ?: return null
        val corsa = corsaIntera(numero, adessoMs)
        if (corsa != null) return stato(corsa, adessoMs)
        return if (ProssimiTreni.calcolo?.orario != null) null else stato(corsaDi(tappa, numero), adessoMs)
    }

    private suspend fun corsaIntera(numero: Int, adessoMs: Long): CorsaOrario? = withContext(Dispatchers.Default) {
        when (val calcolo = ProssimiTreni.calcolo) {
            is CalcoloSalvato -> calcolo.corsa(numero, adessoMs)
            else -> calcolo?.orario?.let { corsaDiOggi(it, numero, adessoMs) }
        }
    }

    /** Lo stato di [corsa]; null se dovrebbe essere in viaggio e nessuna fonte ne parla. */
    suspend fun stato(corsa: CorsaOrario, adessoMs: Long): StatoFrancia? {
        val parte = corsa.fermate.first().partenzaMs ?: return null
        val arriva = corsa.fermate.last().arrivoMs ?: return null
        // I flussi hanno solo i treni in viaggio o in partenza entro un'ora.
        val viva = if (adessoMs < parte - ANTICIPO_MS || adessoMs > arriva + CODA_MS) null else cercaViva(corsa)
        val riga = rigaMonitor(corsa, adessoMs)
        if (viva == null && riga?.second?.ritardo == null && adessoMs > parte + 60_000L) return null
        return StatoFrancia(InterpreteFrancia.andamento(corsa, viva, riga, adessoMs), viva != null || riga?.second?.ritardo != null)
    }

    private suspend fun cercaViva(corsa: CorsaOrario): CorsaViva? = provaONull {
        withContext(Dispatchers.Default) {
            if (corsa.pack == PACK) {
                val flusso = memoria.withLock {
                    sncf?.takeIf { fresca(it.first, FRESCO_MS) }?.second ?: InterpreteFrancia.flusso(scarica(SNCF)).also { sncf = adessoMs() to it }
                }
                flusso.corsa(corsa)
            } else {
                val flusso = memoria.withLock {
                    trenitalia?.takeIf { fresca(it.first, FRESCO_MS) }?.second ?: InterpreteFrancia.flusso(scarica(TRENITALIA)).also { trenitalia = adessoMs() to it }
                }
                flusso.perOrario(corsa)
            }
        }
    }

    /** Il binario (e il ritardo) alla partenza dall'Italia, dal monitor della stazione: la posizione della fermata e la riga. */
    private suspend fun rigaMonitor(corsa: CorsaOrario, adessoMs: Long): Pair<Int, RigaMonitor>? {
        val m = monitor ?: return null
        val posto = corsa.fermate.indexOfFirst { f ->
            val parte = f.partenzaMs
            val stazione = stazioneMonitor(f)
            parte != null && stazione != null && adessoMs in parte - stazione.anticipoMs..parte + 40 * 60_000L
        }
        val fermata = corsa.fermate.getOrNull(posto) ?: return null
        val luogo = stazioneMonitor(fermata)?.luogo ?: return null
        val righe = memoria.withLock {
            monitorati[luogo]?.takeIf { fresca(it.first, 60_000L) }?.second
                ?: provaONull { m.righe(TipoTabellone.PARTENZE, luogo) }.orEmpty().also { monitorati[luogo] = adessoMs() to it }
        }
        return InterpreteFrancia.nelMonitor(righe, corsa, fermata)?.let { posto to it }
    }

    /** Lavori e modifiche annunciati da SNCF, per numero di treno; vuoto se il servizio non risponde. */
    suspend fun avvisi(): Map<Int, AvvisoFrancia> = provaONull {
        memoria.withLock {
            notizie?.takeIf { fresca(it.first, 15 * 60_000L) }?.second
                ?: withContext(Dispatchers.Default) { InterpreteFrancia.avvisi(scarica(AVVISI), adessoMs()) }.also { notizie = adessoMs() to it }
        }
    }.orEmpty()

    private fun fresca(quando: Long, durata: Long) = adessoMs() - quando in 0..durata

    /** Da chiamare con [memoria] già presa. */
    private suspend fun scarica(indirizzo: String): ByteArray {
        if (falliti[indirizzo]?.let { fresca(it, 30_000L) } == true) throw ErroreFonte("transport.data.gouv.fr non ha risposto poco fa")
        try {
            val risposta = client.get(indirizzo)
            if (risposta.status.value !in 200..299) throw ErroreFonte("transport.data.gouv.fr risponde ${risposta.status.value}")
            return risposta.readRawBytes().also { falliti.remove(indirizzo) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            falliti[indirizzo] = adessoMs()
            throw e as? ErroreFonte ?: ErroreFonte("transport.data.gouv.fr non raggiungibile: ${e.message}", e)
        }
    }

    private suspend fun <T> provaONull(blocco: suspend () -> T): T? = try {
        blocco()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        /** [Andamento.codiceOrigine] dei treni che si chiedono a questa fonte. */
        const val ORIGINE = "FRANCIA"

        /** L'orario di SNCF nell'indice sul telefono. */
        const val PACK = "sncf"

        /** Le sigle di SNCF: con ViaggiaTreno lo stesso numero sarebbe un altro treno. */
        val SIGLE = setOf("TER", "TGV", "OUIGO", "INT")

        private const val BASE = "https://proxy.transport.data.gouv.fr/resource/"
        private const val SNCF = BASE + "sncf-gtfs-rt-trip-updates"
        private const val TRENITALIA = BASE + "trenitalia-gtfs-rt"
        private const val AVVISI = BASE + "sncf-gtfs-rt-service-alerts"

        /** I flussi si aggiornano ogni due minuti. */
        private const val FRESCO_MS = 110_000L
        const val ANTICIPO_MS = 75 * 60_000L
        private const val CODA_MS = 90 * 60_000L

        /** Una stazione nel monitor di RFI: il suo numero e quanto prima della partenza vale la pena di scaricarlo. */
        private class StazioneMonitor(val codice: String, val nome: String, val luogo: Int, val anticipoMs: Long)

        /**
         * Le stazioni italiane da cui partono i treni francesi. Il monitor di Ventimiglia pesa 60 KB, quelli di Milano e
         * Torino 300: lì si guarda solo poco prima. I numeri li ricontrolla ogni settimana «Orari ufficiali».
         */
        private val MONITOR = listOf(
            StazioneMonitor("S04501", "Ventimiglia", 339, 60 * 60_000L), StazioneMonitor("S01645", "Milano Porta Garibaldi", 1715, 20 * 60_000L),
            StazioneMonitor("S00035", "Torino Porta Susa", 3163, 20 * 60_000L),
        )

        private fun stazioneMonitor(f: FermataOrario): StazioneMonitor? =
            MONITOR.firstOrNull { it.codice == f.codice || f.codice.isEmpty() && it.nome.equals(f.nome, ignoreCase = true) }

        /** La stessa per tutta l'app (o tutto il widget): i flussi si scaricano una volta sola, anche con più schermate o widget. */
        val condivisa: Francia by lazy { Francia(creaClientHttp(), MonitorRfi.condiviso) }

        /** Il treno della [tappa] con le sole fermate che si sanno. */
        internal fun corsaDi(tappa: Tappa, numero: Int) = CorsaOrario(
            sigla = tappa.sigla, numero = numero, pack = PACK, giornoMs = OraRoma.mezzanotte(tappa.partenzaMs),
            fermate = listOf(FermataOrario("", tappa.origine, null, tappa.partenzaMs), FermataOrario("", tappa.destinazione, tappa.arrivoMs, null)),
        )

        /** I numeri dei treni fra l'Italia e la Francia: Trenitalia usa per i Frecciarossa di Parigi quelli da 9200. */
        val INTERNAZIONALI = 9200..9299

        /** Il treno [numero] in viaggio o in partenza oggi (dopo mezzanotte, prima quello di ieri se non è ancora arrivato). */
        fun corsaDiOggi(o: Orario, numero: Int, adessoMs: Long): CorsaOrario? {
            val oggi = OraRoma.daEpoch(adessoMs).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
            fun del(giorno: Int): CorsaOrario? = o.corsa(PACK, numero, giorno)
                ?: if (numero in INTERNAZIONALI) o.corsa("trenitalia", numero, giorno)?.takeIf { c -> c.fermate.any { oltreconfine(it.codice) } } else null
            return del(oggi - 1)?.takeIf { (it.fermate.last().arrivoMs ?: 0L) > adessoMs } ?: del(oggi)
        }

        /** La stazione è oltre il confine francese (Modane e Mentone hanno anche un codice italiano)? */
        fun oltreconfine(codice: String): Boolean = codice == "S00201" || codice == "S75648" || !codice.startsWith("S")
    }
}

/** Il flusso in tempo reale, con le corse trovate per numero (SNCF) o per orario (Trenitalia France, che usa codici suoi). */
class FlussoFrancia internal constructor(private val perNumero: Map<Int, List<LettoreProtobuf>>, private val tutte: List<LettoreProtobuf>) {
    val corse: Int get() = tutte.size

    /** Quella con gli stessi orari (anche se il viaggio comincia dopo mezzanotte, con la data di ieri), poi quella dello stesso giorno. */
    fun corsa(c: CorsaOrario): CorsaViva? {
        val trovate = perNumero[c.numero].orEmpty().mapNotNull(InterpreteFrancia::corsa)
        val orari = c.fermate.flatMap { listOfNotNull(it.arrivoMs, it.partenzaMs) }.toSet()
        trovate.firstOrNull { v -> v.fermate.any { f -> InterpreteFrancia.programmati(f).any { it in orari } } }?.let { return it }
        val data = OraRoma.daEpoch(c.giornoMs + 12 * 3_600_000L).let { d -> "${d.anno}${due(d.mese)}${due(d.giorno)}" }
        return trovate.firstOrNull { it.data == data } ?: trovate.singleOrNull { it.data == null }
    }

    /**
     * La corsa con almeno due fermate agli stessi orari programmati di [c]. Trenitalia France scrive in «time» l'orario
     * programmato invece di quello previsto (visto il 24 dicembre 2026): si provano tutti e due i modi.
     */
    fun perOrario(c: CorsaOrario): CorsaViva? {
        val orari = c.fermate.flatMap { listOfNotNull(it.arrivoMs, it.partenzaMs) }.toSet()
        fun uguali(v: CorsaViva) = v.fermate.count { f -> InterpreteFrancia.programmati(f).any { it in orari } }
        return tutte.asSequence().mapNotNull(InterpreteFrancia::corsa).flatMap { sequenceOf(it.conRitardoAParte(), it) }
            .map { it to uguali(it) }.filter { it.second >= 2 }.maxByOrNull { it.second }?.first
    }

    private fun due(n: Int) = n.toString().padStart(2, '0')
}

/** Legge i messaggi GTFS-Realtime (protobuf) e li unisce all'orario sul telefono. I numeri sono i campi di gtfs-realtime.proto. */
object InterpreteFrancia {
    /** «OCESN9292F…», «OCESA86014F…»: le due lettere sono la società di SNCF (SN Voyageurs, SA Sud Azur, che fa Nizza–Ventimiglia). */
    private val NUMERO = Regex("^OCE[A-Z]{2}(\\d+)")
    private const val CANCELLATA = 3
    private const val SALTATA = 1

    /** Le cause che cambiano il viaggio (dal guasto tecnico in su) e gli effetti che non dicono niente a chi viaggia. */
    private const val PRIMA_CAUSA = 3
    private val SOLO_NOTIZIE = setOf(7, 8)

    fun flusso(dati: ByteArray): FlussoFrancia {
        val perNumero = HashMap<Int, MutableList<LettoreProtobuf>>()
        val tutte = ArrayList<LettoreProtobuf>()
        val m = LettoreProtobuf(dati)
        while (m.avanti()) {
            if (m.campo != 2) { m.salta(); continue }
            val entita = m.dentro()
            while (entita.avanti()) {
                if (entita.campo != 3) { entita.salta(); continue }
                val aggiornamento = entita.dentro()
                tutte += aggiornamento.daCapo()
                numero(idCorsa(aggiornamento.daCapo()))?.let { perNumero.getOrPut(it) { ArrayList(1) } += aggiornamento.daCapo() }
            }
        }
        return FlussoFrancia(perNumero, tutte)
    }

    fun numero(id: String?): Int? = id?.let { NUMERO.find(it) }?.groupValues?.get(1)?.toIntOrNull()

    private fun idCorsa(aggiornamento: LettoreProtobuf): String? {
        while (aggiornamento.avanti()) if (aggiornamento.campo == 1) return idViaggio(aggiornamento.dentro()) else aggiornamento.salta()
        return null
    }

    private fun idViaggio(viaggio: LettoreProtobuf): String? {
        while (viaggio.avanti()) if (viaggio.campo == 1) return viaggio.testo() else viaggio.salta()
        return null
    }

    internal fun corsa(aggiornamento: LettoreProtobuf): CorsaViva? = runCatching {
        val m = aggiornamento.daCapo()
        var id = ""
        var data: String? = null
        var soppressa = false
        val fermate = ArrayList<FermataViva>()
        while (m.avanti()) when (m.campo) {
            1 -> {
                val v = m.dentro()
                while (v.avanti()) when (v.campo) {
                    1 -> id = v.testo()
                    3 -> data = v.testo()
                    4 -> soppressa = v.intero().toInt() == CANCELLATA
                    else -> v.salta()
                }
            }
            2 -> fermate += fermata(m.dentro())
            else -> m.salta()
        }
        CorsaViva(id, data, soppressa, fermate)
    }.getOrNull()

    private fun fermata(m: LettoreProtobuf): FermataViva {
        var arrivo: Pair<Long?, Int> = null to 0
        var partenza: Pair<Long?, Int> = null to 0
        var saltata = false
        while (m.avanti()) when (m.campo) {
            2 -> arrivo = evento(m.dentro())
            3 -> partenza = evento(m.dentro())
            5 -> saltata = m.intero().toInt() == SALTATA
            else -> m.salta()
        }
        return FermataViva(arrivo.first, arrivo.second, partenza.first, partenza.second, saltata)
    }

    /** L'istante previsto in millisecondi e il ritardo in secondi. */
    private fun evento(m: LettoreProtobuf): Pair<Long?, Int> {
        var ritardo = 0
        var quando: Long? = null
        while (m.avanti()) when (m.campo) {
            1 -> ritardo = m.intero().toInt()
            2 -> quando = m.intero() * 1000
            else -> m.salta()
        }
        return quando to ritardo
    }

    /**
     * La riga di [corsa] nel monitor della stazione di [fermata]. RFI a volte dà ai TER un numero suo (87078 per l'86078):
     * se il numero non c'è vale il treno di SNCF che parte alla stessa ora.
     */
    fun nelMonitor(righe: List<RigaMonitor>, corsa: CorsaOrario, fermata: FermataOrario): RigaMonitor? {
        righe.firstOrNull { it.numero == corsa.numero }?.let { return it }
        if (corsa.pack != Francia.PACK) return null
        val ora = fermata.partenzaMs?.let(OraRoma::oraMinuti)?.padStart(5, '0') ?: return null
        return righe.singleOrNull { "SNCF" in it.impresa.uppercase() && it.orario.padStart(5, '0') == ora }
    }

    /** Gli orari programmati di [f]: quelli previsti senza il ritardo. */
    internal fun programmati(f: FermataViva): List<Long> =
        listOfNotNull(f.arrivoMs?.let { it - f.ritardoArrivo * 1000L }, f.partenzaMs?.let { it - f.ritardoPartenza * 1000L })

    /**
     * L'andamento di [corsa] con i ritardi di [viva]: ogni fermata prende quelli della fermata con lo stesso orario
     * programmato; una senza riscontro tiene il ritardo di quella prima. [monitor]: la fermata e la sua riga nel monitor di
     * RFI, per il binario.
     */
    fun andamento(corsa: CorsaOrario, viva: CorsaViva?, monitor: Pair<Int, RigaMonitor>?, adessoMs: Long): Andamento {
        var dopo = 0
        var ultimo = 0
        val riga = monitor?.second
        val fermate = corsa.fermate.mapIndexed { i, f ->
            val v = viva?.fermate?.let { fv ->
                val j = (dopo until fv.size).firstOrNull { k -> programmati(fv[k]).any { it == f.arrivoMs || it == f.partenzaMs } }
                j?.let { dopo = it + 1; fv[it] }
            }
            val ritardoArrivo = if (v?.arrivoMs != null) v.ritardoArrivo / 60 else ultimo
            val ritardoPartenza = if (v?.partenzaMs != null) v.ritardoPartenza / 60 else ritardoArrivo
            // Senza il flusso vale il ritardo del monitor, dalla sua stazione in poi.
            ultimo = if (viva == null && i == monitor?.first) riga?.ritardo ?: 0 else ritardoPartenza
            val minuti = maxOf(0, if (f.partenzaMs == null) ritardoArrivo else ultimo)
            fun reale(programmato: Long?, ritardo: Int): Long? =
                programmato?.plus(maxOf(0, ritardo) * 60_000L)?.takeIf { viva != null && !viva.soppressa && v?.saltata != true && it <= adessoMs }
            Fermata(
                codice = f.codice, nome = f.nome, tipo = if (i == 0) "P" else if (i == corsa.fermate.lastIndex) "A" else "F",
                arrivoProgrammatoMs = f.arrivoMs, partenzaProgrammataMs = f.partenzaMs,
                arrivoRealeMs = reale(f.arrivoMs, ritardoArrivo), partenzaRealeMs = reale(f.partenzaMs, ultimo), ritardo = minuti,
                binarioProgrammato = if (i == monitor?.first) riga?.binario else null, binarioEffettivo = null, soppressa = v?.saltata == true,
            )
        }
        val passate = fermate.indexOfLast { it.passata }
        val prossima = fermate.getOrNull(passate + 1) ?: fermate.last()
        val fatta = fermate.getOrNull(passate)
        return Andamento(
            numero = corsa.numero, categoria = corsa.sigla, origine = corsa.fermate.first().nome, destinazione = corsa.fermate.last().nome,
            ritardo = prossima.ritardo, soppresso = viva?.soppressa == true || riga?.soppresso == true, variato = fermate.any { it.soppressa },
            arrivato = fermate.last().passata, nonPartito = passate < 0,
            ultimoRilevamentoLuogo = fatta?.nome,
            // Prima della partenza dice quando si è saputo che è in orario ([Andamento.ritardoNoto]).
            ultimoRilevamentoMs = if (fatta != null) fatta.partenzaRealeMs ?: fatta.arrivoRealeMs else if (viva != null) adessoMs else null,
            fermate = fermate, codiceOrigine = Francia.ORIGINE, dataPartenzaMs = corsa.giornoMs,
        )
    }

    /** Gli avvisi in corso che cambiano il viaggio, per numero di treno; di più avvisi sullo stesso treno vale quello che ne riguarda meno. */
    fun avvisi(dati: ByteArray, adessoMs: Long): Map<Int, AvvisoFrancia> {
        val fuori = HashMap<Int, Pair<Int, AvvisoFrancia>>()
        val m = LettoreProtobuf(dati)
        while (m.avanti()) {
            if (m.campo != 2) { m.salta(); continue }
            val entita = m.dentro()
            while (entita.avanti()) if (entita.campo == 5) avviso(entita.dentro(), adessoMs / 1000, fuori) else entita.salta()
        }
        return fuori.mapValues { it.value.second }
    }

    private fun avviso(m: LettoreProtobuf, adesso: Long, fuori: MutableMap<Int, Pair<Int, AvvisoFrancia>>) {
        val treni = LinkedHashSet<Int>()
        val periodi = ArrayList<LongRange>()
        var causa = 0
        var effetto = 0
        var testi = emptyMap<String, String>()
        while (m.avanti()) when (m.campo) {
            1 -> periodi += periodo(m.dentro())
            5 -> {
                val chi = m.dentro()
                while (chi.avanti()) if (chi.campo == 4) numero(idViaggio(chi.dentro()))?.let { treni += it } else chi.salta()
            }
            6 -> causa = m.intero().toInt()
            7 -> effetto = m.intero().toInt()
            10 -> testi = tradotto(m.dentro())
            else -> m.salta()
        }
        if (testi.isEmpty() || causa < PRIMA_CAUSA || effetto in SOLO_NOTIZIE) return
        if (periodi.isNotEmpty() && periodi.none { adesso in it }) return
        val avviso = AvvisoFrancia(testi)
        for (t in treni) if (fuori[t].let { it == null || it.first > treni.size }) fuori[t] = treni.size to avviso
    }

    /** Da quando a quando vale un avviso, in secondi; senza un estremo vale sempre da quella parte. */
    private fun periodo(m: LettoreProtobuf): LongRange {
        var da = 0L
        var a = Long.MAX_VALUE
        while (m.avanti()) when (m.campo) {
            1 -> da = m.intero()
            2 -> a = m.intero()
            else -> m.salta()
        }
        return da..a
    }

    private fun tradotto(m: LettoreProtobuf): Map<String, String> {
        val testi = LinkedHashMap<String, String>()
        while (m.avanti()) {
            if (m.campo != 1) { m.salta(); continue }
            val v = m.dentro()
            var testo = ""
            var lingua = "fr"
            while (v.avanti()) when (v.campo) {
                1 -> testo = v.testo()
                2 -> lingua = v.testo().take(2).lowercase()
                else -> v.salta()
            }
            val pulito = testo.replace(ETICHETTE, " ").replace(SPAZI, " ").trim().removeSuffix(".").trim()
            if (pulito.isNotEmpty()) testi[lingua] = pulito
        }
        return testi
    }

    private val ETICHETTE = Regex("<[^>]*>")
    private val SPAZI = Regex("\\s+")
}

/** Un messaggio protobuf letto campo per campo, senza copiare i byte. Un messaggio rotto dà un'eccezione, che chi legge raccoglie. */
class LettoreProtobuf private constructor(private val b: ByteArray, private val inizio: Int, private val fine: Int) {
    constructor(b: ByteArray) : this(b, 0, b.size)

    private var p = inizio
    private var tipo = 0

    /** Il numero del campo letto da [avanti]. */
    var campo = 0
        private set

    fun daCapo() = LettoreProtobuf(b, inizio, fine)

    /** Passa al campo dopo; false alla fine. Il valore va letto o saltato prima di richiamarla. */
    fun avanti(): Boolean {
        if (p >= fine) return false
        val chiave = varint()
        campo = (chiave ushr 3).toInt()
        tipo = (chiave and 7).toInt()
        return true
    }

    fun intero(): Long {
        require(tipo == 0) { "campo $campo: tipo $tipo" }
        return varint()
    }

    fun dentro(): LettoreProtobuf {
        val (da, a) = pezzo()
        return LettoreProtobuf(b, da, a)
    }

    fun testo(): String {
        val (da, a) = pezzo()
        return b.decodeToString(da, a)
    }

    /** Un numero con la virgola a 32 bit: latitudine e longitudine di un mezzo. */
    fun decimale(): Float {
        require(tipo == 5 && p + 4 <= fine) { "campo $campo di tipo $tipo" }
        val v = (0..3).fold(0) { r, i -> r or ((b[p + i].toInt() and 0xFF) shl (8 * i)) }
        p += 4
        return Float.fromBits(v)
    }

    fun salta() {
        when (tipo) {
            0 -> varint()
            1 -> p += 8
            2 -> pezzo()
            5 -> p += 4
            else -> throw IllegalArgumentException("tipo $tipo")
        }
        require(p <= fine) { "messaggio tagliato" }
    }

    private fun pezzo(): Pair<Int, Int> {
        require(tipo == 2) { "campo $campo: tipo $tipo" }
        val quanti = varint()
        require(quanti in 0..(fine - p).toLong()) { "messaggio tagliato" }
        val da = p
        p += quanti.toInt()
        return da to p
    }

    private fun varint(): Long {
        var x = 0L
        var spostamento = 0
        while (true) {
            require(p < fine && spostamento < 64) { "messaggio tagliato" }
            val c = b[p++].toInt()
            x = x or ((c and 0x7F).toLong() shl spostamento)
            if (c and 0x80 == 0) return x
            spostamento += 7
        }
    }
}
