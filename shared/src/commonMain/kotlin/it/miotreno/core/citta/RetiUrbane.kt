package it.miotreno.core.citta

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import it.miotreno.core.orario.AggiornamentoOrario
import it.miotreno.core.orario.Sha256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile

/** I pacchetti delle città: quelli dentro l'app e quelli scaricati dopo, in una cartella fuori dal backup. */
interface ArchivioCitta {
    /** Il file [nome] («roma.bin», «indice.json») messo nell'app dalla CI. */
    fun dallApp(nome: String): ByteArray?

    fun scaricato(nome: String): ByteArray?

    fun salva(nome: String, dati: ByteArray): Boolean
}

/** Una città dell'indice (tools/citta/costruisci_citta.py). */
@Serializable
data class VoceCitta(
    val id: String,
    val nome: String,
    val byte: Int = 0,
    val sha256: String = "",
    val primo: String = "",
    /** Sud, nord, ovest, est. */
    val riquadro: List<Double> = emptyList(),
    val aziende: List<String> = emptyList(),
    val attribuzioni: List<String> = emptyList(),
    /** Manca un pezzo della rete (a Catania la metropolitana). */
    val parziale: Boolean = false,
)

@Serializable
private data class IndiceCitta(
    val formato: String,
    val citta: List<VoceCitta>,
    /**
     * Le città che hanno mezzi loro, di cui non c'è l'orario: latitudine, longitudine e chilometri. Lì passa solo qualche corsa
     * extraurbana di un'altra rete, e proporla come se fosse tutto farebbe aspettare un'ora un bus inutile.
     */
    val fuori: List<List<Double>> = emptyList(),
    /** I nomi di quelle città. */
    val mancano: List<String> = emptyList(),
)

/** Le reti delle città: sceglie quella di un punto, la apre quando serve e, una volta a settimana, aggiorna quelle usate. */
class RetiUrbane(private val archivio: ArchivioCitta) {
    private val blocco = Mutex()
    private val aperte = LinkedHashMap<String, CercaUrbana>()

    /** Chiamata quando si usa una città nuova: l'app può guardare subito se c'è un orario più fresco di quello che ha dentro. */
    @Volatile
    var cittaNuova: (() -> Unit)? = null

    /** Le città dentro l'app; vuoto se l'app non ha i pacchetti nel formato giusto. */
    val citta: List<VoceCitta> get() = dentro?.citta.orEmpty()

    /** Le città grandi di cui nessuno pubblica l'orario: lì «Porta a porta» va a piedi. */
    val mancano: List<String> get() = dentro?.mancano.orEmpty()

    private val dentro: IndiceCitta? by lazy { indice(archivio.dallApp(INDICE)?.decodeToString()) }

    /** Le città di cui si è già usato l'orario: solo queste si aggiornano. */
    private fun usate(): Set<String> = archivio.scaricato(USATE)?.decodeToString().orEmpty().split(' ').filter { it.isNotEmpty() }.toSet()

    /** La rete della città in cui si trova [punto]: quella con più fermate lì intorno; null dove non ci sono orari. */
    suspend fun per(punto: Punto): CercaUrbana? = blocco.withLock {
        var migliore: CercaUrbana? = null
        var quante = 0
        var id = ""
        if (dentro?.fuori.orEmpty().any { it.size == 3 && ReteUrbana.metri(punto, Punto(it[0], it[1])) <= it[2] * 1000 }) return@withLock null
        for (c in citta) {
            if (c.riquadro.size != 4 || punto.latitudine < c.riquadro[0] - ORLO || punto.latitudine > c.riquadro[1] + ORLO) continue
            if (punto.longitudine < c.riquadro[2] - ORLO || punto.longitudine > c.riquadro[3] + ORLO) continue
            val r = apri(c) ?: continue
            val n = r.rete.vicine(punto, VICINO_METRI).size
            if (n > quante) {
                migliore = r
                quante = n
                id = c.id
            }
        }
        if (migliore != null && id !in usate()) {
            archivio.salva(USATE, (usate() + id).joinToString(" ").encodeToByteArray())
            cittaNuova?.invoke()
        }
        migliore
    }

