package it.miotreno.core.fonti

import it.miotreno.core.citta.TipoTratto
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Una stazione nel motore orari di lefrecce.it (id numerico, es. 830008409 = Roma Termini). */
data class LocalitaLeFrecce(
    val id: Long,
    val nome: String,
    /** "Roma (tutte le stazioni)" e simili. */
    val multistazione: Boolean,
)

/** Un treno dentro una soluzione di viaggio. */
@Serializable
data class Tappa(
    val origine: String,
    val destinazione: String,
    val partenzaMs: Long,
    val arrivoMs: Long,
    /** Ora già scritta in ora italiana, es. "17:40". */
    val partenza: String,
    val arrivo: String,
    /** Sigla della categoria, es. "FR", "REG". */
    val sigla: String,
    /** Categoria per esteso, es. "Frecciarossa". */
    val categoria: String,
    /** Numero del treno, se c'è (i bus a volte non l'hanno). */
    val numero: Int?,
    /**
     * Minuti a piedi prima di salire, dalla stazione d'arrivo del treno prima (o dalla partenza del viaggio) a
     * [origine]: solo nelle soluzioni calcolate sul telefono, quando la ferrovia del posto ha la sua stazione
     * accanto («Napoli P. Garibaldi» per Napoli Centrale).
     */
    val piediPrimaMinuti: Int? = null,
    /** Minuti a piedi dopo l'ultimo treno, da [destinazione] all'arrivo del viaggio. */
    val piediDopoMinuti: Int? = null,
    /** L'orario di quel giorno non è ancora pubblicato dalla ferrovia: vale quello di un giorno uguale. */
    val indicativo: Boolean = false,
    /** Dall'orario sul telefono, ma di un'impresa che lefrecce.it conosce dal vivo: se lefrecce risponde vale quello che dice lei. */
    val suLefrecce: Boolean = false,
) {
    /** «FR 9524», «Regionale 3214»; senza numero («Mezzi urbani») solo il nome. */
    val nomeTreno: String
        get() {
            val nome = if (sigla in PER_ESTESO) NomiTreni.lungo(sigla) else sigla
            return if (numero != null) "$nome $numero" else nome
        }

    /** Un tratto in città fra due stazioni, con bus o metro: lefrecce dice solo quanto ci vuole. */
    val inCitta: Boolean get() = sigla == IN_CITTA

    companion object {
        /** La sigla di lefrecce per i mezzi urbani. */
        const val IN_CITTA = "UB"

        /** Le sigle che nessuno legge: queste si scrivono per esteso. */
        private val PER_ESTESO = setOf("REG", IN_CITTA)
    }
}

/** Una soluzione di viaggio, anche con cambi. */
@Serializable
data class Soluzione(
    val origine: String,
    val destinazione: String,
    val partenzaMs: Long,
    val arrivoMs: Long,
    val partenza: String,
    val arrivo: String,
    /** Come la scrive lefrecce, es. "3h 10min". */
    val durata: String,
    val tratte: List<Tappa>,
    /** Prezzo base in centesimi, se in vendita. */
    val prezzoCentesimi: Int?,
    /** "SALEABLE", "NOT_AVAILABLE"… */
    val stato: String,
    /** «Porta a porta»: la strada fino alla stazione e quella dopo. Senza treni, tutto il viaggio in città è in [prima]. */
    val prima: List<TrattoUrbano> = emptyList(),
    val dopo: List<TrattoUrbano> = emptyList(),
    /** «Passando per»: ci si ferma dopo questi treni (1 = dopo il primo). */
    val sosta: Int? = null,
) {
    /** I cambi fra un treno e l'altro (la tappa scelta non è un cambio); senza treni, fra un mezzo della città e l'altro. */
    val cambi: Int get() = ((if (tratte.isEmpty()) prima.count { it.tipo == TipoTratto.MEZZO } else tratte.size) - if (sosta == null) 1 else 2).coerceAtLeast(0)

    /** Si apre come viaggio a più tratti, non come la corsa di un treno solo. */
    val aTratti: Boolean get() = tratte.size > 1 || prima.isNotEmpty() || dopo.isNotEmpty()
    val durataMinuti: Int get() = ((arrivoMs - partenzaMs) / 60_000L).toInt()

    /** Con un pezzo da fare con le mappe [durataMinuti] è solo quella del treno: per dire qual è il più veloce si stima anche la strada. */
    val durataStimata: Int get() = durataMinuti + (prima + dopo).filter { it.tipo == TipoTratto.MAPPE }.sumOf { it.minutiStimati }

    /** C'è un pezzo di strada di cui non si sa la durata. */
    val conMappe: Boolean get() = (prima + dopo).any { it.tipo == TipoTratto.MAPPE }
}

