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
    /** «Linea Roma – Avezzano». Molti titoli sono già scritti bene: si toccano solo quelli tutti maiuscoli. */
    val titoloBello: String
        get() {
            val lettere = titolo.filter { it.isLetter() }
            if (lettere.count { it.isLowerCase() } * 4 > lettere.length) return titolo.replaceFirstChar { it.uppercase() }
            var prima = true
            return NomiStazioni.bello(titolo).split(' ').joinToString(" ") { p ->
                (if (!prima && p.trim(',', ':', ';', '(', ')').lowercase() in COMUNI) p.lowercase() else p).also { if (p.any { c -> c.isLetter() }) prima = false }
            }
        }

    /** «Lazio, Calabria, Emilia Romagna» → le tre regioni. */
    val regioni: List<String> get() = regione.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** "23/11/2026". */
    val data: String get() = OraRoma.data(dataMs)

    private companion object {
        /** Le parole che nei titoli maiuscoli non sono nomi di stazioni. */
        val COMUNI = setOf(
            "in", "per", "un", "una", "e", "a", "da", "di", "del", "della", "dei", "delle", "al", "alla", "ai", "alle", "tra", "fra", "su", "sul", "sulla", "nella", "nel", "con", "il", "lo",
            "i", "gli", "le", "linee", "linea", "direzione", "circolazione", "ferroviaria", "rallentata", "rallentamenti", "sospesa", "tornata", "torna", "regolare", "ripresa", "dopo",
            "prossimità", "inconveniente", "tecnico", "guasto", "lavori", "programmati", "potenziamento", "infrastrutturale", "manutenzione", "straordinaria", "modifiche", "modifica",
            "programma", "treni", "treno", "bus", "sostitutivi", "variazioni", "orario", "stazione", "stazioni", "interruzione", "chiusura",
        )
    }
}

/**
 * Avvisi ai viaggiatori di RFI dal feed RSS nazionale (rfi.it › Infomobilità). La richiesta parte dal
 * dispositivo, come da un lettore di feed.
 */
