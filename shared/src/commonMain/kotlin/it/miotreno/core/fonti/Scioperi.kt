package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.VoceCitta
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Formati
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Il testo è un feed? Un Wi-Fi che chiede di accedere risponde con una sua pagina: non vuol dire «nessuno sciopero». */
internal fun feedRss(testo: String): Boolean = testo.take(2_000).let { "<rss" in it || "<channel" in it || "<rdf" in it.lowercase() }

/** Uno sciopero dei treni o dei mezzi delle città, dal calendario del Ministero dei Trasporti. */
data class Sciopero(
    /** Chi sciopera: «AMT di Genova», «RFI impianti manutenzione infrastrutture». */
    val titolo: String,
    val testo: String,
    val link: String?,
    /** Inizio e fine scritti nell'avviso; null se l'avviso non li dice. */
    val inizioMs: Long?,
    val fineMs: Long?,
    val pubblicatoMs: Long?,
    /** Ferma i treni, i bus e la metro, o tutti e due (uno sciopero generale). */
    val treni: Boolean = true,
    val mezzi: Boolean = false,
    /** «Nazionale», «Regionale», «Locale»…, e dove. */
    val rilevanza: String = "",
    val regione: String = "",
    val provincia: String = "",
) {
    /** Sciopero nazionale: tocca tutti i treni. */
    val nazionale: Boolean get() = if (rilevanza.isNotEmpty()) rilevanza.startsWith("nazional", ignoreCase = true) else NAZIONALE.containsMatchIn((titolo + " " + testo).lowercase())

    /** Quando finisce: come scritto; se non c'è, a fine giornata, o la sera dopo per uno che comincia la sera. */
    val finoAMs: Long? get() {
        val inizio = inizioMs ?: return null
        if (fineMs != null && fineMs > inizio) return fineMs
        val d = OraRoma.daEpoch(inizio)
        return if (d.ora >= 18) inizio + 86_400_000L else OraRoma.fineGiorno(inizio)
    }

    /** L'avviso dice i giorni ma non le ore. */
    val senzaOre: Boolean get() = inizioMs != null && inizioMs == OraRoma.mezzanotte(inizioMs) && finoAMs.let { it != null && it == OraRoma.fineGiorno(it) }

    /** C'è sciopero in un momento fra [daMs] e [aMs]? */
    fun tocca(daMs: Long, aMs: Long): Boolean {
        val inizio = inizioMs ?: return false
        return inizio < aMs && (finoAMs ?: inizio) > daMs
    }

    /** Lo sciopero dei mezzi è in quella città: nella sua provincia, o in tutta la regione. */
    fun nellaCitta(c: VoceCitta): Boolean = when {
        !mezzi -> false
        nazionale -> true
        // Un elenco delle città di prima che dicesse dove sono: vale il nome dell'azienda.
        c.regione.isEmpty() -> c.aziende.any { Regex("(?<![\\p{L}])" + Regex.escape(it) + "(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(titolo) }
        provincia.isNotEmpty() -> c.province.any { luogo(it) == luogo(provincia) }
        else -> luogo(regione) == luogo(c.regione)
    }

    private companion object {
        val NAZIONALE = Regex("(?<!segreteria )(?<![a-zà-ü])nazionale(?![a-zà-ü])")

        /** «Forlì-Cesena» e «FORLI' CESENA» sono lo stesso posto. */
        fun luogo(nome: String): String = InterpreteScioperi.senzaAccenti(nome.lowercase()).filter { it.isLetter() }
    }
}

/**
 * Il calendario degli scioperi del Ministero dei Trasporti: la pagina con tutti quelli in programma o, se è cambiata, il feed RSS
 * con i primi venti. La richiesta parte dal telefono.
 */
class Scioperi(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    /** Gli scioperi dei treni. */
    @Throws(Exception::class)
    suspend fun ferroviari(): List<Sciopero> = calendario().filter { it.treni }

    /** Gli scioperi dei treni e quelli dei mezzi nelle città usate con «Indirizzi e mezzi pubblici». */
    @Throws(Exception::class)
    suspend fun tuoi(citta: List<VoceCitta>): List<Sciopero> = calendario().filter { s -> s.treni || citta.any(s::nellaCitta) }

    /** Come l'altra, con le città di questo telefono. */
    @Throws(Exception::class)
    suspend fun tuoi(dati: DatiUtente): List<Sciopero> =
        tuoi(if (dati.attiva(Funzione.PORTA)) withContext(Dispatchers.Default) { PortaAPorta.reti?.cittaUsate.orEmpty() } else emptyList())

    private suspend fun calendario(): List<Sciopero> {
        val trovati = try {
            leggi(TUTTI, InterpreteScioperi::pagina) ?: leggi(FEED, InterpreteScioperi::feed) ?: throw ErroreFonte("MIT non dà il calendario")
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            SaluteFonti.segna(SaluteFonti.MINISTERO, false)
            throw e
        }
        SaluteFonti.segna(SaluteFonti.MINISTERO, true)
        return trovati
    }

    private suspend fun leggi(url: String, interpreta: (String) -> List<Sciopero>?): List<Sciopero>? = try {
        val risposta = client.get(url) { header("Accept", "text/html, application/rss+xml, application/xml") }
        if (risposta.status.value in 200..299) interpreta(risposta.bodyAsText()) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        null
    }

    companion object {
        /** La pagina da aprire, la stessa con tutte le righe insieme, e il feed (solo i primi venti). */
        const val PAGINA = "https://scioperi.mit.gov.it/scioperi"
        const val TUTTI = "$PAGINA?per_page=100"
        const val FEED = "https://scioperi.mit.gov.it/feed"

        /** Gli scioperi non ancora finiti (o senza date, se pubblicati da poco), dal più vicino. */
        fun prossimi(scioperi: List<Sciopero>, adessoMs: Long): List<Sciopero> = scioperi
            .filter { s ->
                val fine = s.finoAMs
                if (fine != null) fine > adessoMs
                else (s.pubblicatoMs ?: 0L) > adessoMs - 14 * 86_400_000L
            }
            .sortedBy { it.inizioMs ?: Long.MAX_VALUE }

        /** Gli scioperi che cominciano domani (per il promemoria delle 18). */
        fun domani(scioperi: List<Sciopero>, adessoMs: Long): List<Sciopero> {
            val domani = OraRoma.mezzanotte(adessoMs) + 86_400_000L + 3_600_000L
            return scioperi.filter { s -> s.inizioMs?.let { OraRoma.stessoGiorno(it, domani) } == true }
        }

        /** Il periodo in parole: «21 · 3 dicembre – 21 · 4 dicembre»; se l'avviso non dice le ore, solo i giorni. */
        fun periodo(s: Sciopero): String? {
            val inizio = s.inizioMs ?: return null
            fun giorno(ms: Long) = Formati.giornoBreve(ms)
            fun quando(ms: Long): String {
                val d = OraRoma.daEpoch(ms)
                return (if (d.minuto == 0) d.ora.toString() else OraRoma.oraMinuti(ms)) + " · " + giorno(ms)
            }
            if (s.senzaOre) return listOfNotNull(giorno(inizio), s.finoAMs?.let(::giorno)).distinct().joinToString(" – ")
            val fine = s.fineMs?.takeIf { it > inizio } ?: return quando(inizio)
            return quando(inizio) + " – " + if (fine == OraRoma.fineGiorno(fine)) giorno(fine) else quando(fine)
        }
    }
}

object InterpreteScioperi {
    private val RIGA = Regex("<tr\\b[^>]*\\bdata-inizio=[^>]*>")
    private val ATTRIBUTO = Regex("data-([a-z]+)=\"([^\"]*)\"")
    private val ITEM = Regex("<item>([\\s\\S]*?)</item>")
    private val VOCE = Regex("^\\s*([^:<>]{3,30}):[ \\t]*(.*?)\\s*$", RegexOption.MULTILINE)
    private val INIZIO = Regex("Data inizio:\\s*(\\d{1,2}/\\d{1,2}/\\d{4})")
    private val DATA = Regex("(\\d{1,2})/(\\d{1,2})/(\\d{4})")

    /** «DALLE 9.30 ALLE 17.30», «DALLE ORE 3.00 DEL 16/12 ALLE ORE 2.00 DEL 17/12». */
    private val ORE = Regex("DALLE(?:\\s+ORE)?\\s+(\\d{1,2})[.:,](\\d{2})(?:\\s+DEL\\s+\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?)?\\s+ALLE(?:\\s+ORE)?\\s+(\\d{1,2})[.:,](\\d{2})")
    private val FERROVIE = Regex("\\b(FERROVIARI[OAE]?|FERROVI[AE]|FS|TRENITALIA|ITALO|TRENORD|RFI|EAV|TRENI?)\\b")
    private val BUS = Regex("\\b(AUTOLINEE|OPERATORI DI ESERCIZIO|AUTISTI|AUTOBUS|BUS)\\b")
    private val NON_PIU = Regex("revoc|annull|differ|sospes|rinvi|esclus", RegexOption.IGNORE_CASE)

    /** La pagina «Elenco scioperi in programma»; null se non è lei (un Wi-Fi che chiede di accedere, o il sito è cambiato). */
    fun pagina(html: String): List<Sciopero>? {
        val righe = RIGA.findAll(html).map { r -> ATTRIBUTO.findAll(r.value).associate { it.groupValues[1] to testo(it.groupValues[2]) } }.toList()
        if (righe.isEmpty()) return if ("Nessuno sciopero trovato" in html) emptyList() else null
        return unisci(righe.mapNotNull { c ->
            fun v(k: String) = c[k].orEmpty()
            sciopero(v("inizio"), v("fine"), v("settore"), v("categoria"), v("modalita"), v("rilevanza"), v("regione"), v("provincia"), v("sindacato"), v("proclamazione"), v("stato"))
        })
    }

    /** Il feed RSS, con le stesse voci scritte una per riga; null se non è un feed. */
    fun feed(xml: String): List<Sciopero>? {
        if (!feedRss(xml)) return null
        return unisci(ITEM.findAll(xml).mapNotNull { m ->
            val item = m.groupValues[1]
            val inizio = INIZIO.find(item)?.groupValues?.get(1) ?: return@mapNotNull null
            val voci = VOCE.findAll(item.substringAfter("<description>", "").substringBefore("</description>")).associate { testo(it.groupValues[1]).lowercase() to testo(it.groupValues[2]) }
            fun v(k: String) = voci[k].orEmpty()
            sciopero(inizio, v("data fine"), v("settore"), v("categoria"), v("modalità"), v("rilevanza"), v("regione"), v("provincia"), v("sindacati"), v("data proclamazione"), v("stato"))
        }.toList())
    }

    private fun sciopero(
        dal: String, al: String, settore: String, categoria: String, modalita: String, rilevanza: String, regione: String, provincia: String, sindacato: String,
        proclamato: String, stato: String,
    ): Sciopero? {
        if (NON_PIU.containsMatchIn(stato)) return null
        val s = senzaAccenti(settore.lowercase())
        val chi = categoria.uppercase()
        val generale = s == "generale" || s == "plurisettoriale"
        val locale = s == "trasporto pubblico locale"
        // Anche una ferrovia locale è nel trasporto pubblico locale; i suoi autisti no.
        val treni = s == "ferroviario" || generale && (s == "generale" || FERROVIE.containsMatchIn(chi)) || locale && FERROVIE.containsMatchIn(chi) && !BUS.containsMatchIn(chi)
        val mezzi = locale || generale && (s == "generale" || "TRASPORTO PUBBLICO LOCALE" in chi || Regex("\\bTPL\\b").containsMatchIn(chi))
        if (!treni && !mezzi) return null
        val inizio = giorno(dal) ?: return null
        val fine = giorno(al) ?: inizio
        val ore = ore(modalita, treni)
        val inizioMs = inizio + (ore?.first ?: 0) * 60_000L
        // «Dalle 21 alle 21» finisce il giorno dopo anche quando il Ministero scrive una data sola; «alle 24» è la fine di quel giorno.
        val fineMs = when {
            ore == null -> OraRoma.fineGiorno(fine)
            ore.second >= 1440 -> OraRoma.fineGiorno(fine)
            fine == inizio && ore.second <= ore.first -> OraRoma.mezzanotte(fine + 30 * 3_600_000L) + ore.second * 60_000L
            else -> fine + ore.second * 60_000L
        }
        return Sciopero(
            titolo = chi(categoria), testo = listOfNotNull(modalita(modalita, ore != null), sindacato.takeIf { it.isNotEmpty() }).joinToString(" · "), link = Scioperi.PAGINA,
            inizioMs = inizioMs, fineMs = fineMs, pubblicatoMs = giorno(proclamato), treni = treni, mezzi = mezzi,
            rilevanza = rilevanza, regione = regione.takeIf { it != "Italia" }.orEmpty(), provincia = provincia.takeIf { !it.startsWith("Tutt") }.orEmpty(),
        )
    }

    /** Due sindacati che fermano la stessa azienda nelle stesse ore sono uno sciopero solo. */
    private fun unisci(scioperi: List<Sciopero>): List<Sciopero> = scioperi.groupBy { listOf(it.titolo, it.inizioMs, it.fineMs, it.treni, it.mezzi) }.values.map { it.first() }

    private fun giorno(data: String): Long? = DATA.find(data)?.destructured?.let { (g, m, a) ->
        if (m.toInt() in 1..12 && g.toInt() in 1..31) OraRoma.aEpoch(a.toInt(), m.toInt(), g.toInt(), 0, 0) else null
    }

    /** I minuti di inizio e di fine, se l'avviso li dice una volta sola; di uno sciopero di più settori vale il pezzo dei treni, o quello dei mezzi. */
    private fun ore(modalita: String, treni: Boolean): Pair<Int, Int>? {
        val testo = modalita.uppercase()
        val pezzo = testo.split(" - ").takeIf { it.size > 1 }?.firstOrNull { p -> if (treni) "FERROVIAR" in p else "TPL" in p || "PUBBLICO LOCALE" in p } ?: testo
        val (a, b, c, d) = ORE.findAll(pezzo).toList().singleOrNull()?.destructured ?: return null
        val inizio = a.toInt() * 60 + b.toInt()
        val fine = c.toInt() * 60 + d.toInt()
        return if (inizio < 1440 && fine <= 1440) inizio to fine else null
    }

    /** «4 ORE: DALLE 11.00 ALLE 15.00» → «4 ore» (le ore sono già nel periodo); «4 ORE VARIE MODALITA'» → «4 ore, varie modalità». */
    private fun modalita(testo: String, conOre: Boolean): String? {
        val t = testo.trim()
        if (t.isEmpty()) return null
        val durata = Regex("^(\\d{1,2}) ORE\\b[:,]?\\s*(.*)$", RegexOption.IGNORE_CASE).find(t) ?: return accenti(t.lowercase())
        val resto = accenti(durata.groupValues[2].trim().lowercase())
        return "${durata.groupValues[1]} ore" + if (conOre || resto.isEmpty()) "" else ", $resto"
    }

    /** «PERSONALE SOC. AMT DI GENOVA» → «AMT di Genova»; «OPERATORI DI ESERCIZIO SOC. FERROVIE SUD EST DI BARI» → «Operatori di esercizio Ferrovie Sud Est di Bari». */
    internal fun chi(categoria: String): String {
        val fuori = ArrayList<String>()
        var azienda = false
        var luogo = false
        for (parola in categoria.trim().split(Regex("\\s+"))) {
            val nuda = parola.trim('(', ')', ',', '.', ':').uppercase()
            if (nuda in SOCIETA) {
                if (fuori.lastOrNull() in setOf("della", "delle", "dalla")) fuori.removeAt(fuori.lastIndex)
                azienda = true
                continue
            }
            val comune = nuda.lowercase().let { it in COMUNI }
            fuori += when {
                comune -> parola.lowercase()
                nuda in SIGLE -> parola.uppercase()
                luogo || azienda && nuda.length > 4 || nuda in NOMI -> parola.lowercase().replaceFirstChar { it.uppercase() }.let { if (it.startsWith("(")) "(" + it.drop(1).replaceFirstChar { c -> c.uppercase() } else it }
                azienda && nuda.length <= 4 -> parola.uppercase()
                else -> parola.lowercase()
            }
            if (comune && nuda !in PREPOSIZIONI) azienda = false
            luogo = nuda in PREPOSIZIONI
        }
        val tutto = accenti(fuori.joinToString(" ")).removeSuffix(".")
        val corto = tutto.removePrefix("personale ").takeIf { it != tutto && categoria.trim().uppercase().let { c -> SOLO_SOCIETA.containsMatchIn(c) } } ?: tutto
        return corto.replaceFirstChar { it.uppercase() }
    }

    private val SOCIETA = setOf("SOC", "SOCC", "SOCIETA", "SOCIETA'", "SOCIETÀ")
    private val SOLO_SOCIETA = Regex("^PERSONALE (?:DIPENDENTE )?(?:DELLA |DELLE )?SOC")
    private val PREPOSIZIONI = setOf("DI", "DA", "A")
    private val NOMI = setOf("SUD", "NORD", "EST", "OVEST", "ITALO")
    private val SIGLE = setOf("RFI", "FS", "NTV", "PDM", "PDB", "PV", "ATAC", "GEST", "TPL", "RSA", "START", "ACTV", "AMTAB", "SETA", "TPER")
    private val COMUNI = setOf(
        "a", "ad", "al", "alla", "alle", "ai", "da", "dal", "di", "del", "della", "delle", "dei", "degli", "e", "ed", "in", "per", "presso", "con", "personale", "servizio",
        "servizi", "tranvia", "tram", "metro", "metropolitana", "bacino", "unità", "produzione", "deposito", "extraurbano", "urbano", "impianti", "manutenzione", "infrastrutture",
        "infrastruttura", "aziende", "azienda", "imprese", "attività", "attivita'", "ferroviario", "ferroviarie", "trasporto", "pubblico", "locale", "marittimo", "aereo", "operatori",
        "esercizio", "operativo", "operativa", "equipaggi", "addetto", "addetti", "gestione", "autolinee", "viaggiante", "macchina", "bordo", "appalto", "appalti", "pulizie", "biglietterie",
        "divisione", "ferro", "linea", "linee", "gruppo", "regione", "provincia", "province", "tutte", "tutto", "le", "la", "il", "lo", "gli", "i", "che", "svolgono", "categorie", "pubbliche", "private",
        "dipendente", "settore", "direzione",
    ) - "autolinee"

    private fun accenti(s: String): String = s.replace(Regex("([aeiou])'(?=\\s|$|[,.;:)])")) { m -> mapOf('a' to "à", 'e' to "è", 'i' to "ì", 'o' to "ò", 'u' to "ù").getValue(m.groupValues[1][0]) }

    /** Toglie i tag HTML e le entità, e accorcia gli spazi. */
    fun testo(html: String): String = html
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("<br\\s*/?>|</p>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&apos;", "'").replace("&#39;", "'").replace("&#039;", "'").replace("&quot;", "\"").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()

    internal fun senzaAccenti(s: String): String = s
        .replace('à', 'a').replace('è', 'e').replace('é', 'e').replace('ì', 'i').replace('ò', 'o').replace('ù', 'u')
}
