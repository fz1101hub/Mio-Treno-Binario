package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Formati
import kotlinx.coroutines.CancellationException

/** Il testo è un feed? Un Wi-Fi che chiede di accedere risponde con una sua pagina: non vuol dire «nessuno sciopero». */
internal fun feedRss(testo: String): Boolean = testo.take(2_000).let { "<rss" in it || "<channel" in it || "<rdf" in it.lowercase() }

/** Uno sciopero del settore ferroviario dal calendario del Ministero dei Trasporti. */
data class Sciopero(
    val titolo: String,
    val testo: String,
    val link: String?,
    /** Inizio e fine scritti nell'avviso; null se l'avviso non li dice. */
    val inizioMs: Long?,
    val fineMs: Long?,
    val pubblicatoMs: Long?,
) {
    /** Sciopero nazionale: tocca tutti i treni. */
    val nazionale: Boolean get() {
        val tutto = (titolo + " " + testo).lowercase()
        // Il Ministero scrive «Rilevanza: Regionale»; le «segreterie nazionali» e l'«aeroporto internazionale» non c'entrano.
        RILEVANZA.find(tutto)?.let { return it.groupValues[1].startsWith("nazional") }
        return NAZIONALE.containsMatchIn(tutto)
    }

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

    private companion object {
        val RILEVANZA = Regex("rilevanza\\s*:?\\s*([a-zà-ü]+)")
        val NAZIONALE = Regex("(?<!segreteria )(?<![a-zà-ü])nazionale(?![a-zà-ü])")
    }
}

/**
 * Il calendario degli scioperi del Ministero dei Trasporti (feed RSS pubblico), filtrato sui treni come fa
 * Binario. La richiesta parte dal telefono.
 */
class Scioperi(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    @Throws(Exception::class)
    suspend fun ferroviari(): List<Sciopero> {
        val testo = try {
            val risposta = client.get(FEED) { header("Accept", "application/rss+xml, application/xml, text/xml") }
            if (risposta.status.value !in 200..299) throw ErroreFonte("MIT risponde ${risposta.status.value}")
            risposta.bodyAsText().also { if (!feedRss(it)) throw ErroreFonte("MIT non dà il calendario") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            SaluteFonti.segna(SaluteFonti.MINISTERO, false)
            throw e
        } catch (e: Throwable) {
            SaluteFonti.segna(SaluteFonti.MINISTERO, false)
            throw ErroreFonte("Calendario scioperi non raggiungibile: ${e.message}", e)
        }
        SaluteFonti.segna(SaluteFonti.MINISTERO, true)
        return InterpreteScioperi.ferroviari(testo)
    }

    companion object {
        const val FEED = "https://scioperi.mit.gov.it/mit2/public/scioperi/rss"
        const val PAGINA = "https://scioperi.mit.gov.it/mit2/public/scioperi"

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
    private val ITEM = Regex("<item>([\\s\\S]*?)</item>")
    private val FERROVIARIO = Regex("\\b(ferroviari[oae]?|ferrovi[ae]|treni|treno|fs|trenitalia|italo|trenord|rfi)\\b")
    private val DATA = Regex("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})(?:\\s*(?:ore|h|,)?\\s*(\\d{1,2})[:.](\\d{2}))?")
    private val MESI = listOf(
        "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
        "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
    )
    private val DATA_PAROLE = Regex("(\\d{1,2})\\s+(${MESI.joinToString("|")})\\s+(\\d{4})")

    fun ferroviari(xml: String): List<Sciopero> = ITEM.findAll(xml).mapNotNull { m ->
        val item = m.groupValues[1]
        val titolo = testo(campo(item, "title") ?: return@mapNotNull null)
        val descrizione = testo(campo(item, "description").orEmpty())
        if (!FERROVIARIO.containsMatchIn(senzaAccenti((titolo + " " + descrizione).lowercase()))) return@mapNotNull null
        val (inizio, fine) = date(titolo + " " + descrizione)
        Sciopero(
            titolo = titolo,
            testo = descrizione,
            link = campo(item, "link")?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
            inizioMs = inizio,
            fineMs = fine,
            pubblicatoMs = campo(item, "pubDate")?.let { InterpreteRfi.data(it) },
        )
    }.toList()

    /** La prima data è l'inizio, la seconda (se c'è) la fine; «ore 21:00» accanto alla data è l'ora. Senza ora, la fine è a fine giornata. */
    fun date(testo: String): Pair<Long?, Long?> {
        val trovate = mutableListOf<Triple<Int, Long, Boolean>>()
        for (m in DATA.findAll(testo)) {
            val (g, mese, anno) = m.destructured
            val ora = m.groupValues[4].toIntOrNull() ?: 0
            val minuto = m.groupValues[5].toIntOrNull() ?: 0
            if (mese.toInt() in 1..12 && g.toInt() in 1..31 && ora in 0..23) {
                trovate += Triple(m.range.first, OraRoma.aEpoch(anno.toInt(), mese.toInt(), g.toInt(), ora, minuto), m.groupValues[4].isNotEmpty())
            }
        }
        for (m in DATA_PAROLE.findAll(testo.lowercase())) {
            val (g, mese, anno) = m.destructured
            trovate += Triple(m.range.first, OraRoma.aEpoch(anno.toInt(), MESI.indexOf(mese) + 1, g.toInt(), 0, 0), false)
        }
        val ordinate = trovate.sortedBy { it.first }
        return ordinate.getOrNull(0)?.second to ordinate.getOrNull(1)?.let { (_, ms, conOra) -> if (conOra) ms else OraRoma.fineGiorno(ms) }
    }

    private fun campo(item: String, nome: String): String? {
        val r = Regex("<$nome(?:\\s[^>]*)?>([\\s\\S]*?)</$nome>")
        val valore = r.find(item)?.groupValues?.get(1) ?: return null
        return valore.trim().removePrefix("<![CDATA[").removeSuffix("]]>")
    }

    /** Toglie i tag HTML e le entità, e accorcia gli spazi. */
    fun testo(html: String): String = html
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("<br\\s*/?>|</p>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&apos;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun senzaAccenti(s: String): String = s
        .replace('à', 'a').replace('è', 'e').replace('é', 'e').replace('ì', 'i').replace('ò', 'o').replace('ù', 'u')
}