class AvvisiRfi(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    @Throws(Exception::class)
    suspend fun avvisi(): List<AvvisoRfi> = scarica(FEED)

    /** Gli aggiornamenti in tempo reale (guasti, rallentamenti, circolazione ripresa). */
    @Throws(Exception::class)
    suspend fun aggiornamenti(): List<AvvisoRfi> = scarica(FEED_AGGIORNAMENTI)

    private suspend fun scarica(feed: String): List<AvvisoRfi> {
        val testo = try {
            val risposta = client.get(feed)
            if (risposta.status.value !in 200..299) throw ErroreFonte("RFI risponde ${risposta.status.value}")
            risposta.bodyAsText().also { if (!feedRss(it)) throw ErroreFonte("RFI non dà gli avvisi") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            SaluteFonti.segna(SaluteFonti.RFI, false)
            throw e
        } catch (e: Throwable) {
            SaluteFonti.segna(SaluteFonti.RFI, false)
            throw ErroreFonte("RFI non raggiungibile: ${e.message}", e)
        }
        SaluteFonti.segna(SaluteFonti.RFI, true)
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

    /** Parole che da sole non dicono quale stazione è: «Porta Nuova» c'è a Torino e a Verona. */
    private val GENERICHE = setOf(
        "stazione", "centrale", "porta", "nuova", "smistamento", "aeroporto", "scalo", "borgo", "marina", "bivio", "piazza", "piazzale", "via", "viale",
        "del", "della", "dei", "delle", "di", "terme", "campo", "marte", "ponte", "fiera", "lido", "mare", "garibaldi", "vittoria", "maria", "novella",
        "sotterranea", "superficie", "nord", "sud", "est", "ovest", "principe", "brignole", "parco", "ospedale", "universita", "stadio", "av", "fs", "p", "c",
    )
    /** Da sole dicono la zona, non la stazione: «Novi Ligure» non è «Vado Ligure», «Casale Monferrato» non è «Nizza Monferrato». */
    private val ZONE = setOf(
        "ligure", "monferrato", "marittima", "marittimo", "veneto", "veneta", "canavese", "lomellina", "brianza", "emilia", "romagna", "umbra", "umbro", "sabina",
        "scrivia", "valdarno", "irpino", "irpina", "salentina", "garfagnana", "versilia", "ionica", "jonica", "ionico", "jonico", "tirreno", "adriatico", "valle", "alta", "alto",
        "piave", "tronto", "adige", "trentino", "sesia", "ticino", "oglio", "adda", "paese", "citta", "vecchia", "vecchio",
    )
    private val ARTICOLI = setOf("la", "l")
    private val SANTI = setOf("san", "santa", "santo", "sant", "santi", "s", "ss")

    /** Prime parole che vogliono anche la seguente: «Reggio Emilia», «Villa San Giovanni», «La Spezia». */
    private val PREFISSI = SANTI + setOf(
        "la", "le", "lo", "l", "il", "reggio", "porto", "castel", "castello", "villa", "borgo", "monte", "torre", "ponte", "marina", "lido", "capo", "bagni",
        "lamezia", "gioia", "rocca", "colle", "pieve", "sesto", "civita", "acqui", "castelnuovo", "castelfranco", "campi", "val", "pian", "vico", "colli", "sala",
    )

    /** Una parola di un testo, senza accenti; [nome] se comincia con la maiuscola (i binari «chiusi» non sono Chiusi). */
    private class Parola(val testo: String, val nome: Boolean)

    /** «S. Benedetto» e «San Benedetto», «Reggio di Calabria» e «Reggio Calabria» sono la stessa cosa. */
    private fun parole(testo: String): List<Parola> = Regex("[\\p{L}\\p{N}]+").findAll(testo).map { m ->
        val parola = m.value.lowercase().map { SENZA_ACCENTI[it] ?: it }.joinToString("")
        Parola(if (parola in SANTI) "san" else parola, m.value.first().isUpperCase())
    }.toList().let { tutte -> tutte.filterIndexed { i, p -> !(p.testo == "di" && i > 0 && tutte[i - 1].testo == "reggio") } }

    private val SENZA_ACCENTI = mapOf('à' to 'a', 'á' to 'a', 'è' to 'e', 'é' to 'e', 'ì' to 'i', 'í' to 'i', 'ò' to 'o', 'ó' to 'o', 'ö' to 'o', 'ù' to 'u', 'ú' to 'u', 'ü' to 'u', 'ä' to 'a')

    /**
     * Come si riconosce la stazione [nome] in un avviso: la città, intera («lamezia terme», «rho», «villa san giovanni»), e il
     * resto del nome se dice qualcosa («ostiense», «tiburtina»).
     */
    fun nomi(nome: String): List<List<String>> {
        val tutte = parole(nome).map { it.testo }
        if (tutte.isEmpty()) return emptyList()
        var fine = 1
        while (fine < tutte.size && tutte[fine - 1] in PREFISSI) fine++
        // «San Giovanni Valdarno» non è «Sesto San Giovanni»: per i santi vale il nome intero.
        if (tutte[0] in SANTI) while (fine < tutte.size && tutte[fine] !in GENERICHE) fine++
        val resto = tutte.drop(fine)
        val dice = resto.isNotEmpty() && resto[0] !in SANTI && resto.any { it.length >= 4 && it !in GENERICHE && it !in ZONE }
        // «Alla Spezia», «dell'Aquila»: senza l'articolo, se quello che resta è un nome lungo.
        val citta = tutte.take(fine)
        val senzaArticolo = citta.drop(1).takeIf { citta[0] in ARTICOLI && it.size == 1 && it[0].length >= 6 }
        return listOfNotNull(citta, senzaArticolo, resto.takeIf { dice })
    }

    /** Il testo nomina una di queste stazioni, o la sua città? */
    fun nomina(testo: String, stazioni: List<Stazione>): Boolean = nominate(testo, stazioni).isNotEmpty()

    /** Nomina il resto del nome («tiburtina»), o la città se la stazione si chiama solo così. */
    private fun nominaProprio(testo: String, stazioni: List<Stazione>): Boolean {
        val scritte = parole(testo).map { it.testo }.toSet()
        return stazioni.any { s -> nomi(s.nome).let { n -> if (n.size > 1) n.last() else n.firstOrNull() }?.let { scritte.containsAll(it) } == true }
    }

    private fun nominate(testo: String, stazioni: List<Stazione>): List<Stazione> {
        val parole = parole(testo)
        fun c(cercate: List<String>) = parole.indices.any { i ->
            parole[i].nome && i + cercate.size <= parole.size && cercate.indices.all { parole[i + it].testo == cercate[it] } &&
                // «Montecatini Terme» sì, «Sesto San Giovanni» no se si cerca «San Giovanni …».
                (cercate[0] !in SANTI || i == 0 || parole[i - 1].testo !in PREFISSI)
        }
        return stazioni.filter { s -> nomi(s.nome).any(::c) }
    }

    private fun stazioni(tratte: List<Tratta>): List<Stazione> = tratte.flatMap { listOf(it.da, it.a) }.distinctBy { it.codice }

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
        // Un avviso su mezza Italia nomina dieci regioni: valgono quelle di almeno metà dei tuoi avvisi, al massimo tre.
        val conto = tuoi.flatMap { it.regioni }.groupingBy { it }.eachCount()
        val regioni = conto.entries.filter { it.value * 2 >= tuoi.size }.sortedByDescending { it.value }.take(3).map { it.key }
        val limite = adessoMs - GIORNI * 86_400_000L
        val altri = avvisi.filter { it.dataMs >= limite && it.regioni.any { r -> r in regioni } && it !in tuoi }.sortedBy { it.dataMs }
        fun nominate(a: AvvisoRfi): List<String> = nominate(a.titolo + " " + a.testo, stazioni(tratte)).map { it.nomeBello }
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
        val stazioni = stazioni(tratte)
        if (stazioni.isEmpty()) return emptyList()
        val limite = adessoMs - GIORNI * 86_400_000L
        return avvisi
            .filter { it.dataMs >= limite }
            .filter { a -> nomina(a.titolo + " " + a.testo, stazioni) }
            // Prima chi nomina proprio la stazione («Ostiense»), poi chi solo la città: per Roma sono le linee di mezza Italia.
            .sortedWith(compareByDescending<AvvisoRfi> { a -> nominaProprio(a.titolo + " " + a.testo, stazioni) }.thenByDescending { it.dataMs })
            .take(quanti)
    }
}
