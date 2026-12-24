package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Una riga del Monitor Arrivi e Partenze di RFI. [luogo]: destinazione o provenienza. */
data class RigaMonitor(
    val impresa: String,
    val categoria: String,
    val numero: Int,
    val luogo: String,
    val orario: String,
    val ritardo: Int?,
    val binario: String?,
    val inStazione: Boolean,
    val soppresso: Boolean,
    /** «FERMA A: MANTA (09:38) - VERZUOLO (09:42)». */
    val fermate: String?,
)

/**
 * Il Monitor Arrivi e Partenze di RFI (iechub.rfi.it): mostra tutti i treni delle stazioni RFI, anche quelli delle
 * imprese che ViaggiaTreno non ha, come Arenaways. Si legge come pagina web, come un browser.
 */
class MonitorRfi(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    private val mutex = Mutex()
    private var luoghi: Map<String, Int>? = null

    /** Il numero della stazione nel monitor, dal nome (l'elenco si scarica una volta). */
    @Throws(Exception::class)
    suspend fun luogo(nome: String): Int? {
        val elenco = mutex.withLock {
            luoghi ?: InterpreteMonitor.luoghi(scarica("$BASE/Home")).also { if (it.isNotEmpty()) luoghi = it }
        }
        return elenco[InterpreteAccessibilita.chiave(nome)]
    }

    @Throws(Exception::class)
    suspend fun righe(tipo: TipoTabellone, nomeStazione: String): List<RigaMonitor> {
        return righe(tipo, luogo(nomeStazione) ?: return emptyList())
    }

    /** Come [righe] per nome, con il numero della stazione nel monitor: senza scaricare l'elenco (115 KB). */
    @Throws(Exception::class)
    suspend fun righe(tipo: TipoTabellone, luogo: Int): List<RigaMonitor> {
        val arrivi = if (tipo == TipoTabellone.ARRIVI) "True" else "False"
        return InterpreteMonitor.righe(scarica("$BASE/Monitor?placeId=$luogo&arrivals=$arrivi"))
    }

    private suspend fun scarica(url: String): String {
        try {
            val risposta = client.get(url)
            if (risposta.status.value !in 200..299) throw ErroreFonte("Monitor RFI risponde ${risposta.status.value}")
            return risposta.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            throw e
        } catch (e: Throwable) {
            throw ErroreFonte("Monitor RFI non raggiungibile: ${e.message}", e)
        }
    }

    companion object {
        private const val BASE = "https://iechub.rfi.it/ArriviPartenze/ArrivalsDepartures"

        /** [RigaTabellone.codiceOrigine] delle righe che vengono dal monitor: non si aprono con ViaggiaTreno. */
        const val ORIGINE = "MONITOR-RFI"
    }
}

