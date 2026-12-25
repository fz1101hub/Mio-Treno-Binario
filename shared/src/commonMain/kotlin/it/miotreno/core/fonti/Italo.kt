package it.miotreno.core.fonti

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Italo in Viaggio (italoinviaggio.italotreno.com): tabelloni delle stazioni servite da Italo e stato dei treni.
 * Le richieste partono dal dispositivo. Le stesse regole della skill Alexa: il ritardo vale solo se
 * l'ultimo aggiornamento è di meno di 10 minuti fa.
 */
class Italo(private val client: HttpClient) {
    constructor() : this(creaClientHttp())

    private val base = "https://italoinviaggio.italotreno.com"

    @Throws(Exception::class)
    suspend fun tabellone(tipo: TipoTabellone, codiceViaggiaTreno: String): List<RigaTabellone> {
        val codice = CodiciItalo.perTabellone(codiceViaggiaTreno) ?: return emptyList()
        val testo = scarica("/api/RicercaStazioneService?CodiceStazione=$codice")
        return InterpreteItalo.tabellone(testo, tipo, adessoMs())
    }

    /** Lo stato di un treno Italo per numero; null se Italo non lo conosce. */
    @Throws(Exception::class)
    suspend fun andamento(numero: Int): Andamento? =
        InterpreteItalo.andamento(scarica("/api/RicercaTrenoService?TrainNumber=$numero"), numero, adessoMs())

