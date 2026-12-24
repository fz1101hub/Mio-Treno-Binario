package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.modello.Stazione
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Un ascensore o una rampa fermi, dalla pagina RFI «Stato ascensori e rampe»: [fino] è "18/12/2026". */
data class GuastoRfi(val stazione: String, val tipo: String, val binari: List<String>, val fino: String)

/** La scheda Infoaccessibilità di una stazione: i binari raggiungibili in ciascun modo. */
data class SchedaAccessibilita(
    val senzaBarriere: List<String>,
    val ascensore: List<String>,
    val tattile: List<String>,
    val marciapiede: List<String>,
    /** «Sala Blu RFI di riferimento». */
    val salaBlu: String?,
)

/**
 * Accessibilità delle stazioni da rfi.it (tavola M3-Accessibilita): RFI pubblica lo stato di ascensori e rampe e la
 * scheda Infoaccessibilità solo come pagine web; il telefono le legge come un browser. Se la pagina cambia e non si
 * riesce più a leggerla, si dice (null), invece di mostrare dati vecchi.
 */
class AccessibilitaRfi(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    @Throws(Exception::class)
    suspend fun guasti(): List<GuastoRfi> = InterpreteAccessibilita.guasti(scarica(SERVIZIO, json = true))

    /** La scheda della stazione, o null se la pagina non c'è o non si legge. */
    @Throws(Exception::class)
    suspend fun scheda(stazione: Stazione): SchedaAccessibilita? =
        runCatching { InterpreteAccessibilita.scheda(scarica(InterpreteAccessibilita.indirizzo(stazione.nome), json = false)) }
            .getOrElse { if (it is CancellationException) throw it else null }

    private suspend fun scarica(url: String, json: Boolean): String {
        try {
            val risposta = client.get(url) { if (json) header("Accept", "application/json") }
            if (risposta.status.value !in 200..299) throw ErroreFonte("RFI risponde ${risposta.status.value}")
            return risposta.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            throw e
        } catch (e: Throwable) {
            throw ErroreFonte("RFI non raggiungibile: ${e.message}", e)
        }
    }

    companion object {
        const val PAGINA_STATO = "https://www.rfi.it/it/stazioni/pagine-stazioni/accessibilita/stato-ascensori-e-rampe-di-accesso-ai-binari.html"
        private const val SERVIZIO = "https://www.rfi.it/content/rfi/it/stazioni/pagine-stazioni/accessibilita/" +
            "stato-ascensori-e-rampe-di-accesso-ai-binari/jcr:content/media_home_par/inaccessibilita_asce.service.html"
    }
}

object InterpreteAccessibilita {
    private val json = Json { ignoreUnknownKeys = true }
    private val TITOLO = Regex("""binary-accessibility--title"[^>]*>([\s\S]*?)</div>""")
    private val BINARIO = Regex("""track-no[^"]*"[^>]*>\s*<a[^>]*>\s*([^<\s]+)\s*</a>""")
    private val SALA_BLU = Regex("""Sala Blu RFI di riferimento:\s*(?:<[^>]+>\s*)*([^<]+?)\s*<""")

    /** "ROMA S. FILIPPO NERI" e "Roma S.Filippo Neri" diventano uguali. */
    fun chiave(nome: String): String = nome.uppercase()
        .replace('À', 'A').replace('È', 'E').replace('É', 'E').replace('Ì', 'I').replace('Ò', 'O').replace('Ù', 'U')
        .filter { it.isLetterOrDigit() }

    /** La pagina della stazione su rfi.it: "ROMA OSTIENSE" → …/stazioni/roma-ostiense.html. */
    fun indirizzo(nome: String): String {
        val pezzo = nome.lowercase()
            .replace('à', 'a').replace('è', 'e').replace('é', 'e').replace('ì', 'i').replace('ò', 'o').replace('ù', 'u')
            .replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return "https://www.rfi.it/it/stazioni/$pezzo.html"
    }

    /** Se la risposta non è quella attesa è un errore: «nessun ascensore fermo» si dice solo quando lo dice RFI. */
    fun guasti(testo: String): List<GuastoRfi> {
        val radice = runCatching { json.parseToJsonElement(testo) }.getOrNull() as? JsonObject
        val voci = radice?.get("inaccessibilita") as? JsonArray ?: throw ErroreFonte("RFI: elenco degli ascensori illeggibile")
        return voci.mapNotNull { v ->
            val o = v as? JsonObject ?: return@mapNotNull null
            fun campo(nome: String) = runCatching { o[nome]?.jsonPrimitive?.content }.getOrNull()
            val stazione = campo("pic-code") ?: return@mapNotNull null
            GuastoRfi(
                stazione = stazione,
                tipo = campo("tipo-inaccessibile").orEmpty(),
                binari = campo("binario").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    .sortedWith(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it })),
                fino = campo("data-ripristino").orEmpty(),
            )
        }
    }

    /** I guasti della stazione [nome] (nome ViaggiaTreno o RFI). */
    fun di(guasti: List<GuastoRfi>, nome: String): List<GuastoRfi> {
        val k = chiave(nome)
        return guasti.filter { chiave(it.stazione) == k }
    }

    fun scheda(html: String): SchedaAccessibilita? {
        val titoli = TITOLO.findAll(html).toList()
        if (titoli.isEmpty()) return null
        var senza = emptyList<String>()
        var ascensore = emptyList<String>()
        var tattile = emptyList<String>()
        var marciapiede = emptyList<String>()
        titoli.forEachIndexed { i, m ->
            val etichetta = m.groupValues[1].lowercase()
            val fine = titoli.getOrNull(i + 1)?.range?.first ?: minOf(html.length, m.range.last + 20_000)
            val binari = BINARIO.findAll(html.substring(m.range.last + 1, fine)).map { it.groupValues[1] }.distinct().toList()
            when {
                "ascensore" in etichetta -> ascensore = binari
                "tattile" in etichetta -> tattile = binari
                "marciapiede" in etichetta -> marciapiede = binari
                "barriere" in etichetta -> senza = binari
            }
        }
        val salaBlu = SALA_BLU.find(html)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        return SchedaAccessibilita(senza, ascensore, tattile, marciapiede, salaBlu)
    }
}
