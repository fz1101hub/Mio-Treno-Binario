package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Binari
import it.miotreno.core.modello.Fermata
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
import kotlin.math.abs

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

    /** I nomi come li scrive il monitor, per riconoscere le abbreviazioni. */
    private var nomi: Map<String, Int> = emptyMap()

    /** Il numero della stazione nel monitor, dal nome (l'elenco si scarica una volta). */
    @Throws(Exception::class)
    suspend fun luogo(nome: String): Int? {
        val elenco = mutex.withLock {
            luoghi ?: scarica("$BASE/Home").let { pagina ->
                nomi = InterpreteMonitor.nomi(pagina)
                InterpreteMonitor.luoghi(pagina).also { if (it.isNotEmpty()) luoghi = it }
            }
        }
        return elenco[InterpreteAccessibilita.chiave(nome)] ?: InterpreteMonitor.abbreviato(nome, nomi)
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

    private val memoria = Mutex()
    private val recenti = mutableMapOf<String, Pair<Long, List<RigaMonitor>>>()
    private val stazioni = mutableMapOf<String, Mutex>()

    /**
     * Il treno [numero] delle [partenzaMs] sul monitor delle partenze di [stazione]; null se non c'è (il monitor mostra solo i prossimi).
     * Una pagina pesa anche 300 KB: vale un minuto, per tutti i treni che partono da lì.
     */
    @Throws(Exception::class)
    suspend fun partenza(stazione: String, numero: Int, partenzaMs: Long, adessoMs: Long): RigaMonitor? {
        val serratura = memoria.withLock { stazioni.getOrPut(stazione) { Mutex() } }
        val righe = serratura.withLock {
            memoria.withLock { recenti[stazione] }?.takeIf { adessoMs - it.first in 0..FRESCO_MS }?.second ?: righe(TipoTabellone.PARTENZE, stazione).also {
                memoria.withLock { recenti[stazione] = adessoMs to it }
                // Una pagina senza treni può essere una pagina cambiata: non è una conferma.
                if (it.isNotEmpty()) SaluteFonti.segna(SaluteFonti.MONITOR, true)
            }
        }
        return righe.firstOrNull { it.numero == numero && InterpreteMonitor.stessaOra(it.orario, partenzaMs) }
    }

    private suspend fun scarica(url: String): String {
        try {
            val risposta = client.get(url)
            if (risposta.status.value !in 200..299) throw ErroreFonte("Monitor RFI risponde ${risposta.status.value}")
            return risposta.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            SaluteFonti.segna(SaluteFonti.MONITOR, false)
            throw e
        } catch (e: Throwable) {
            SaluteFonti.segna(SaluteFonti.MONITOR, false)
            throw ErroreFonte("Monitor RFI non raggiungibile: ${e.message}", e)
        }
    }

    companion object {
        private const val FRESCO_MS = 60_000L
        private const val BASE = "https://iechub.rfi.it/ArriviPartenze/ArrivalsDepartures"

        /** Lo stesso per tutta l'app (o tutto il widget): elenco e pagine si scaricano una volta sola. */
        val condiviso: MonitorRfi by lazy { MonitorRfi() }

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

    fun nomi(html: String): Map<String, Int> = OPZIONE.findAll(html).associate { m -> testo(m.groupValues[2]).uppercase() to m.groupValues[1].toInt() }

    /** «Firenze S. M. Novella» è «FIRENZE SANTA MARIA NOVELLA»: parola per parola, uguale o abbreviata. Solo se ce n'è una sola così. */
    fun abbreviato(nome: String, nomi: Map<String, Int>): Int? {
        fun parole(n: String) = n.uppercase().split(' ', '.', '-', '\'').filter { it.isNotEmpty() }
        val mie = parole(nome)
        return nomi.filterKeys { n ->
            val sue = parole(n)
            sue.size == mie.size && sue.zip(mie).all { (a, b) -> a == b || minOf(a.length, b.length) <= 2 && (a.startsWith(b) || b.startsWith(a)) }
        }.values.singleOrNull()
    }

    /** Da quando il binario sul monitor è quello che vale, e si va a guardare. */
    private const val CONFERMA_MS = 30 * 60_000L

    /** Una partenza così vicina (o già in ritardo) da doverla confermare sul monitor della stazione. */
    fun traPoco(partenzaMs: Long, adessoMs: Long): Boolean = partenzaMs in adessoMs - 90 * 60_000L..adessoMs + CONFERMA_MS

    /** Una partenza che il monitor può avere. */
    fun sulMonitor(partenzaMs: Long, adessoMs: Long): Boolean = partenzaMs in adessoMs - 2 * 3_600_000L..adessoMs + 90 * 60_000L

    /** Il binario previsto e quello effettivo, dopo aver guardato il monitor. */
    private fun binari(previsto: String?, effettivo: String?, r: RigaMonitor, vicino: Boolean): Pair<String?, String?> {
        val mostrato = r.binario?.replace('-', ' ') ?: return previsto to effettivo
        val noto = effettivo ?: previsto
        return when {
            noto != null && !Binari.stesso(noto, mostrato) -> (if (previsto != null && Binari.stesso(previsto, mostrato)) mostrato else previsto) to mostrato
            !vicino -> previsto to effettivo
            else -> (noto?.let { Binari.completo(it, mostrato) } ?: mostrato).let { it to it }
        }
    }

    /**
     * ViaggiaTreno prima della partenza dice zero anche quando non lo sa, e a volte tarda: vale il monitor se il ritardo di ViaggiaTreno
     * non si sa ([noto]), o se con quello il treno sarebbe già partito. I monitor vanno di 5 in 5 minuti: negli altri casi è più preciso lui.
     */
    private fun ritardo(diViaggiaTreno: Int, noto: Boolean, partenzaMs: Long, r: RigaMonitor, adessoMs: Long): Int {
        val mostrato = r.ritardo ?: return diViaggiaTreno
        return if (mostrato > diViaggiaTreno && (!noto || partenzaMs + diViaggiaTreno * 60_000L < adessoMs - 60_000L)) mostrato else diViaggiaTreno
    }

    /** L'andamento [a] con quello che il monitor mostra alla fermata [posto], da dove il treno non è ancora partito. */
    fun conferma(a: Andamento, posto: Int, r: RigaMonitor, adessoMs: Long): Andamento {
        val f = a.fermate.getOrNull(posto) ?: return a
        val parte = f.partenzaProgrammataMs ?: return a
        if (f.partenzaRealeMs != null || a.fermate.indexOfLast { it.passata } > posto) return a
        val (previsto, effettivo) = binari(f.binarioProgrammato, f.binarioEffettivo, r, vicino = parte <= adessoMs + CONFERMA_MS)
        val fermata = f.copy(binarioProgrammato = previsto, binarioEffettivo = effettivo, soppressa = f.soppressa || r.soppresso)
        return a.copy(ritardo = ritardo(a.ritardo, a.ritardoNoto, parte, r, adessoMs), fermate = a.fermate.toMutableList().also { it[posto] = fermata })
    }

    /** La riga [t] del tabellone con quello che mostra il monitor della stazione. */
    fun conferma(t: RigaTabellone, r: RigaMonitor, adessoMs: Long): RigaTabellone {
        val (previsto, effettivo) = binari(t.binarioProgrammato, t.binarioEffettivo, r, vicino = t.previstoMs <= adessoMs + CONFERMA_MS)
        return t.copy(
            binarioProgrammato = previsto, binarioEffettivo = effettivo, soppresso = t.soppresso || r.soppresso, inStazione = t.inStazione || r.inStazione,
            ritardo = ritardo(t.ritardo, t.ritardo != 0, t.orarioMs, r, adessoMs),
        )
    }

    /** L'ora scritta sul monitor («9:33») è quella di [ms], con 5 minuti di tolleranza. */
    fun stessaOra(orario: String, ms: Long): Boolean {
        val (ore, minuti) = orario.split(':').map { it.toInt() }
        val d = OraRoma.daEpoch(ms)
        return abs(ore * 60 + minuti - d.ora * 60 - d.minuto).let { minOf(it, 1440 - it) <= 5 }
    }

    /**
     * Quello che il monitor sa del treno della [tappa], dove si sale. Prima della partenza «nessun ritardo» può anche voler dire che non si
     * sa ancora: il treno risulta non partito, e l'app non promette che è puntuale.
     */
    fun andamento(r: RigaMonitor, tappa: Tappa): Andamento {
        val ritardo = r.ritardo ?: 0
        fun fermata(nome: String, tipo: String, arriva: Long?, parte: Long?, binario: String?) = Fermata(
            codice = "", nome = nome, tipo = tipo, arrivoProgrammatoMs = arriva, partenzaProgrammataMs = parte, arrivoRealeMs = null, partenzaRealeMs = null,
            ritardo = ritardo, binarioProgrammato = binario, binarioEffettivo = binario?.takeIf { r.inStazione }, soppressa = r.soppresso,
        )
        return Andamento(
            numero = r.numero, categoria = tappa.sigla, origine = tappa.origine, destinazione = r.luogo, ritardo = ritardo, soppresso = r.soppresso,
            variato = false, arrivato = false, nonPartito = ritardo == 0 && !r.inStazione && !r.soppresso, ultimoRilevamentoLuogo = null, ultimoRilevamentoMs = null,
            fermate = listOf(fermata(tappa.origine, "P", null, tappa.partenzaMs, r.binario), fermata(tappa.destinazione, "A", tappa.arrivoMs, null, null).copy(soppressa = false)),
            dataPartenzaMs = OraRoma.mezzanotte(tappa.partenzaMs),
        )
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
 * Il tabellone di ViaggiaTreno (con Italo), con i binari come sono sul monitor di RFI, più i treni delle altre imprese presi da lì. Se ViaggiaTreno non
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
        val sulMonitor = dalMonitor.await()
        val altre = utili(sulMonitor.filter { InterpreteMonitor.daAggiungere(it) && it.numero !in numeri })
        val confermate = righe.map { t ->
            sulMonitor.firstOrNull { it.numero == t.numero && InterpreteMonitor.stessaOra(it.orario, t.orarioMs) }?.let { InterpreteMonitor.conferma(t, it, adessoMs) } ?: t
        }
        (confermate + altre).sortedBy { it.orarioMs }
    }
}
