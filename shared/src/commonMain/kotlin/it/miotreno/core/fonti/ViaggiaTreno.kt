package it.miotreno.core.fonti

import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.ricerca.CercaStazioni
import it.miotreno.core.seguito.TrattoSeguente
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Stima
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.CorsaTrovata
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** La fonte non ha risposto o ha risposto male. Il messaggio è per i log, non per l'utente. */
class ErroreFonte(messaggio: String, causa: Throwable? = null) : Exception(messaggio, causa)

/** Una pagina al posto dei dati: il sito in manutenzione, o la rete di un treno o di un bar che chiede di accedere. */
internal fun nonSonoDati(testo: String): Boolean = testo.trimStart().startsWith("<")

fun creaClientHttp(): HttpClient = HttpClient {
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = 6_000
        requestTimeoutMillis = 10_000
        socketTimeoutMillis = 10_000
    }
}

/**
 * Accesso a ViaggiaTreno (RFI). Le richieste partono dal dispositivo: nessun server in mezzo.
 * In HTTPS; in HTTP solo dove è ViaggiaTreno, in HTTPS, a rimandare lì ([scarica]).
 */
class ViaggiaTreno(
    private val client: HttpClient,
    /** Se c'è, i tabelloni includono anche i treni Italo e le corse Italo si possono aprire. */
    private val italo: Italo?,
    /** Se c'è, si possono aprire anche i treni francesi dell'orario sul telefono, con i ritardi di SNCF. */
    val francia: Francia?,
    /** Se c'è, binario e ritardo alla partenza si confermano con il monitor di RFI della stazione. */
    private val monitor: MonitorRfi? = null,
) {
    constructor(client: HttpClient, italo: Italo?, francia: Francia?) : this(client, italo, francia, null)

    constructor(client: HttpClient) : this(client, null, null)

    constructor(client: HttpClient, italo: Italo?) : this(client, italo, null)

    /** Con Italo e i treni francesi; per Swift, che non vede i valori predefiniti dei parametri. */
    constructor() : this(creaClientHttp(), Italo(), Francia.condivisa, MonitorRfi.condiviso)

    /** Le richieste («partenze», «andamentoTreno»…) che ViaggiaTreno serve solo in HTTP: si va lì subito, senza farsi rimandare ogni volta. */
    @Volatile
    private var inChiaro = emptySet<String>()

    @Throws(Exception::class)
    suspend fun cercaStazioni(testo: String): List<Stazione> {
        val pulito = testo.trim()
        // Un indirizzo non è una stazione, e non deve uscire dal telefono.
        if (pulito.length < 2 || CercaStazioni.sembraIndirizzo(pulito)) return emptyList()
        return InterpreteViaggiaTreno.stazioni(scarica("autocompletaStazione/" + codificaPercorso(pulito)))
    }

    @Throws(Exception::class)
    suspend fun tabellone(tipo: TipoTabellone, codiceStazione: String, quandoMs: Long): List<RigaTabellone> {
        val percorso = if (tipo == TipoTabellone.PARTENZE) "partenze" else "arrivi"
        val alMinuto = quandoMs - quandoMs % 60_000L
        val testo = scarica("$percorso/$codiceStazione/" + codificaPercorso(OraRoma.perViaggiaTreno(alMinuto)))
        return InterpreteViaggiaTreno.tabellone(testo, tipo)
    }

    /** I treni già in orario passato ma non ancora partiti da [codiceStazione], perché in ritardo: il più vicino a partire prima. */
    @Throws(Exception::class)
    suspend fun ancoraDaPartire(codiceStazione: String, adessoMs: Long): List<RigaTabellone> =
        tabellone(TipoTabellone.PARTENZE, codiceStazione, adessoMs - 2 * 3_600_000L)
            .filter { !it.soppresso && it.orarioMs < adessoMs && it.previstoMs >= adessoMs - 60_000L }
            .sortedBy { it.previstoMs }

    /**
     * Il tabellone di adesso più i treni di due ore fa ancora da partire o arrivare: ViaggiaTreno parte
     * dall'ora chiesta e non elencherebbe un treno delle 18 che alle 18:20 ha ancora 40 minuti di ritardo.
     */
    @Throws(Exception::class)
    suspend fun tabelloneConRitardatari(tipo: TipoTabellone, codiceStazione: String): List<RigaTabellone> =
        coroutineScope {
            val adesso = adessoMs()
            val prima = async { runCatching { tabellone(tipo, codiceStazione, adesso - 2 * 3_600_000L) }.getOrNull() }
            val diItalo = async {
                if (italo == null) emptyList() else runCatching { italo.tabellone(tipo, codiceStazione) }.getOrDefault(emptyList())
            }
            val ora = tabellone(tipo, codiceStazione, adesso)
            val viste = ora.map { chiave(it) }.toMutableSet()
            val ritardatari = prima.await().orEmpty().filter { riga ->
                riga.previstoMs >= adesso - 60_000L && !riga.soppresso && viste.add(chiave(riga))
            }
            val numeri = (ora + ritardatari).map { it.numero }.toSet()
            val italoUtili = diItalo.await().filter { riga ->
                riga.numero !in numeri && (riga.previstoMs >= adesso - 60_000L || riga.soppresso) &&
                    riga.orarioMs <= adesso + 4 * 3_600_000L
            }
            (ritardatari + ora + italoUtili).sortedBy { it.orarioMs }
        }

    @Throws(Exception::class)
    suspend fun cercaTreno(numero: Int): List<CorsaTrovata> =
        InterpreteViaggiaTreno.corseTrovate(scarica("cercaNumeroTrenoTrenoAutocomplete/$numero"))

    @Throws(Exception::class)
    suspend fun andamento(codiceOrigine: String, numero: Int, dataPartenzaMs: Long): Andamento {
        if (codiceOrigine == Italo.ORIGINE) {
            return italo?.andamento(numero) ?: throw ErroreFonte("Italo non conosce il treno $numero")
        }
        if (codiceOrigine == Francia.ORIGINE) {
            return francia?.andamento(numero) ?: throw ErroreFonte("SNCF non parla del treno $numero")
        }
        val testo = scarica("andamentoTreno/$codiceOrigine/$numero/$dataPartenzaMs")
        val a = InterpreteViaggiaTreno.andamento(testo) ?: throw ErroreFonte("andamento vuoto per $numero")
        return if (a.codiceOrigine.isEmpty() || a.dataPartenzaMs == 0L) {
            a.copy(codiceOrigine = codiceOrigine, dataPartenzaMs = dataPartenzaMs)
        } else {
            a
        }
    }

    /**
     * Gli andamenti di oggi dei treni di numero [numero] e sigla [sigla]: i treni Italo (sigla [Italo.SIGLA], dall'orario
     * sul telefono) si chiedono a Italo, quelli di SNCF alle fonti francesi; quelli delle ferrovie che ViaggiaTreno non
     * segue ([SENZA_VIAGGIATRENO]) non si chiedono, perché lo stesso numero sarebbe un altro treno; gli altri come
     * [andamentiDiOggi].
     */
    @Throws(Exception::class)
    suspend fun andamentiPerSigla(sigla: String, numero: Int): List<Andamento> = when {
        sigla == Italo.SIGLA -> listOfNotNull(italo?.andamento(numero))
        sigla in Francia.SIGLE -> listOfNotNull(francia?.andamento(numero))
        sigla in SENZA_VIAGGIATRENO -> emptyList()
        else -> andamentiDiOggi(numero)
    }

    /**
     * L'andamento del treno di [tappa], solo se è proprio quel treno ([scegli]). Se parte fra poco, binario e ritardo sono confermati dal
     * monitor della stazione dove si sale; se ViaggiaTreno non risponde, bastano quelli.
     */
    @Throws(Exception::class)
    suspend fun andamentoDellaTappa(tappa: Tappa): Andamento? = coroutineScope {
        val numero = tappa.numero ?: return@coroutineScope null
        if (tappa.sigla in Francia.SIGLE) return@coroutineScope francia?.stato(tappa, adessoMs())?.andamento?.takeIf { corrisponde(it, tappa) }
        val riga = if (daConfermare(tappa)) async { rigaMonitor(tappa) } else null
        try {
            val a = scegli(andamentiPerSigla(tappa.sigla, numero), tappa)
            if (a == null) null.also { riga?.cancel() } else confermato(a, tappa, riga?.await())
        } catch (e: ErroreFonte) {
            (if (riga != null) riga.await() else rigaMonitor(tappa))?.let { InterpreteMonitor.andamento(it, tappa) } ?: throw e
        }
    }

    /** Il treno della [tappa] da seguire: proprio la corsa di quel giorno. Null se ViaggiaTreno conosce solo quella di un altro giorno. */
    @Throws(Exception::class)
    suspend fun daSeguire(tappa: Tappa): Andamento? = andamentoDellaTappa(tappa)?.takeIf { diQuestaCorsa(it, tappa) }

    /** Il treno parte così presto che il binario va guardato anche sul monitor della stazione. */
    fun daConfermare(tappa: Tappa): Boolean = InterpreteMonitor.traPoco(tappa.partenzaMs, adessoMs())

    /** Il treno della [tappa] sul monitor di RFI della stazione dove si sale; null se non c'è, o se non risponde in fretta. */
    suspend fun rigaMonitor(tappa: Tappa): RigaMonitor? {
        val numero = tappa.numero
        if (numero == null || tappa.sigla in Francia.SIGLE || tappa.sigla in SENZA_VIAGGIATRENO) return null
        return rigaMonitor(tappa.origine, numero, tappa.partenzaMs)
    }

    private suspend fun rigaMonitor(stazione: String, numero: Int, partenzaMs: Long): RigaMonitor? {
        val adesso = adessoMs()
        if (monitor == null || !InterpreteMonitor.sulMonitor(partenzaMs, adesso)) return null
        return try {
            withTimeoutOrNull(MONITOR_MS) { monitor.partenza(stazione, numero, partenzaMs, adesso) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** [a] con quello che la [riga] del monitor dice della partenza della [tappa]. */
    fun confermato(a: Andamento, tappa: Tappa, riga: RigaMonitor?): Andamento {
        if (riga == null || !diQuestaCorsa(a, tappa)) return a
        val posto = a.fermate.indices.filter { i -> a.fermate[i].partenzaProgrammataMs.let { it != null && abs(it - tappa.partenzaMs) <= TOLLERANZA_MS } }
            .maxByOrNull { LeFrecce.somiglianza(a.fermate[it].nome, tappa.origine) } ?: return a
        return InterpreteMonitor.conferma(a, posto, riga, adessoMs())
    }

    /** [a] con binario e ritardo della fermata [codice] (null: il capolinea) confermati dal monitor, se da lì si parte fra poco. */
    suspend fun confermato(a: Andamento, codice: String?): Andamento {
        val posto = if (codice == null) 0 else a.fermate.indexOfFirst { it.codice == codice }
        val f = a.fermate.getOrNull(posto) ?: return a
        val parte = f.partenzaProgrammataMs ?: return a
        if (f.partenzaRealeMs != null || !InterpreteMonitor.traPoco(parte, adessoMs()) || a.codiceOrigine == Francia.ORIGINE) return a
        return rigaMonitor(f.nome, a.numero, parte)?.let { InterpreteMonitor.conferma(a, posto, it, adessoMs()) } ?: a
    }

    /**
     * La corsa di quel treno partita il giorno di [giornoMs], anche se è già arrivata; null se quel giorno non c'era. Fra due con lo
     * stesso numero quella che passa da [stazione] alle [ora].
     */
    @Throws(Exception::class)
    suspend fun andamentoDelGiorno(sigla: String, numero: Int, giornoMs: Long, stazione: Stazione?, ora: String): Andamento? {
        val corse = if (sigla == Italo.SIGLA || sigla in Francia.SIGLE || sigla in SENZA_VIAGGIATRENO) emptyList() else cercaTreno(numero)
        val delGiorno = if (corse.isEmpty()) andamentiPerSigla(sigla, numero).filter { OraRoma.stessoGiorno(it.dataPartenzaMs, giornoMs) }
        else corse.filter { OraRoma.stessoGiorno(it.dataPartenzaMs, giornoMs) }.map { andamento(it.codiceOrigine, it.numero, it.dataPartenzaMs) }
        return scegliAlle(delGiorno, stazione, ora)
    }

    /** Il treno dopo un cambio: la corsa che parte da lì proprio a quell'ora di quel giorno; null se non si trova (si riprova). */
    @Throws(Exception::class)
    suspend fun andamentoDelTratto(p: TrattoSeguente): Andamento? =
        andamentiPerSigla(p.sigla.substringBeforeLast(' ', ""), p.numero).firstOrNull { a ->
            a.fermate.any { f ->
                val scarto = f.partenzaProgrammataMs?.let { abs(it - p.partenzaMs) } ?: Long.MAX_VALUE
                scarto <= TOLLERANZA_MS || f.codice == p.sali && scarto <= 4 * TOLLERANZA_MS
            }
        }

    /** Proprio la corsa [corsa] («origine/data», [chiaveCorsa]) di quel treno; senza, quello di oggi con quel numero. */
    @Throws(Exception::class)
    suspend fun andamentoDellaCorsa(numero: Int, corsa: String?): Andamento? {
        val origine = corsa?.substringBefore('/').orEmpty()
        val data = corsa?.substringAfter('/', "")?.toLongOrNull()
        return if (origine.isEmpty() || data == null || origine == Italo.ORIGINE || origine == Francia.ORIGINE) andamentoDiOggi(numero) else andamento(origine, numero, data)
    }

    /** Il treno di oggi con quel numero, il primo di [andamentiDiOggi]; null se nessuna fonte lo conosce. */
    @Throws(Exception::class)
    suspend fun andamentoDiOggi(numero: Int): Andamento? = andamentiDiOggi(numero).firstOrNull()

    /**
     * I treni con quel numero che valgono adesso: quello di ieri finché è in viaggio (un Intercity Notte alle 10 di mattina è
     * ancora lui), poi quelli di oggi: due imprese possono usare lo stesso numero, e sta a chi chiede scegliere ([scegli]).
     * Se oggi non c'è, il primo trovato. I treni che ViaggiaTreno non ha si chiedono a Italo e alle fonti francesi; anche il
     * Frecciarossa da Parigi finché è in Francia, dove per ViaggiaTreno non è ancora partito.
     */
    @Throws(Exception::class)
    suspend fun andamentiDiOggi(numero: Int): List<Andamento> = coroutineScope {
        val corse = cercaTreno(numero)
        if (corse.isEmpty()) {
            val diItalo = italo?.let { runCatching { it.andamento(numero) }.getOrElse { e -> if (e is CancellationException) throw e else null } }
            return@coroutineScope listOfNotNull(diItalo ?: francia?.andamento(numero))
        }
        val adesso = adessoMs()
        val ieri = OraRoma.mezzanotte(adesso) - 3_600_000L
        fun chiedi(c: CorsaTrovata) = async { runCatching { andamento(c.codiceOrigine, c.numero, c.dataPartenzaMs) } }
        suspend fun esiti(lista: List<Deferred<Result<Andamento>>>) = lista.awaitAll().onEach { r -> r.exceptionOrNull()?.let { if (it is CancellationException) throw it } }
        val prima = corse.filter { OraRoma.stessoGiorno(it.dataPartenzaMs, ieri) }.map { chiedi(it) }
        val corseDiOggi = corse.filter { OraRoma.stessoGiorno(it.dataPartenzaMs, adesso) }.map { chiedi(it) }
        val inViaggioDaIeri = esiti(prima).mapNotNull { it.getOrNull() }.filter { inViaggio(it, adesso) || inPartenza(it, adesso) }
        val esitiDiOggi = esiti(corseDiOggi)
        val diOggi = esitiDiOggi.mapNotNull { it.getOrNull() }.map { a ->
            a.takeUnless { it.nonPartito && numero in Francia.INTERNAZIONALI } ?: francia?.stato(numero, adesso)?.takeIf { it.vivo }?.andamento ?: a
        }
        (inViaggioDaIeri + diOggi).ifEmpty {
            esitiDiOggi.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
            corse.first().let { listOf(andamento(it.codiceOrigine, it.numero, it.dataPartenzaMs)) }
        }
    }

    /** Davvero ancora in viaggio: ViaggiaTreno a volte non segna l'arrivo, e il treno di ieri nasconderebbe quello di oggi. */
    private fun inViaggio(a: Andamento, adesso: Long): Boolean =
        !a.arrivato && !a.nonPartito && !a.soppresso && a.prossimaFermata != null &&
            a.fermate.lastOrNull()?.arrivoProgrammatoMs.let { it != null && it + a.ritardo * 60_000L > adesso - 15 * 60_000L }

    /** Doveva partire poco prima di mezzanotte ed è ancora fermo al capolinea. */
    private fun inPartenza(a: Andamento, adesso: Long): Boolean =
        a.nonPartito && !a.soppresso && a.fermate.firstOrNull()?.partenzaProgrammataMs.let { it != null && it + a.ritardo.coerceAtLeast(0) * 60_000L > adesso - 90 * 60_000L }

    /** Le schermate chiedono più cose insieme: la memoria si tocca una alla volta. */
    private val memoria = Mutex()

    /** Al massimo [INSIEME] richieste alla volta, anche con dieci soluzioni da controllare. */
    private val porta = Semaphore(INSIEME)

    private val posizioni = mutableMapOf<String, Posizione>()

    /**
     * Le coordinate di una stazione (servono per la stima dalla posizione); restano in memoria. Quelle che ViaggiaTreno non
     * conosce (Nizza, Ostia) vengono dall'orario sul telefono.
     */
    @Throws(Exception::class)
    suspend fun posizioneStazione(codice: String): Posizione? {
        if (!conosce(codice)) return withContext(Dispatchers.Default) {
            ProssimiTreni.calcolo?.orario?.let { o -> o.nodo(codice)?.let { Posizione(o.nodi[it].latitudine, o.nodi[it].longitudine) } }
        }
        memoria.withLock { posizioni[codice] }?.let { return it }
        val regione = scarica("regione/" + codificaPercorso(codice)).trim().toIntOrNull() ?: return null
        val p = InterpreteViaggiaTreno.posizione(scarica("dettaglioStazione/" + codificaPercorso(codice) + "/" + regione))
        if (p != null) memoria.withLock { posizioni[codice] = p }
        return p
    }

    private var elenco: List<Pair<Stazione, Posizione>>? = null

    /**
     * La stazione più vicina a una posizione, fra tutte quelle di ViaggiaTreno. L'elenco delle regioni
     * si scarica una volta e resta in memoria (se è arrivato tutto); la posizione non esce dal telefono.
     */
    @Throws(Exception::class)
    suspend fun stazionePiuVicina(tu: Posizione): Stazione? {
        val tutte = memoria.withLock { elenco } ?: run {
            val regioni = coroutineScope {
                (0..22).map { regione ->
                    async {
                        try {
                            InterpreteViaggiaTreno.elencoStazioni(scarica("elencoStazioni/$regione"))
                        } catch (e: ErroreFonte) {
                            null
                        }
                    }
                }.awaitAll()
            }
            val stazioni = regioni.filterNotNull().flatten().distinctBy { it.first.codice }
            // Con una regione mancante la «più vicina» potrebbe essere sbagliata: la prossima volta si riprova.
            if (stazioni.isNotEmpty() && regioni.none { it == null }) memoria.withLock { elenco = stazioni }
            stazioni
        }
        if (tutte.isEmpty()) throw ErroreFonte("ViaggiaTreno non ha dato l'elenco delle stazioni")
        return tutte.minByOrNull { Stima.distanzaKm(tu, it.second) }?.first
    }

    /**
     * ViaggiaTreno può rimandare chi chiede in HTTPS allo stesso indirizzo in HTTP (visto il 28 dicembre 2026), e il client da solo non ci
     * va. Ci si va solo se il rinvio arriva in HTTPS, cioè da ViaggiaTreno: chi blocca l'HTTPS su una rete Wi-Fi non basta a far parlare
     * l'app in chiaro. In chiaro non passa niente di personale: solo stazioni e numeri di treno.
     */
    private suspend fun scarica(percorso: String): String {
        val richiesta = percorso.substringBefore('/')
        val errore: Throwable = try {
            var (codice, testo) = chiedi(if (richiesta in inChiaro) IN_CHIARO else CIFRATO, percorso)
            if (codice == RIMANDATO) {
                inChiaro = inChiaro + richiesta
                chiedi(IN_CHIARO, percorso).let { codice = it.first; testo = it.second }
            }
            if (codice in 200..299 && !nonSonoDati(testo)) return testo.also { SaluteFonti.segna(SaluteFonti.VIAGGIATRENO, true) }
            ErroreFonte("ViaggiaTreno risponde $codice a $percorso")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            e
        }
        // La prossima volta si ricomincia dall'HTTPS.
        inChiaro = inChiaro - richiesta
        SaluteFonti.segna(SaluteFonti.VIAGGIATRENO, false)
        throw ErroreFonte("ViaggiaTreno non raggiungibile: ${errore.message}", errore)
    }

    /** Il codice della risposta e il testo; [RIMANDATO] se da [base] in HTTPS si è rimandati a ViaggiaTreno in HTTP. */
    private suspend fun chiedi(base: String, percorso: String): Pair<Int, String> = porta.withPermit {
        val risposta = client.get("$base/$percorso") {
            header("Accept", "application/json, text/plain, */*")
        }
        val codice = risposta.status.value
        if (base == CIFRATO && codice in 300..399 && risposta.headers["Location"].orEmpty().startsWith(SITO_IN_CHIARO)) RIMANDATO to ""
        else codice to risposta.bodyAsText()
    }

    private fun chiave(r: RigaTabellone) = "${r.codiceOrigine}/${r.numero}/${r.dataPartenzaMs}"

    companion object {
        private const val INSIEME = 8

        /** Il monitor conferma, non deve far aspettare. */
        private const val MONITOR_MS = 6_000L
        private const val SITO_IN_CHIARO = "http://www.viaggiatreno.it/"
        private const val CIFRATO = "https://www.viaggiatreno.it/infomobilita/resteasy/viaggiatreno"
        private const val IN_CHIARO = SITO_IN_CHIARO + "infomobilita/resteasy/viaggiatreno"
        private const val RIMANDATO = -1

        /** Il [codice] è di una stazione di ViaggiaTreno ("S08409"), non solo dell'orario sul telefono ("eav:12", "NC000969")? */
        fun conosce(codice: String): Boolean = codice.startsWith("S")

        /** Le sigle delle ferrovie regionali dell'orario sul telefono che ViaggiaTreno non segue. */
        val SENZA_VIAGGIATRENO = setOf("EAV", "FAL", "FDG", "FNB", "ARST", "TFT", "FTM", "FGC", "FUC", "COTRAL")

        private const val TOLLERANZA_MS = 5 * 60_000L

        /** Quale dei treni con lo stesso numero: vedi [andamentoDellaCorsa]. */
        fun chiaveCorsa(a: Andamento): String = "${a.codiceOrigine}/${a.dataPartenzaMs}"

        /** Fra i treni con lo stesso numero quello della [tappa]: prima la corsa di quel giorno, poi quella che ci somiglia ([corrisponde]). */
        fun scegli(andamenti: List<Andamento>, tappa: Tappa): Andamento? =
            andamenti.filter { corrisponde(it, tappa) }.let { validi -> validi.firstOrNull { diQuestaCorsa(it, tappa) } ?: validi.firstOrNull() }

        /**
         * Fra i treni con lo stesso numero quello che passa da [stazione] verso le [minuti] (dalla mezzanotte); null se nessuno passa
         * da quella città: è un altro treno con lo stesso numero (l'S 716 di Milano non è l'Intercity 716 di Bari).
         */
        fun scegli(andamenti: List<Andamento>, stazione: Stazione?, minuti: Int?): Andamento? {
            if (stazione == null) return andamenti.firstOrNull()
            fun ferma(a: Andamento) = a.fermate.filter { f -> stazione.codice.isNotEmpty() && f.codice == stazione.codice || LeFrecce.somiglianza(f.nome, stazione.nome) > 0.85 }
            val alloraGiusta = andamenti.firstOrNull { a -> ferma(a).any { f -> f.orarioProgrammatoMs?.let { minuti != null && vicini(minutoDelGiorno(it), minuti) } == true } }
            // Italo e i treni francesi sono già scelti dalla loro fonte, che scrive i nomi a modo suo.
            return alloraGiusta ?: andamenti.firstOrNull { ferma(it).isNotEmpty() } ?: andamenti.firstOrNull { a ->
                a.fermate.isEmpty() || a.codiceOrigine == Italo.ORIGINE || a.codiceOrigine == Francia.ORIGINE || a.fermate.any { stessaCitta(it.nome, stazione.nome) }
            }
        }

        /** Come [scegli] dalla stazione, con l'ora scritta («17:40»). */
        fun scegliAlle(andamenti: List<Andamento>, stazione: Stazione?, ora: String): Andamento? {
            val (h, m) = ora.split(':').map { it.toIntOrNull() }.let { it.getOrNull(0) to it.getOrNull(1) }
            return scegli(andamenti, stazione, if (h != null && m != null) h * 60 + m else null)
        }

        /**
         * Il treno [a] trovato per numero è quello della [tappa]? Una sua fermata ha l'orario programmato della partenza (o
         * dell'arrivo) della tappa, 5 minuti di tolleranza, ed è nella stessa città: l'ora sola non basta, perché un treno
         * suburbano con lo stesso numero ferma ogni tre minuti. Vale l'ora del giorno: il treno di oggi dice qualcosa anche di
         * un viaggio di domani (il binario); per i ritardi c'è [diQuestaCorsa].
         */
        fun corrisponde(a: Andamento, tappa: Tappa): Boolean {
            if (a.fermate.isEmpty()) return true
            // Italo e i treni francesi sono già scelti dalla loro fonte, che scrive i nomi a modo suo.
            val soloOra = a.codiceOrigine == Italo.ORIGINE || a.codiceOrigine == Francia.ORIGINE
            fun qui(f: Fermata, ms: Long?, tappaMs: Long, luogo: String) =
                ms != null && vicini(minutoDelGiorno(ms), minutoDelGiorno(tappaMs)) && (soloOra || stessaCitta(f.nome, luogo))
            return a.fermate.any { f ->
                qui(f, f.partenzaProgrammataMs, tappa.partenzaMs, tappa.origine) || qui(f, f.arrivoProgrammatoMs, tappa.arrivoMs, tappa.destinazione) ||
                    soloOra && (qui(f, f.partenzaProgrammataMs, tappa.arrivoMs, "") || qui(f, f.arrivoProgrammatoMs, tappa.partenzaMs, ""))
            }
        }

        /** [a] è proprio la corsa della [tappa], quel giorno: una sua fermata è a quell'ora di quel giorno. Così vale anche a cavallo della mezzanotte. */
        fun diQuestaCorsa(a: Andamento, tappa: Tappa): Boolean {
            val istanti = a.fermate.flatMap { listOfNotNull(it.partenzaProgrammataMs, it.arrivoProgrammatoMs) }
            if (istanti.isEmpty()) return OraRoma.stessoGiorno(if (a.dataPartenzaMs > 0L) a.dataPartenzaMs else adessoMs(), tappa.partenzaMs)
            return istanti.any { abs(it - tappa.partenzaMs) <= 2 * TOLLERANZA_MS || abs(it - tappa.arrivoMs) <= 2 * TOLLERANZA_MS }
        }

        /** Il treno [a] oggi non ferma dove la [tappa] comincia o finisce: per chi viaggia è come se fosse soppresso. */
        fun salta(a: Andamento, tappa: Tappa): Boolean = listOf(tappa.origine, tappa.destinazione).any { nome ->
            a.fermate.maxByOrNull { LeFrecce.somiglianza(it.nome, nome) }?.let { it.soppressa && LeFrecce.somiglianza(it.nome, nome) > 0.85 } == true
        }

        private fun vicini(a: Int, b: Int): Boolean = abs(a - b).let { minOf(it, 1440 - it) <= 5 }

        private fun stessaCitta(a: String, b: String): Boolean {
            if (LeFrecce.somiglianza(a, b) > 0.7) return true
            fun citta(n: String) = NomiStazioni.citta(NomiStazioni.bello(n))
            return LeFrecce.somiglianza(citta(a), citta(b)) > 0.85
        }

        private fun minutoDelGiorno(ms: Long): Int = OraRoma.daEpoch(ms).let { it.ora * 60 + it.minuto }

        /** Codifica tutto tranne lettere, cifre e - _ . ~ (come quote(safe="") di Python). */
        fun codificaPercorso(testo: String): String {
            val esadecimali = "0123456789ABCDEF"
            val sb = StringBuilder()
            for (b in testo.encodeToByteArray()) {
                val c = b.toInt() and 0xFF
                val libero = (c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                if (libero) {
                    sb.append(c.toChar())
                } else {
                    sb.append('%').append(esadecimali[c shr 4]).append(esadecimali[c and 0x0F])
                }
            }
            return sb.toString()
        }
    }
}