    private suspend fun scarica(percorso: String): String {
        try {
            val risposta = client.get(base + percorso) { header("Accept", "application/json") }
            val codice = risposta.status.value
            if (codice !in 200..299) throw ErroreFonte("Italo risponde $codice a $percorso")
            return risposta.bodyAsText().also {
                if (nonSonoDati(it)) throw ErroreFonte("Italo risponde con una pagina a $percorso")
                SaluteFonti.segna(SaluteFonti.ITALO, true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            SaluteFonti.segna(SaluteFonti.ITALO, false)
            throw e
        } catch (e: Throwable) {
            SaluteFonti.segna(SaluteFonti.ITALO, false)
            throw ErroreFonte("Italo non raggiungibile: ${e.message}", e)
        }
    }

    companion object {
        /** Al posto del codice della stazione di origine: indica una corsa Italo. */
        const val ORIGINE = "ITALO"

        /** La sigla dei treni Italo nell'orario sul telefono. */
        const val SIGLA = "ITA"
    }
}

/** Codice ViaggiaTreno → codice stazione Italo (stessa tabella della skill Alexa, revisionata nel progetto Binario). */
object CodiciItalo {
    private val DA_VIAGGIATRENO = mapOf(
        "NC001202" to "SDX", "NC001285" to "TDX", "S00035" to "OUE", "S00219" to "TOP", "S01039" to "RRO",
        "S01700" to "MC_", "S01717" to "BSC", "S01820" to "RG_", "S01860" to "P3_", "S02026" to "BLZ",
        "S02038" to "TCN", "S02044" to "RVR", "S02084" to "DSG", "S02088" to "PSY", "S02430" to "VPN",
        "S02446" to "VIC", "S02556" to "LGZ", "S02581" to "PD_", "S02589" to "VEM", "S02593" to "VSL",
        "S02666" to "SDP", "S02701" to "PNE", "S02706" to "CON", "S02712" to "TRX", "S02999" to "CDZ",
        "S03026" to "UDN", "S03200" to "PGR", "S03202" to "LTL", "S03213" to "RHA", "S03310" to "MNF",
        "S03317" to "TSC", "S04700" to "G__", "S04702" to "GB_", "S05043" to "BC_", "S05254" to "AAV",
        "S05706" to "R__", "S05712" to "F__", "S06421" to "SMN", "S08217" to "RTB", "S08409" to "RMT",
        "S09006" to "AVR", "S09211" to "CEA", "S09218" to "NAC", "S09311" to "BEN", "S09818" to "SAL",
        "S09988" to "NAF", "S11100" to "FG_", "S11108" to "BLT", "S11112" to "TR_", "S11113" to "BIG",
        "S11114" to "ML_", "S11119" to "BAC", "S11705" to "AGR", "S11709" to "VLH", "S11721" to "SRI",
        "S11723" to "MRT", "S11727" to "SDC", "S11739" to "PAR", "S11749" to "LON", "S11765" to "RUT",
        "S11774" to "SGM", "S11781" to "RCE", "S11789" to "VIP",
    )

    /** Dove il tabellone pubblico usa un codice diverso. */
    private val TABELLONE = mapOf("SGM" to "VSG")

    private val A_VIAGGIATRENO = DA_VIAGGIATRENO.entries.associate { (vt, italo) -> italo to vt } +
        TABELLONE.mapNotNull { (italo, tabellone) -> DA_VIAGGIATRENO.entries.firstOrNull { it.value == italo }?.let { tabellone to it.key } }

    fun daViaggiaTreno(codice: String): String? = DA_VIAGGIATRENO[codice]

    /** Il codice ViaggiaTreno di una stazione Italo ("RMT" → "S08409"): le stazioni si riconoscono così in tutta l'app. */
    fun aViaggiaTreno(codiceItalo: String): String? = A_VIAGGIATRENO[codiceItalo.trim()]

    fun perTabellone(codiceViaggiaTreno: String): String? =
        daViaggiaTreno(codiceViaggiaTreno)?.let { TABELLONE[it] ?: it }
}

/** Legge le risposte di Italo in Viaggio, tollerante come quello di ViaggiaTreno. */
object InterpreteItalo {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val SOPPRESSO = Regex("soppress|cancellat", RegexOption.IGNORE_CASE)
    private const val FRESCHEZZA_MS = 10 * 60_000L

    fun tabellone(testo: String, tipo: TipoTabellone, adessoMs: Long): List<RigaTabellone> {
        val o = analizza(testo) as? JsonObject ?: return emptyList()
        if (o.vero("IsEmpty")) return emptyList()
        val fresco = fresco(o.testo("LastUpdate"), adessoMs)
        val lista = o[if (tipo == TipoTabellone.PARTENZE) "ListaTreniPartenza" else "ListaTreniArrivo"] as? JsonArray
            ?: return emptyList()
        return lista.take(60).mapNotNull { e ->
            val r = e as? JsonObject ?: return@mapNotNull null
            val numero = r.testo("Numero")?.trim()?.toIntOrNull() ?: return@mapNotNull null
            val orarioMs = r.testo("OraPassaggio")?.let { vicinoAdAdesso(istante(it, adessoMs), adessoMs) }
                ?: return@mapNotNull null
            val ritardo = ritardo(r, orarioMs)
            RigaTabellone(
                numero = numero,
                categoria = "ITALO",
                sigla = "ITALO $numero",
                luogo = (r.testo("DescrizioneLocalita") ?: "").uppercase(),
                orarioMs = orarioMs,
                orario = OraRoma.oraMinuti(orarioMs),
                ritardo = if (fresco && ritardo != null) ritardo else 0,
                binarioProgrammato = r.testo("Binario")?.trim()?.takeIf { it.isNotEmpty() },
                binarioEffettivo = null,
                soppresso = SOPPRESSO.containsMatchIn(r.testo("Informazioni") ?: ""),
                inStazione = false,
                codiceOrigine = Italo.ORIGINE,
                dataPartenzaMs = OraRoma.mezzanotte(orarioMs),
            )
        }
    }

    fun andamento(testo: String, numero: Int, adessoMs: Long): Andamento? {
        val o = analizza(testo) as? JsonObject ?: return null
        if (o.vero("IsEmpty")) return null
        val corsa = o["TrainSchedule"] as? JsonObject ?: return null
        val righe = mutableListOf<Pair<JsonObject, Boolean>>()
        (corsa["StazionePartenza"] as? JsonObject)?.let { righe += it to true }
        (corsa["StazioniFerme"] as? JsonArray)?.forEach { (it as? JsonObject)?.let { r -> righe += r to true } }
        (corsa["StazioniNonFerme"] as? JsonArray)?.forEach { (it as? JsonObject)?.let { r -> righe += r to false } }
        righe.sortBy { it.first.testo("StationNumber")?.toIntOrNull() ?: 9999 }
        if (righe.size < 2) return null
        val data = corsa.testo("DepartureDate")?.let { istante(it, adessoMs) }
        val giornoMs = data ?: adessoMs
        var precedente: Long? = null
        val fermate = righe.mapIndexed { i, (r, passata) ->
            val chiavePrevista = if (i == 0) "EstimatedDepartureTime" else "EstimatedArrivalTime"
            var previsto = (r.testo(chiavePrevista) ?: r.testo("EstimatedDepartureTime"))?.let { istante(it, giornoMs) }
            val prima = precedente
            // Senza la data di partenza, dopo mezzanotte un treno delle 23 è quello di ieri.
            if (i == 0 && data == null) previsto = vicinoAdAdesso(previsto, adessoMs)
            if (previsto != null && prima != null && previsto < prima - 12 * 3_600_000L) previsto += 86_400_000L
            if (previsto != null) precedente = previsto
            val chiaveReale = if (i == 0) "ActualDepartureTime" else "ActualArrivalDateTime"
            var reale = if (passata) (r.testo(chiaveReale) ?: r.testo("ActualArrivalTime"))?.let { vicinoAdAdesso(istante(it, previsto ?: giornoMs), previsto ?: giornoMs) } else null
            if (reale != null && (reale < 946_684_800_000L || (previsto != null && reale < previsto - 15 * 60_000L))) reale = null
            val binario = r.testo("ActualArrivalPlatform")?.trim()?.takeIf { it.isNotEmpty() }
            Fermata(
                codice = r.testo("LocationCode")?.let { CodiciItalo.aViaggiaTreno(it) ?: it.trim() } ?: "",
                nome = (r.testo("LocationDescription") ?: "").uppercase(),
                tipo = if (i == 0) "P" else if (i == righe.lastIndex) "A" else "F",
                arrivoProgrammatoMs = if (i == 0) null else previsto,
                partenzaProgrammataMs = if (i == righe.lastIndex) null else previsto,
                arrivoRealeMs = if (i == 0) null else reale,
                partenzaRealeMs = if (i == 0) reale else null,
                ritardo = if (previsto != null && reale != null) ((reale - previsto) / 60_000L).toInt().coerceAtLeast(0) else 0,
                binarioProgrammato = binario,
                binarioEffettivo = null,
                soppressa = false,
            )
        }
        val guasto = corsa["Distruption"] as? JsonObject
        val stato = guasto?.testo("RunningState") ?: ""
        val fresco = fresco(o.testo("LastUpdate"), adessoMs)
        val ritardo = if (fresco) guasto?.testo("DelayAmount")?.trim()?.toIntOrNull() ?: 0 else 0
        val arrivato = stato.equals("ARRIVATO", ignoreCase = true) || fermate.last().arrivoRealeMs != null
        val inViaggio = fermate.any { it.passata } || stato.uppercase() in setOf("IN CORSA", "IN VIAGGIO")
        val ultimaPassata = fermate.lastOrNull { it.passata }
        return Andamento(
            numero = numero,
            categoria = "ITALO",
            origine = fermate.first().nome,
            destinazione = fermate.last().nome,
            ritardo = ritardo,
            soppresso = SOPPRESSO.containsMatchIn(stato),
            variato = false,
            arrivato = arrivato,
            nonPartito = !inViaggio && !arrivato,
            ultimoRilevamentoLuogo = ultimaPassata?.nome,
            ultimoRilevamentoMs = ultimaPassata?.let { it.arrivoRealeMs ?: it.partenzaRealeMs },
            fermate = fermate,
            codiceOrigine = Italo.ORIGINE,
            dataPartenzaMs = OraRoma.mezzanotte(fermate.first().partenzaProgrammataMs ?: giornoMs),
        )
    }

    /** "08:30", "/Date(1792…)/", "2026-11-24T08:30:00" (ora italiana, o UTC con Z). [riferimentoMs] dà il giorno per "08:30". */
    fun istante(testo: String, riferimentoMs: Long): Long? {
        val t = testo.trim()
        Regex("""^/Date\((-?\d+)""").find(t)?.let { return it.groupValues[1].toLongOrNull() }
        if (Regex("""^\d{4}-\d{2}-\d{2}T""").containsMatchIn(t)) return InterpreteLeFrecce.istante(t)
        val m = Regex("""^(\d{1,2}):(\d{2})""").find(t) ?: return null
        val d = OraRoma.daEpoch(riferimentoMs)
        return OraRoma.aEpoch(d.anno, d.mese, d.giorno, m.groupValues[1].toInt(), m.groupValues[2].toInt())
    }

    /** Un orario senza data ("23:50") nel giorno più vicino ad adesso: a cavallo di mezzanotte può essere ieri o domani. */
    fun vicinoAdAdesso(istante: Long?, adessoMs: Long): Long? {
        if (istante == null) return null
        return when {
            istante - adessoMs > 12 * 3_600_000L -> istante - 86_400_000L
            adessoMs - istante > 12 * 3_600_000L -> istante + 86_400_000L
            else -> istante
        }
    }

    /** L'ultimo aggiornamento di Italo è recente? Senza, il ritardo non è affidabile. */
    private fun fresco(ultimo: String?, adessoMs: Long): Boolean {
        val momento = vicinoAdAdesso(ultimo?.let { istante(it, adessoMs) }, adessoMs) ?: return false
        return kotlin.math.abs(adessoMs - momento) <= FRESCHEZZA_MS
    }

    /** Il ritardo del tabellone; senza, quello del nuovo orario pubblicato, se coerente (entro 6 ore). */
    private fun ritardo(r: JsonObject, orarioMs: Long): Int? {
        r.testo("Ritardo")?.trim()?.toIntOrNull()?.let { return it }
        val nuovo = r.testo("NuovoOrario")?.let { istante(it, orarioMs) } ?: return null
        var minuti = ((nuovo - orarioMs) / 60_000L).toInt()
        if (minuti < -12 * 60) minuti += 24 * 60
        return if (minuti in 0..6 * 60) minuti else null
    }

    private fun analizza(testo: String): JsonElement? =
        if (testo.isBlank()) null else runCatching { json.parseToJsonElement(testo) }.getOrNull()

    private fun JsonObject.primitivo(nome: String): JsonPrimitive? {
        val v = this[nome]
        return if (v == null || v is JsonNull) null else v as? JsonPrimitive
    }

    private fun JsonObject.testo(nome: String): String? = primitivo(nome)?.let { p ->
        (p.contentOrNull ?: p.longOrNull?.toString())?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.vero(nome: String): Boolean = primitivo(nome)?.booleanOrNull ?: false
}
