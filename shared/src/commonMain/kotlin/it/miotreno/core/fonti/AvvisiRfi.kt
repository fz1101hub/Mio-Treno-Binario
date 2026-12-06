package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.riepilogo.TestoNotifica
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

/** Un avviso ai viaggiatori di RFI: lavori, bus sostitutivi, modifiche alla circolazione. */
data class AvvisoRfi(
    /** "LINEA ROMA – AVEZZANO", già ripulito. */
    val titolo: String,
    val link: String,
    /** Data dell'avviso (di solito l'entrata in vigore). */
    val dataMs: Long,
    val regione: String,
    /** Il testo dell'avviso, se il feed lo dà (gli aggiornamenti sì, gli avvisi programmati di solito no). */
    val testo: String = "",
) {
    /** "Linea Roma – Avezzano". */
    val titoloBello: String get() = NomiStazioni.bello(titolo)

    /** "23/11/2026". */
    val data: String get() = OraRoma.data(dataMs)
}

/**
 * Avvisi ai viaggiatori di RFI dal feed RSS nazionale (rfi.it › Infomobilità). La richiesta parte dal
 * dispositivo, come da un lettore di feed.
 */
class AvvisiRfi(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun avvisi(): List<AvvisoRfi> = scarica(FEED)

    /** Gli aggiornamenti in tempo reale (guasti, rallentamenti, circolazione ripresa). */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun aggiornamenti(): List<AvvisoRfi> = scarica(FEED_AGGIORNAMENTI)

    private suspend fun scarica(feed: String): List<AvvisoRfi> {
        val testo = try {
            val risposta = client.get(feed)
            if (risposta.status.value !in 200..299) throw ErroreFonte("RFI risponde ${risposta.status.value}")
            risposta.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            throw e
        } catch (e: Throwable) {
            throw ErroreFonte("RFI non raggiungibile: ${e.message}", e)
        }
        return InterpreteRfi.avvisi(testo)
    }

    companion object {
        const val FEED = "https://www.rfi.it/content/rfi/it/news-e-media/infomobilita.rss.notices.xml"
        const val FEED_AGGIORNAMENTI = "https://www.rfi.it/content/rfi/it/news-e-media/infomobilita.rss.updates.xml"
    }
}

object InterpreteRfi {
    private val ITEM = Regex("<item>([\\s\\S]*?)</item>")
    private val MESI = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun avvisi(xml: String): List<AvvisoRfi> = ITEM.findAll(xml).mapNotNull { m ->
        val item = m.groupValues[1]
        val titolo = pulisci(campo(item, "title") ?: return@mapNotNull null)
        val link = campo(item, "link")?.trim().orEmpty()
        if (titolo.isEmpty() || !link.startsWith("https://")) return@mapNotNull null
        AvvisoRfi(
            titolo = titolo,
            link = link,
            dataMs = campo(item, "pubDate")?.let { data(it) } ?: 0L,
            regione = campo(item, "rfi:region")?.trim().orEmpty(),
            testo = campo(item, "description")?.let { InterpreteScioperi.testo(it) }.orEmpty(),
        )
    }.toList()

    private fun campo(item: String, nome: String): String? {
        val r = Regex("<$nome>([\\s\\S]*?)</$nome>")
        val valore = r.find(item)?.groupValues?.get(1) ?: return null
        return valore.removePrefix("<![CDATA[").removeSuffix("]]>")
    }

    /** Spazi doppi, entità XML. */
    private fun pulisci(testo: String): String = testo
        .replace("&amp;", "&").replace("&apos;", "'").replace("&#39;", "'").replace("&quot;", "\"")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("\\s+"), " ").trim()

    /** "Mon, 23 Nov 2026 00:01:00 +0100" → istante UTC. */
    fun data(testo: String): Long? {
        val p = Regex("(\\d{1,2}) (\\w{3}) (\\d{4}) (\\d{2}):(\\d{2}):\\d{2} ([+-])(\\d{2})(\\d{2})").find(testo) ?: return null
        val (g, mese, anno, ora, minuto, segno, oh, om) = p.destructured
        val m = MESI.indexOf(mese) + 1
        if (m == 0) return null
        val locale = OraRoma.giorniDaData(anno.toInt(), m, g.toInt()) * 86_400_000L +
            ora.toInt() * 3_600_000L + minuto.toInt() * 60_000L
        val scarto = (oh.toInt() * 60 + om.toInt()) * 60_000L * (if (segno == "+") 1 else -1)
        return locale - scarto
    }
}

/**
 * Funzione «Lavori e bus sostitutivi»: gli avvisi RFI che nominano le stazioni delle tratte salvate
 * (o le loro città), dagli ultimi 30 giorni in poi.
 */
