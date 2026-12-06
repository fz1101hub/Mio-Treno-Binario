package it.miotreno.core.fonti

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** La fonte non ha risposto o ha risposto male. Il messaggio è per i log, non per l'utente. */
class ErroreFonte(messaggio: String, causa: Throwable? = null) : Exception(messaggio, causa)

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
 * Prova in HTTPS e, se non va, in HTTP (alcuni percorsi storici rispondono solo così).
 */
class ViaggiaTreno(
    private val client: HttpClient,
    /** Se c'è, i tabelloni includono anche i treni Italo e le corse Italo si possono aprire. */
    private val italo: Italo?,
) {
    constructor(client: HttpClient) : this(client, null)

    /** Con Italo; per Swift, che non vede i valori predefiniti dei parametri. */
    constructor() : this(creaClientHttp(), Italo())

    private val basi = listOf(
        "https://www.viaggiatreno.it/infomobilita/resteasy/viaggiatreno",
        "http://www.viaggiatreno.it/infomobilita/resteasy/viaggiatreno",
    )

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun cercaStazioni(testo: String): List<Stazione> {
        val pulito = testo.trim()
        if (pulito.length < 2) return emptyList()
        return InterpreteViaggiaTreno.stazioni(scarica("autocompletaStazione/" + codificaPercorso(pulito)))
    }

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun tabellone(tipo: TipoTabellone, codiceStazione: String, quandoMs: Long): List<RigaTabellone> {
        val percorso = if (tipo == TipoTabellone.PARTENZE) "partenze" else "arrivi"
        val alMinuto = quandoMs - quandoMs % 60_000L
        val testo = scarica("$percorso/$codiceStazione/" + codificaPercorso(OraRoma.perViaggiaTreno(alMinuto)))
        return InterpreteViaggiaTreno.tabellone(testo, tipo)
    }

    /**
     * Il tabellone di adesso più i treni di due ore fa ancora da partire o arrivare: ViaggiaTreno parte
     * dall'ora chiesta e non elencherebbe un treno delle 18 che alle 18:20 ha ancora 40 minuti di ritardo.
     */
    @Throws(ErroreFonte::class, CancellationException::class)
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

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun cercaTreno(numero: Int): List<CorsaTrovata> =
        InterpreteViaggiaTreno.corseTrovate(scarica("cercaNumeroTrenoTrenoAutocomplete/$numero"))

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun andamento(codiceOrigine: String, numero: Int, dataPartenzaMs: Long): Andamento {
        if (codiceOrigine == Italo.ORIGINE) {
            return italo?.andamento(numero) ?: throw ErroreFonte("Italo non conosce il treno $numero")
        }
        val testo = scarica("andamentoTreno/$codiceOrigine/$numero/$dataPartenzaMs")
        val a = InterpreteViaggiaTreno.andamento(testo) ?: throw ErroreFonte("andamento vuoto per $numero")
        return if (a.codiceOrigine.isEmpty() || a.dataPartenzaMs == 0L) {
            a.copy(codiceOrigine = codiceOrigine, dataPartenzaMs = dataPartenzaMs)
        } else {
            a
        }
    }

    /** Il treno di oggi con quel numero; se non c'è oggi, il primo trovato. */
    @Throws(ErroreFonte::class, CancellationException::class)
    /**
     * L'andamento di oggi del treno di numero [numero] e sigla [sigla]: i treni Italo (sigla [Italo.SIGLA], dall'orario
     * sul telefono) si chiedono a Italo; quelli delle ferrovie che ViaggiaTreno non segue ([SENZA_VIAGGIATRENO]) non si
     * chiedono, perché lo stesso numero sarebbe un altro treno; gli altri come [andamentoDiOggi].
     */
    suspend fun andamentoPerSigla(sigla: String, numero: Int): Andamento? = when {
        sigla == Italo.SIGLA -> italo?.andamento(numero)
        sigla in SENZA_VIAGGIATRENO -> null
        else -> andamentoDiOggi(numero)
    }

    /** L'andamento del treno di [tappa], solo se è proprio quel treno ([corrisponde]). */
    suspend fun andamentoDellaTappa(tappa: Tappa): Andamento? {
        val numero = tappa.numero ?: return null
        return andamentoPerSigla(tappa.sigla, numero)?.takeIf { corrisponde(it, tappa) }
    }

    suspend fun andamentoDiOggi(numero: Int): Andamento? {
        val corse = cercaTreno(numero)
        if (corse.isEmpty()) return italo?.let { runCatching { it.andamento(numero) }.getOrNull() }
        val adesso = adessoMs()
        val scelta = corse.firstOrNull { OraRoma.stessoGiorno(it.dataPartenzaMs, adesso) } ?: corse.first()
        return andamento(scelta.codiceOrigine, scelta.numero, scelta.dataPartenzaMs)
    }

    private val posizioni = mutableMapOf<String, Posizione>()

    /** Le coordinate di una stazione (servono per la stima dalla posizione); restano in memoria. */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun posizioneStazione(codice: String): Posizione? {
        posizioni[codice]?.let { return it }
        val regione = scarica("regione/" + codificaPercorso(codice)).trim().toIntOrNull() ?: return null
        val p = InterpreteViaggiaTreno.posizione(scarica("dettaglioStazione/" + codificaPercorso(codice) + "/" + regione))
        if (p != null) posizioni[codice] = p
        return p
    }

    private var elenco: List<Pair<Stazione, Posizione>>? = null

    /**
     * La stazione più vicina a una posizione, fra tutte quelle di ViaggiaTreno. L'elenco delle regioni
     * si scarica una volta e resta in memoria; la posizione non esce dal telefono.
     */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun stazionePiuVicina(tu: Posizione): Stazione? {
        val tutte = elenco ?: coroutineScope {
            (0..22).map { regione ->
                async {
                    try {
                        InterpreteViaggiaTreno.elencoStazioni(scarica("elencoStazioni/$regione"))
                    } catch (e: ErroreFonte) {
                        emptyList()
                    }
                }
            }.awaitAll().flatten().distinctBy { it.first.codice }
        }.also { if (it.isNotEmpty()) elenco = it }
        if (tutte.isEmpty()) throw ErroreFonte("ViaggiaTreno non ha dato l'elenco delle stazioni")
        return tutte.minByOrNull { Stima.distanzaKm(tu, it.second) }?.first
    }

    private suspend fun scarica(percorso: String): String {
        var ultimo: Throwable? = null
        for (base in basi) {
            try {
                val risposta = client.get("$base/$percorso") {
                    header("Accept", "application/json, text/plain, */*")
                }
                val codice = risposta.status.value
                if (codice in 200..299) return risposta.bodyAsText()
                ultimo = ErroreFonte("ViaggiaTreno risponde $codice a $percorso")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                ultimo = e
            }
        }
        throw ErroreFonte("ViaggiaTreno non raggiungibile: ${ultimo?.message}", ultimo)
    }

    private fun chiave(r: RigaTabellone) = "${r.codiceOrigine}/${r.numero}/${r.dataPartenzaMs}"

    companion object {
        /** Le sigle delle ferrovie regionali dell'orario sul telefono che ViaggiaTreno non segue. */
        val SENZA_VIAGGIATRENO = setOf("EAV", "FAL", "FDG", "FNB", "ARST", "TFT", "FTM", "FGC", "FUC")

        /**
         * Il treno [a] trovato per numero è quello della [tappa]? Una sua fermata ha l'orario programmato della
         * partenza o dell'arrivo della tappa (5 minuti di tolleranza, come ora del giorno: il treno di oggi vale anche
         * per un viaggio di domani). Così un numero uguale di un'altra impresa non dà ritardi sbagliati.
         */
        fun corrisponde(a: Andamento, tappa: Tappa): Boolean {
            if (a.fermate.isEmpty()) return true
            val voluti = listOf(tappa.partenzaMs, tappa.arrivoMs).map(::minutoDelGiorno)
            return a.fermate.any { f ->
                listOfNotNull(f.partenzaProgrammataMs, f.arrivoProgrammatoMs).any { ms ->
                    val m = minutoDelGiorno(ms)
                    voluti.any { v -> val d = kotlin.math.abs(m - v); minOf(d, 1440 - d) <= 5 }
                }
            }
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