object InterpreteMonitor {
    private val OPZIONE = Regex("""<option[^>]*value="(\d+)"[^>]*>([^<]+)</option>""")
    private val RIGA = Regex("""<tr[^>]*name="treno"[^>]*>([\s\S]*?)</tr>""")
    private val IMPRESA = Regex("""<img[^>]*alt="([^"]+)"[^>]*class="logoCliente"""")
    private val CATEGORIA = Regex("""alt="Categoria ([^"]+)"""")

    private fun cella(riga: String, id: String): String? =
        Regex("""<td[^>]*id="$id"[^>]*>([\s\S]*?)</td>""").find(riga)?.groupValues?.get(1)

    private fun testo(html: String?): String =
        html.orEmpty().replace(Regex("<[^>]+>"), " ").replace("&#39;", "'").replace("&amp;", "&")
            .replace(Regex("\\s+"), " ").trim()

    fun luoghi(html: String): Map<String, Int> = OPZIONE.findAll(html).associate { m ->
        InterpreteAccessibilita.chiave(testo(m.groupValues[2])) to m.groupValues[1].toInt()
    }

    fun righe(html: String): List<RigaMonitor> = RIGA.findAll(html).mapNotNull { m ->
        val r = m.groupValues[1]
        val numero = testo(cella(r, "RTreno")).toIntOrNull() ?: return@mapNotNull null
        val orario = testo(cella(r, "ROrario")).takeIf { Regex("""\d{1,2}:\d{2}""").matches(it) } ?: return@mapNotNull null
        val cellaRitardo = cella(r, "RRitardo")
        val ritardoTesto = testo(cellaRitardo)
        val aria = Regex("""<td[^>]*id="RRitardo"[^>]*aria-label=(?:&quot;|")([^&"]*)""").find(r)?.groupValues?.get(1).orEmpty()
        val soppresso = listOf(ritardoTesto, aria).any { t -> t.uppercase().let { "SOPPR" in it || "CANCELL" in it } }
        val ritardo = Regex("""\d+""").find(ritardoTesto)?.value?.toIntOrNull()
            ?: Regex("""\d+""").find(aria)?.value?.toIntOrNull()
        val lampeggio = Regex("""<td[^>]*id="RExLampeggio"[^>]*aria-label=(?:&quot;|")([^&"]*)""").find(r)?.groupValues?.get(1).orEmpty()
        RigaMonitor(
            impresa = IMPRESA.find(r)?.groupValues?.get(1)?.trim().orEmpty(),
            categoria = CATEGORIA.find(r)?.groupValues?.get(1)?.trim().orEmpty(),
            numero = numero,
            luogo = testo(cella(r, "RStazione")),
            orario = orario,
            ritardo = ritardo,
            binario = testo(cella(r, "RBinario")).ifEmpty { null },
            inStazione = lampeggio.equals("Si", ignoreCase = true) || lampeggio.equals("Sì", ignoreCase = true),
            soppresso = soppresso,
            fermate = Regex("""class="testoinfoaggiuntive"[^>]*>([\s\S]*?)</div>""").find(r)?.groupValues?.get(1)
                ?.let(::testo)?.ifEmpty { null },
        )
    }.toList()

    /**
     * Le imprese e i marchi che ViaggiaTreno (o il collegamento con Italo) ha già: dal monitor non servono. Il monitor
     * scrive come impresa anche i marchi di Trenitalia (Frecciarossa, Intercity, Leonardo Express…).
     */
    private val GIA_COPERTE = listOf("TRENITALIA", "TRENORD", "TPER", "ITALO", "NTV", "FRECCIA", "INTERCITY", "LEONARDO", "EUROCITY")

    fun daAggiungere(r: RigaMonitor): Boolean {
        val impresa = r.impresa.uppercase()
        return impresa.isNotBlank() && GIA_COPERTE.none { it in impresa }
    }

    /** La riga del tabellone di Mio Treno; l'orario è quello più vicino ad adesso: a mezzanotte può essere di ieri o di domani. */
    fun riga(r: RigaMonitor, adessoMs: Long): RigaTabellone {
        val d = OraRoma.daEpoch(adessoMs)
        val (ore, minuti) = r.orario.split(':').map { it.toInt() }
        val diOggi = OraRoma.aEpoch(d.anno, d.mese, d.giorno, ore, minuti)
        val orarioMs = InterpreteItalo.vicinoAdAdesso(diOggi, adessoMs) ?: diOggi
        val giorno = OraRoma.daEpoch(orarioMs)
        return RigaTabellone(
            numero = r.numero,
            categoria = r.categoria,
            sigla = "${r.categoria} ${r.numero}".trim(),
            luogo = r.luogo,
            orarioMs = orarioMs,
            orario = "$ore:${minuti.toString().padStart(2, '0')}",
            ritardo = r.ritardo ?: 0,
            binarioProgrammato = r.binario,
            binarioEffettivo = null,
            soppresso = r.soppresso,
            inStazione = r.inStazione,
            codiceOrigine = MonitorRfi.ORIGINE,
            dataPartenzaMs = OraRoma.aEpoch(giorno.anno, giorno.mese, giorno.giorno, 0, 0),
            impresa = r.impresa,
            fermate = r.fermate,
        )
    }
}

/**
 * Il tabellone di ViaggiaTreno (con Italo) più i treni delle altre imprese presi dal monitor di RFI. Se ViaggiaTreno non
 * risponde bastano quelli del monitor, che ha tutti i treni della stazione.
 */
object TabelloneCompleto {
    @Throws(Exception::class)
    suspend fun carica(
        viaggiaTreno: ViaggiaTreno,
        monitor: MonitorRfi,
        tipo: TipoTabellone,
        stazione: Stazione,
        adessoMs: Long,
    ): List<RigaTabellone> = coroutineScope {
        val dalMonitor = async {
            withTimeoutOrNull(8_000) { runCatching { monitor.righe(tipo, stazione.nome) }.getOrNull() }.orEmpty()
        }
        fun utili(righe: List<RigaMonitor>) = righe.map { InterpreteMonitor.riga(it, adessoMs) }
            .filter { it.orarioMs <= adessoMs + 4 * 3_600_000L && it.orarioMs + it.ritardo * 60_000L >= adessoMs - 60_000L }
        val righe = try {
            viaggiaTreno.tabelloneConRitardatari(tipo, stazione.codice)
        } catch (e: ErroreFonte) {
            return@coroutineScope utili(dalMonitor.await()).sortedBy { it.orarioMs }.ifEmpty { throw e }
        }
        val numeri = righe.map { it.numero }.toSet()
        val altre = utili(dalMonitor.await().filter { InterpreteMonitor.daAggiungere(it) && it.numero !in numeri })
        (righe + altre).sortedBy { it.orarioMs }
    }
}
