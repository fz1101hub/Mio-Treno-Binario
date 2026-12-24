package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Un treno in partenza da una stazione svizzera. */
data class PartenzaSvizzera(
    val partenzaMs: Long,
    val verso: String,
    /** «EC», «IC», «S». */
    val categoria: String,
    val numero: String,
    val ritardo: Int,
    val binario: String?,
    val binarioPrima: String?,
    val arrivoMs: Long?,
)

data class TabelloneSvizzero(val stazione: String, val partenze: List<PartenzaSvizzera>)

/**
 * Le partenze delle stazioni svizzere (FFS e TILO) da transport.opendata.ch, il servizio pubblico e senza chiave sui
 * dati aperti del trasporto svizzero. La richiesta parte dal telefono e porta solo il nome della stazione.
 */
class Svizzera(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun partenze(stazione: String, quante: Int): TabelloneSvizzero {
        val testo = try {
            val risposta = client.get("https://transport.opendata.ch/v1/stationboard") {
                parameter("station", stazione)
                parameter("limit", quante)
                parameter("transportations[]", "train")
            }
            if (risposta.status.value !in 200..299) throw ErroreFonte("transport.opendata.ch risponde ${risposta.status.value}")
            risposta.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            throw e
        } catch (e: Throwable) {
            throw ErroreFonte("transport.opendata.ch non raggiungibile: ${e.message}", e)
        }
        return InterpreteSvizzera.tabellone(testo) ?: throw ErroreFonte("Risposta di transport.opendata.ch non valida")
    }
}

object InterpreteSvizzera {
    private val json = Json { ignoreUnknownKeys = true }

    fun tabellone(testo: String): TabelloneSvizzero? {
        val radice = runCatching { json.parseToJsonElement(testo) as? JsonObject }.getOrNull() ?: return null
        val righe = radice["stationboard"] as? JsonArray ?: return null
        val nome = (radice["station"] as? JsonObject)?.testo("name").orEmpty()
        return TabelloneSvizzero(nome, righe.mapNotNull { (it as? JsonObject)?.let(::partenza) })
    }

    private fun partenza(r: JsonObject): PartenzaSvizzera? {
        val stop = r["stop"] as? JsonObject ?: return null
        val parte = stop.numero("departureTimestamp") ?: return null
        val prognosi = stop["prognosis"] as? JsonObject
        val programmato = binario(stop.testo("platform"))
        val vero = binario(prognosi?.testo("platform")) ?: programmato
        val fine = (r["passList"] as? JsonArray)?.lastOrNull() as? JsonObject
        return PartenzaSvizzera(
            partenzaMs = parte * 1000, verso = r.testo("to").orEmpty(), categoria = r.testo("category").orEmpty(), numero = r.testo("number").orEmpty(),
            ritardo = maxOf(0, (stop["delay"] as? JsonPrimitive)?.intOrNull ?: 0), binario = vero, binarioPrima = programmato?.takeIf { it != vero },
            arrivoMs = fine?.numero("arrivalTimestamp")?.times(1000),
        )
    }

    /** «3!» vuol dire «3, cambiato»: il segno non serve, il binario di prima si vede già. */
    private fun binario(s: String?): String? = s?.trimEnd('!')?.trim()?.ifEmpty { null }

    private fun JsonObject.testo(chiave: String): String? = (this[chiave] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.numero(chiave: String): Long? = (this[chiave] as JsonElement? as? JsonPrimitive)?.longOrNull
}