    private fun apri(c: VoceCitta): CercaUrbana? {
        aperte.remove(c.id)?.let {
            aperte[c.id] = it
            return it
        }
        // Quello scaricato vale se è più nuovo di quello dentro l'app.
        val nuova = archivio.scaricato("${c.id}.json")?.let { voce(it.decodeToString()) }?.takeIf { it.primo > c.primo }
        val rete = nuova?.let { archivio.scaricato("${c.id}.bin") }?.let { ReteUrbana.leggi(it) }
            ?: archivio.dallApp("${c.id}.bin")?.let { ReteUrbana.leggi(it) } ?: return null
        val cerca = CercaUrbana(rete)
        aperte[c.id] = cerca
        while (aperte.size > MASSIMO_APERTE) aperte.remove(aperte.keys.first())
        return cerca
    }

    /**
     * Scarica da GitHub (ramo dati-citta, cartella del formato) gli orari nuovi delle città usate. Vale solo un file con la
     * lunghezza e l'impronta dell'indice, che si legge. Falso se GitHub non risponde.
     */
    @Throws(Exception::class)
    suspend fun aggiorna(client: HttpClient, indirizzo: String = INDIRIZZO): Boolean {
        val usate = blocco.withLock { usate() }
        if (usate.isEmpty()) return true
        val nuove = scarica(client, indirizzo + INDICE) { it.decodeToString() }?.let { indice(it)?.citta } ?: return false
        for (c in nuove) {
            if (c.id !in usate || c.byte !in 1..MASSIMO_BYTE) continue
            val attuale = blocco.withLock {
                maxOf(citta.firstOrNull { it.id == c.id }?.primo.orEmpty(), archivio.scaricato("${c.id}.json")?.let { voce(it.decodeToString()) }?.primo.orEmpty())
            }
            if (c.primo <= attuale) continue
            val dati = scarica(client, indirizzo + c.id + ".bin") { it } ?: return false
            if (dati.size != c.byte || Sha256.esadecimale(dati) != c.sha256.lowercase() || ReteUrbana.leggi(dati) == null) continue
            blocco.withLock {
                if (archivio.salva("${c.id}.bin", dati) && archivio.salva("${c.id}.json", formato.encodeToString(VoceCitta.serializer(), c).encodeToByteArray())) aperte.remove(c.id)
            }
        }
        return true
    }

    /** Per Swift, che non ha un client Ktor. */
    @Throws(Exception::class)
    suspend fun aggiorna(): Boolean {
        val client = AggiornamentoOrario.client()
        return try {
            aggiorna(client, INDIRIZZO)
        } finally {
            client.close()
        }
    }

    private suspend fun <T> scarica(client: HttpClient, url: String, leggi: (ByteArray) -> T): T? = try {
        client.get(url).let { if (it.status.isSuccess()) leggi(it.readRawBytes()) else null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun indice(testo: String?): IndiceCitta? = testo?.let {
        runCatching { formato.decodeFromString(IndiceCitta.serializer(), it) }.getOrNull()?.takeIf { i -> i.formato == ReteUrbana.FORMATO }
    }

    private fun voce(testo: String): VoceCitta? = runCatching { formato.decodeFromString(VoceCitta.serializer(), testo) }.getOrNull()

    companion object {
        const val INDIRIZZO = "https://raw.githubusercontent.com/fz1101hub/Mio-Treno-Binario/dati-citta/MTU2/"
        private const val INDICE = "indice.json"
        private const val USATE = "usate.txt"
        private const val MASSIMO_BYTE = 5 * 1024 * 1024
        private const val MASSIMO_APERTE = 3
        private const val VICINO_METRI = 1_200.0

        /** Circa un chilometro intorno al riquadro. */
        private const val ORLO = 0.01
        private val formato = Json { ignoreUnknownKeys = true }
    }
}