/**
 * Le partenze di una tratta: quelle che cominciano con un pezzo in città («Mezzi urbani», senza orario vero) restano solo se
 * non c'è altro. In Pianifica invece si vedono, con il loro cambio.
 */
internal fun List<Soluzione>.colTreno(): List<Soluzione> = filterNot { it.tratte.firstOrNull()?.inCitta == true }.ifEmpty { this }

/**
 * Il motore orari del sito Trenitalia (lefrecce.it), per i viaggi con cambio.
 * Le richieste partono dal dispositivo, come dal sito.
 */
class LeFrecce(
    private val client: HttpClient,
) {
    /** Per Swift, che non vede i valori predefiniti dei parametri. */
    constructor() : this(creaClientHttp())

    private val base = "https://www.lefrecce.it/Channels.Website.BFF.WEB/website"

    @Throws(Exception::class)
    suspend fun cercaLocalita(nome: String): List<LocalitaLeFrecce> {
        if (nome.trim().length < 2) return emptyList()
        val testo = richiesta("/locations/search?name=" + ViaggiaTreno.codificaPercorso(nome.trim()) + "&limit=10", null)
        return InterpreteLeFrecce.localita(testo)
    }

    /**
     * L'id lefrecce di una stazione ViaggiaTreno: "S08409" → 830008409, verificato con la ricerca per nome;
     * se il codice non torna, la stazione con il nome più simile. Si cerca una volta sola e resta in memoria.
     */
    @Throws(Exception::class)
    suspend fun idDi(stazione: Stazione): Long? {
        val chiave = stazione.codice + "|" + stazione.nome
        memoria.withLock { ids[chiave] }?.let { return it }
        val trovate = try {
            cercaLocalita(stazione.nomeBello)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return idDaCodice(stazione.codice)
        }
        val id = scegliId(stazione, trovate)
        if (id != null) memoria.withLock { ids[chiave] = id }
        return id
    }

    private val memoria = Mutex()
    private val ids = mutableMapOf<String, Long>()

    private fun scegliId(stazione: Stazione, trovate: List<LocalitaLeFrecce>): Long? {
        val daCodice = idDaCodice(stazione.codice)
        if (daCodice != null && trovate.any { it.id == daCodice }) return daCodice
        val singole = trovate.filter { !it.multistazione }.ifEmpty { trovate }
        val migliore = singole.maxByOrNull { somiglianza(stazione.nome, it.nome) }
        // Senza il codice il nome deve essere proprio quello: una stazione sbagliata è peggio di nessuna.
        if (migliore != null && somiglianza(stazione.nome, migliore.nome) > (if (daCodice == null) 0.9 else 0.75)) return migliore.id
        return daCodice
    }

    @Throws(Exception::class)
    suspend fun soluzioni(idDa: Long, idA: Long, quandoMs: Long): List<Soluzione> {
        val d = OraRoma.daEpoch(quandoMs)
        val due = { n: Int -> if (n < 10) "0$n" else n.toString() }
        val corpo = buildJsonObject {
            put("departureLocationId", idDa)
            put("arrivalLocationId", idA)
            put("departureTime", "${d.anno}-${due(d.mese)}-${due(d.giorno)}T${due(d.ora)}:${due(d.minuto)}:00.000")
            put("adults", 1)
            put("children", 0)
            putJsonObject("criteria") {
                put("frecceOnly", false)
                put("regionalOnly", false)
                put("intercityOnly", false)
                put("tourismOnly", false)
                put("noChanges", false)
                put("order", "DEPARTURE_DATE")
                put("offset", 0)
                put("limit", 10)
            }
            putJsonObject("advancedSearchRequest") {
                put("bestFare", false)
                put("bikeFilter", false)
            }
        }
        return InterpreteLeFrecce.soluzioni(richiesta("/ticket/solutions", corpo.toString()))
    }

    private suspend fun richiesta(percorso: String, corpo: String?): String {
        try {
            val risposta = if (corpo == null) {
                client.get(base + percorso) { intestazioni() }
            } else {
                client.post(base + percorso) {
                    intestazioni()
                    contentType(ContentType.Application.Json)
                    setBody(corpo)
                }
            }
            val codice = risposta.status.value
            if (codice !in 200..299) throw ErroreFonte("lefrecce risponde $codice a $percorso")
            return risposta.bodyAsText().also {
                if (nonSonoDati(it)) throw ErroreFonte("lefrecce risponde con una pagina a $percorso")
                SaluteFonti.segna(SaluteFonti.LEFRECCE, true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroreFonte) {
            SaluteFonti.segna(SaluteFonti.LEFRECCE, false)
            throw e
        } catch (e: Throwable) {
            SaluteFonti.segna(SaluteFonti.LEFRECCE, false)
            throw ErroreFonte("lefrecce non raggiungibile: ${e.message}", e)
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.intestazioni() {
        header("Accept", "application/json")
        header("Accept-Language", "it-IT,it;q=0.9")
        header("Origin", "https://www.lefrecce.it")
        header("Referer", "https://www.lefrecce.it/")
    }

    companion object {
        fun idDaCodice(codice: String): Long? {
            if (codice.length != 6 || codice[0] != 'S') return null
            val numero = codice.substring(1).toLongOrNull() ?: return null
            return 830_000_000L + numero
        }

        /** Somiglianza tra due nomi di stazione (0–1), ignorando maiuscole, accenti, spazi e punteggiatura. */
        fun somiglianza(a: String, b: String): Double {
            val x = compatta(a)
            val y = compatta(b)
            if (x.isEmpty() || y.isEmpty()) return 0.0
            if (x == y) return 1.0
            val distanza = levenshtein(x, y)
            return 1.0 - distanza.toDouble() / maxOf(x.length, y.length)
        }

        /** Anche senza accenti: «Forlì» (lefrecce) e «FORLI'» (ViaggiaTreno) sono la stessa stazione. */
        private fun compatta(s: String) = s.lowercase().filter { it.isLetterOrDigit() }.map { SENZA_ACCENTI[it] ?: it }.joinToString("")

        private val SENZA_ACCENTI = mapOf('à' to 'a', 'á' to 'a', 'ä' to 'a', 'è' to 'e', 'é' to 'e', 'ì' to 'i', 'í' to 'i', 'ò' to 'o', 'ó' to 'o', 'ö' to 'o', 'ù' to 'u', 'ú' to 'u', 'ü' to 'u')

        private fun levenshtein(a: String, b: String): Int {
            var prima = IntArray(b.length + 1) { it }
            var ora = IntArray(b.length + 1)
            for (i in 1..a.length) {
                ora[0] = i
                for (j in 1..b.length) {
                    val costo = if (a[i - 1] == b[j - 1]) 0 else 1
                    ora[j] = minOf(ora[j - 1] + 1, prima[j] + 1, prima[j - 1] + costo)
                }
                val t = prima
                prima = ora
                ora = t
            }
            return prima[b.length]
        }
    }
}

/** Legge le risposte di lefrecce.it, saltando ciò che non capisce. */
object InterpreteLeFrecce {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun localita(testo: String): List<LocalitaLeFrecce> {
        val radice = analizza(testo) as? JsonArray ?: return emptyList()
        return radice.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.lungo("id") ?: return@mapNotNull null
            LocalitaLeFrecce(id, o.testo("name") ?: o.testo("displayName") ?: "", o.vero("multistation"))
        }
    }

    fun soluzioni(testo: String): List<Soluzione> {
        val radice = analizza(testo) as? JsonObject ?: return emptyList()
        val elenco = radice["solutions"] as? JsonArray ?: return emptyList()
        return elenco.mapNotNull { e ->
            val s = (e as? JsonObject)?.get("solution") as? JsonObject ?: return@mapNotNull null
            // Tutto in città con «mezzi urbani» senza numero né fermate: non è una partenza che si possa aspettare.
            soluzione(s)?.takeIf { x -> x.tratte.isEmpty() || !x.tratte.all { it.inCitta } }
        }.sortedBy { it.partenzaMs }
    }

    private fun soluzione(s: JsonObject): Soluzione? {
        val partenzaTesto = s.testo("departureTime") ?: return null
        val arrivoTesto = s.testo("arrivalTime") ?: return null
        val partenzaMs = istante(partenzaTesto) ?: return null
        val arrivoMs = istante(arrivoTesto) ?: return null
        val origine = s.testo("origin") ?: ""
        val destinazione = s.testo("destination") ?: ""
        val nodi = (s["nodes"] as? JsonArray).orEmpty().mapNotNull { n ->
            val o = n as? JsonObject ?: return@mapNotNull null
            tratta(o, o["train"] as? JsonObject)
        }
        val tratte = nodi.ifEmpty {
            // Senza "nodes" c'è solo l'elenco dei treni: una tratta per il primo, con gli orari della soluzione.
            val treno = (s["trains"] as? JsonArray)?.firstOrNull() as? JsonObject
            listOfNotNull(
                treno?.let {
                    Tappa(
                        origine, destinazione, partenzaMs, arrivoMs, oraDa(partenzaTesto), oraDa(arrivoTesto),
                        sigla(it), it.testo("trainCategory") ?: "", it.testo("name")?.trim()?.toIntOrNull(),
                    )
                },
            )
        }
        val prezzo = (s["price"] as? JsonObject)?.let { p ->
            p.primitivo("amount")?.doubleOrNull?.let { (it * 100 + 0.5).toInt() }
        }
        return Soluzione(
            origine = origine,
            destinazione = destinazione,
            partenzaMs = partenzaMs,
            arrivoMs = arrivoMs,
            partenza = oraDa(partenzaTesto),
            arrivo = oraDa(arrivoTesto),
            durata = s.testo("duration") ?: "",
            tratte = tratte,
            prezzoCentesimi = prezzo,
            stato = s.testo("status") ?: "",
        )
    }

    private fun tratta(n: JsonObject, treno: JsonObject?): Tappa? {
        val p = n.testo("departureTime") ?: return null
        val a = n.testo("arrivalTime") ?: return null
        return Tappa(
            origine = n.testo("origin") ?: "",
            destinazione = n.testo("destination") ?: "",
            partenzaMs = istante(p) ?: return null,
            arrivoMs = istante(a) ?: return null,
            partenza = oraDa(p),
            arrivo = oraDa(a),
            sigla = treno?.let { sigla(it) } ?: "",
            categoria = treno?.testo("trainCategory") ?: "",
            numero = treno?.testo("name")?.trim()?.toIntOrNull(),
        )
    }

    /** Per lefrecce i Regionali sono «RE», che per ViaggiaTreno (e per tutti) sono i RegioExpress: vale la categoria. */
    private fun sigla(treno: JsonObject): String {
        val s = (treno.testo("acronym") ?: treno.testo("denomination") ?: treno.testo("trainCategory") ?: "").trim().uppercase()
        return if (s == "RE" && treno.testo("trainCategory")?.trim().equals("regionale", ignoreCase = true)) "REG" else s
    }

    /** "2026-12-02T17:40:00.000+01:00" → "17:40" (l'ora è già quella italiana). */
    fun oraDa(testo: String): String {
        val t = testo.indexOf('T')
        if (t < 0 || testo.length < t + 6) return ""
        val ore = testo.substring(t + 1, t + 3).toIntOrNull() ?: return ""
        return "$ore:${testo.substring(t + 4, t + 6)}"
    }

    /** ISO 8601 con o senza fuso ("Z", "+01:00"); senza fuso si intende ora italiana. */
    fun istante(testo: String): Long? {
        val r = Regex("""^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?(Z|[+-]\d{2}:?\d{2})?""")
        val m = r.find(testo.trim()) ?: return null
        val g = m.groupValues
        val anno = g[1].toInt()
        val mese = g[2].toInt()
        val giorno = g[3].toInt()
        val ora = g[4].toInt()
        val minuto = g[5].toInt()
        val secondo = g[6].ifEmpty { "0" }.toInt()
        val fuso = g[7]
        if (fuso.isEmpty()) return OraRoma.aEpoch(anno, mese, giorno, ora, minuto) + secondo * 1000L
        val locale = OraRoma.giorniDaData(anno, mese, giorno) * 86_400_000L +
            ora * 3_600_000L + minuto * 60_000L + secondo * 1000L
        if (fuso == "Z") return locale
        val segno = if (fuso[0] == '-') -1 else 1
        val cifre = fuso.substring(1).replace(":", "")
        val scarto = cifre.substring(0, 2).toInt() * 60 + cifre.substring(2, 4).toInt()
        return locale - segno * scarto * 60_000L
    }

    private fun analizza(testo: String): JsonElement? =
        if (testo.isBlank()) null else runCatching { json.parseToJsonElement(testo) }.getOrNull()

    private fun JsonObject.primitivo(nome: String): JsonPrimitive? {
        val v = this[nome]
        return if (v == null || v is JsonNull) null else v as? JsonPrimitive
    }

    private fun JsonObject.testo(nome: String): String? = primitivo(nome)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.lungo(nome: String): Long? {
        val p = primitivo(nome) ?: return null
        return p.longOrNull ?: p.doubleOrNull?.toLong() ?: p.contentOrNull?.trim()?.toLongOrNull()
    }

    private fun JsonObject.vero(nome: String): Boolean {
        val p = primitivo(nome) ?: return false
        return p.booleanOrNull ?: false
    }
}
