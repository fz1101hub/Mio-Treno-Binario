package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.stima.Posizione
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.roundToInt

/** Temperatura di adesso e, se piove nelle prossime ore, da quando. */
data class PrevisioneMeteo(
    val temperatura: Int?,
    /** Il primo quarto d'ora con pioggia, nelle prossime [Meteo.ORE] ore; null se non piove. */
    val pioggiaDaMs: Long?,
    /** Fin quando arriva la previsione. */
    val finoMs: Long,
)

/**
 * Il meteo del riepilogo del mattino, da Open-Meteo (dati CC BY 4.0, senza chiave). La richiesta parte dal
 * telefono e porta solo le coordinate della stazione.
 */
class Meteo(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun previsione(stazione: Posizione, adessoMs: Long): PrevisioneMeteo {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${stazione.lat}&longitude=${stazione.lon}" +
            "&minutely_15=temperature_2m,precipitation&forecast_minutely_15=${ORE * 4 + 4}&past_minutely_15=1&timeformat=unixtime"
        val testo = try {
            val risposta = client.get(url)
            if (risposta.status.value !in 200..299) throw ErroreFonte("Open-Meteo risponde ${risposta.status.value}")
            risposta.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            throw e
        } catch (e: Throwable) {
            throw ErroreFonte("Meteo non raggiungibile: ${e.message}", e)
        }
        return InterpreteMeteo.previsione(testo, adessoMs) ?: throw ErroreFonte("Risposta del meteo non valida")
    }

    companion object {
        /** Quante ore avanti si guarda la pioggia. */
        const val ORE = 3

        /** Millimetri in un quarto d'ora da contare come pioggia. */
        const val SOGLIA_MM = 0.1
    }
}

object InterpreteMeteo {
    private val json = Json { ignoreUnknownKeys = true }

    fun previsione(testo: String, adessoMs: Long): PrevisioneMeteo? {
        val radice = runCatching { json.parseToJsonElement(testo) as? JsonObject }.getOrNull() ?: return null
        val quarti = radice["minutely_15"] as? JsonObject ?: return null
        val tempi = (quarti["time"] as? JsonArray)?.map { it.jsonPrimitive.longOrNull?.times(1000) } ?: return null
        val temperature = (quarti["temperature_2m"] as? JsonArray)?.map { it.jsonPrimitive.doubleOrNull }.orEmpty()
        val pioggia = (quarti["precipitation"] as? JsonArray)?.map { it.jsonPrimitive.doubleOrNull }.orEmpty()
        if (tempi.isEmpty()) return null
        // Il quarto d'ora in corso: l'ultimo iniziato prima di adesso.
        val attuale = tempi.indexOfLast { it != null && it <= adessoMs }.coerceAtLeast(0)
        val fine = adessoMs + Meteo.ORE * 3_600_000L
        var da: Long? = null
        for (i in attuale until tempi.size) {
            val t = tempi[i] ?: continue
            if (t > fine) break
            if ((pioggia.getOrNull(i) ?: 0.0) >= Meteo.SOGLIA_MM) {
                da = maxOf(t, adessoMs)
                break
            }
        }
        return PrevisioneMeteo(
            temperatura = temperature.getOrNull(attuale)?.roundToInt(),
            pioggiaDaMs = da,
            finoMs = minOf(fine, tempi.lastOrNull { it != null } ?: fine),
        )
    }
}