object Lavori {
    const val GIORNI = 30
    private val GENERICHE = setOf(
        "STAZIONE", "CENTRALE", "C.LE", "PORTA", "NUOVA", "SAN", "SANTA", "SANTO", "MARIA", "NOVELLA",
        "SMISTAMENTO", "AEROPORTO", "SCALO", "BORGO", "MARINA", "BIVIO", "PIAZZA", "VIA", "DEL", "DELLA", "DI",
    )

    /** Le parole che identificano le stazioni delle tratte: "ROMA", "OSTIENSE", "TIBURTINA"… */
    fun parole(tratte: List<Tratta>): Set<String> = tratte.flatMap { listOf(it.da.nome, it.a.nome) }
        .flatMap { nome -> nome.uppercase().split(Regex("[^A-ZÀ-Ü']+")) }
        .filter { it.length >= 4 && it !in GENERICHE }
        .toSet()

    /** Gli avvisi non ancora visti (per link). */
    fun nuovi(avvisi: List<AvvisoRfi>, visti: Set<String>): List<AvvisoRfi> = avvisi.filter { it.link !in visti }

    /** La notifica per gli avvisi nuovi: "Linea Roma – Avezzano, dal 26/11/2026" e così via. */
    fun notifica(nuovi: List<AvvisoRfi>): TestoNotifica = TestoNotifica(
        if (nuovi.size == 1) Testi.t(Chiave.LAVORI_NOTIFICA_UNO) else Testi.t(Chiave.LAVORI_NOTIFICA, nuovi.size.toString()),
        nuovi.take(3).joinToString("\n") { "${it.titoloBello} · ${Testi.t(Chiave.LAVORI_DAL, it.data)}" },
    )

    /** Gli avvisi che nominano le stazioni salvate (per «Nelle tue stazioni»). */
    fun perStazioni(avvisi: List<AvvisoRfi>, stazioni: List<Stazione>, adessoMs: Long): List<AvvisoRfi> =
        perTratte(avvisi, stazioni.map { Tratta(it.codice, it, it) }, adessoMs)

    /** Un avviso della schermata «Lavori sulle tue tratte»: [tocca] se nomina le stazioni delle tratte. */
    data class Voce(val avviso: AvvisoRfi, val tocca: Boolean, val stazioni: List<String> = emptyList())

    /**
     * La schermata (tavola M3-Lavori): gli avvisi delle regioni delle tue tratte (quelle degli avvisi che nominano
     * le tue stazioni), prima quelli che le nominano, poi gli altri; dagli ultimi [GIORNI] giorni in poi.
     */
    fun regionali(avvisi: List<AvvisoRfi>, tratte: List<Tratta>, adessoMs: Long): Pair<List<String>, List<Voce>> {
        val tuoi = primi(avvisi, tratte, adessoMs, 50)
        val regioni = tuoi.map { it.regione }.filter { it.isNotBlank() }.distinct()
        val limite = adessoMs - GIORNI * 86_400_000L
        val altri = avvisi.filter { it.dataMs >= limite && it.regione in regioni && it !in tuoi }.sortedBy { it.dataMs }
        val stazioni = tratte.flatMap { listOf(it.da, it.a) }.distinctBy { it.codice }
        fun nominate(a: AvvisoRfi): List<String> {
            val parole = (a.titolo + " " + a.testo).uppercase().split(Regex("[^A-ZÀ-Ü']+")).toSet()
            return stazioni.filter { s -> parole(listOf(Tratta(s.codice, s, s))).any { it in parole } }.map { it.nomeBello }
        }
        return regioni to (tuoi.sortedBy { it.dataMs }.map { Voce(it, true, nominate(it)) } + altri.take(20).map { Voce(it, false) })
    }

    /**
     * Gli avvisi di cui avvisare: nominano le tue stazioni, mancano al massimo [giorniPrima] giorni (o sono già in
     * vigore) e non sono già stati avvisati.
     */
    fun daAvvisare(avvisi: List<AvvisoRfi>, visti: Set<String>, giorniPrima: Int, adessoMs: Long): List<AvvisoRfi> =
        avvisi.filter { it.link !in visti && it.dataMs <= adessoMs + giorniPrima * 86_400_000L }

    fun perTratte(avvisi: List<AvvisoRfi>, tratte: List<Tratta>, adessoMs: Long): List<AvvisoRfi> = primi(avvisi, tratte, adessoMs, 10)

    private fun primi(avvisi: List<AvvisoRfi>, tratte: List<Tratta>, adessoMs: Long, quanti: Int): List<AvvisoRfi> {
        val parole = parole(tratte)
        if (parole.isEmpty()) return emptyList()
        val limite = adessoMs - GIORNI * 86_400_000L
        return avvisi
            .filter { it.dataMs >= limite }
            .filter { a -> (a.titolo + " " + a.testo).uppercase().split(Regex("[^A-ZÀ-Ü']+")).any { it in parole } }
            .sortedByDescending { it.dataMs }
            .take(quanti)
    }
}
