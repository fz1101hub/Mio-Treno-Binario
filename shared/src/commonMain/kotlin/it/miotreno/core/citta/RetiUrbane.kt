package it.miotreno.core.citta

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import it.miotreno.core.orario.AggiornamentoOrario
import it.miotreno.core.orario.Sha256
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile
import kotlin.math.floor

/** Gli orari delle città: l'elenco dentro l'app e i pacchetti scaricati, in una cartella fuori dal backup. */
interface ArchivioCitta {
    /** Il file [nome] messo nell'app dalla CI: «indice.json». */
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
    /**
     * Quante fermate ci sono in ogni casella di [CELLA] gradi: per ogni riga, le righe dalla precedente e quante caselle ha, poi per
     * ognuna le colonne dalla precedente e le fermate. Così si sceglie la città senza scaricarle.
     */
    val celle: List<Int> = emptyList(),
    /** Dov'è, per gli scioperi dei suoi mezzi: «Lombardia», e le province. */
    val regione: String = "",
    val province: List<String> = emptyList(),
    /** Dove l'azienda dice anche dove sono i mezzi: il file con i nomi che linee e fermate hanno nei suoi flussi. */
    val vivo: FileVivo? = null,
) {
    /** Le fermate nelle nove caselle intorno a [punto]; uno se l'elenco è di prima delle caselle e il punto è nel riquadro. */
    internal fun fermateVicine(punto: Punto): Int {
        if (riquadro.size != 4 || punto.latitudine < riquadro[0] - ORLO || punto.latitudine > riquadro[1] + ORLO) return 0
        if (punto.longitudine < riquadro[2] - ORLO || punto.longitudine > riquadro[3] + ORLO) return 0
        if (celle.isEmpty()) return 1
        val r = floor(punto.latitudine / CELLA).toInt()
        val c = floor(punto.longitudine / CELLA).toInt()
        var i = 0
        var riga = 0
        var n = 0
        while (i + 1 < celle.size) {
            riga += celle[i]
            val quante = celle[i + 1]
            i += 2
            var colonna = 0
            repeat(quante) {
                if (i + 1 >= celle.size) return n
                colonna += celle[i]
                if (riga in r - 1..r + 1 && colonna in c - 1..c + 1) n += celle[i + 1]
                i += 2
            }
        }
        return n
    }

    companion object {
        /** Come in costruisci_citta.py. */
        private const val CELLA = 0.02

        /** Intorno al riquadro, quanto una casella. */
        private const val ORLO = 0.02
    }
}

@Serializable
data class FileVivo(val byte: Int, val sha256: String)

@Serializable
private data class IndiceCitta(
    val formato: String,
    /** Il giorno in cui è stato fatto. */
    val data: String = "",
    val citta: List<VoceCitta>,
    /**
     * Le città che hanno mezzi loro, di cui non c'è l'orario: latitudine, longitudine e chilometri. Lì passa solo qualche corsa
     * extraurbana di un'altra rete, e proporla come se fosse tutto farebbe aspettare un'ora un bus inutile.
     */
    val fuori: List<List<Double>> = emptyList(),
    /** I nomi di quelle città. */
    val mancano: List<String> = emptyList(),
)

/**
 * Le reti delle città: sceglie quella di un punto e la apre quando serve. Nell'app c'è solo l'elenco: gli orari di una città si
 * scaricano da GitHub la prima volta che si usa (al massimo mezzo megabyte) e poi restano sul telefono, aggiornati una volta a
 * settimana.
 */
class RetiUrbane internal constructor(private val archivio: ArchivioCitta, private val indirizzo: String, private val cliente: () -> HttpClient) {
    constructor(archivio: ArchivioCitta) : this(archivio, INDIRIZZO, ::clientBreve)

    private val blocco = Mutex()
    private val aperte = LinkedHashMap<String, CercaUrbana>()

    /** I ritardi veri, nelle città che li danno. */
    val diretta: FonteDiretta = FonteDiretta(cliente)

    /** Quello dentro l'app o quello arrivato con l'ultimo scaricamento, il più nuovo. */
    @Volatile
    private var elencoInUso: IndiceCitta? = null
    private val elenco: IndiceCitta?
        get() = elencoInUso ?: listOf(archivio.dallApp(INDICE), archivio.scaricato(INDICE)).mapNotNull { indice(it?.decodeToString()) }.maxByOrNull { it.data }?.also { elencoInUso = it }

    /** Quando si è scaricato l'elenco, e quando GitHub non ha risposto. */
    private var elencoMs = 0L

    @Volatile
    private var fallitoMs = 0L

    /** Chi tocca «Riprova» non aspetta il minuto di [conRete]. */
    fun riprova() {
        fallitoMs = 0L
    }

    /** Le città che servivano e non si sono potute scaricare: senza rete lì si va a piedi e con le mappe. Le azzera chi comincia una ricerca. */
    @Volatile
    var nonScaricate: Set<String> = emptySet()
        internal set

    /** Le città che hanno un orario; vuoto se l'app non ha l'elenco nel formato giusto. */
    val citta: List<VoceCitta> get() = elenco?.citta.orEmpty()

    /** Le città grandi di cui nessuno pubblica l'orario: lì «Porta a porta» va a piedi. */
    val mancano: List<String> get() = elenco?.mancano.orEmpty()

    /** Le città di cui si è già usato l'orario: solo queste si aggiornano. */
    private fun usate(): Set<String> = archivio.scaricato(USATE)?.decodeToString().orEmpty().split(' ').filter { it.isNotEmpty() }.toSet()

    /** Le città di cui si è già usato l'orario, per avvisare dei loro scioperi. */
    val cittaUsate: List<VoceCitta> get() = usate().let { u -> citta.filter { it.id in u } }

    /** La rete della città in cui si trova [punto]: quella con più fermate lì intorno; null dove non ci sono orari, o se non si possono scaricare. */
    suspend fun per(punto: Punto): CercaUrbana? = blocco.withLock {
        var vicine = vicine(punto)
        // Una città aggiunta dopo questa versione dell'app: dove non c'è niente si guarda l'elenco di adesso, una volta al giorno.
        if (vicine.isEmpty() && adessoMs() - elencoMs > GIORNO_MS && conRete { nuovoElenco(it, indirizzo) } != null) vicine = vicine(punto)
        val (scelta, rete) = vicine.mapNotNull { c -> (apri(c) ?: scaricaCitta(c))?.let { c to it } }
            .maxByOrNull { (_, r) -> r.rete.vicine(punto, VICINO_METRI).size }?.takeIf { (_, r) -> r.rete.vicine(punto, VICINO_METRI).isNotEmpty() } ?: return@withLock null
        if (scelta.id !in usate()) archivio.salva(USATE, (usate() + scelta.id).joinToString(" ").encodeToByteArray())
        rete
    }

    /** Le reti già sul telefono, per cercare una fermata senza sapere dove si è: quelle aperte, o le prime usate. */
    suspend fun aperteOUsate(): List<CercaUrbana> = blocco.withLock {
        aperte.values.toList().ifEmpty { usate().take(MASSIMO_APERTE).mapNotNull { id -> citta.firstOrNull { it.id == id }?.let(::apri) } }
    }

    /** Le città con più fermate intorno a [punto], secondo l'elenco: quasi sempre una; al confine fra due reti, tutte e due. */
    private fun vicine(punto: Punto): List<VoceCitta> {
        val e = elenco ?: return emptyList()
        if (e.fuori.any { it.size == 3 && ReteUrbana.metri(punto, Punto(it[0], it[1])) <= it[2] * 1000 }) return emptyList()
        val fermate = e.citta.map { it to it.fermateVicine(punto) }.filter { it.second > 0 }
        val piu = fermate.maxOfOrNull { it.second } ?: return emptyList()
        return fermate.filter { it.second * 2 >= piu }.sortedByDescending { it.second }.map { it.first }
    }

    private fun apri(c: VoceCitta): CercaUrbana? {
        aperte.remove(c.id)?.let {
            aperte[c.id] = it
            return it
        }
        // Quello scaricato vale se è più nuovo di quello dentro l'app, se c'è (solo nelle build di prova).
        val voce = scaricato(c.id)
        val scaricato = voce?.let { archivio.scaricato("${c.id}.bin") }?.let { ReteUrbana.leggi(it) }
        val rete = scaricato ?: archivio.dallApp("${c.id}.bin")?.let { ReteUrbana.leggi(it) } ?: return null
        val cerca = CercaUrbana(rete, scaricato?.let { r -> voce.vivo?.let { archivio.scaricato("${c.id}.vivo") }?.let { NomiVivi.leggi(it, r) } })
        aperte[c.id] = cerca
        while (aperte.size > MASSIMO_APERTE) aperte.remove(aperte.keys.first())
        return cerca
    }

    /** La voce del pacchetto già scaricato, o null. */
    private fun scaricato(id: String): VoceCitta? = archivio.scaricato("$id.json")?.let { voce(it.decodeToString()) }

    /** Gli orari di [c] presi adesso; null senza rete. */
    private suspend fun scaricaCitta(c: VoceCitta): CercaUrbana? {
        val presa = conRete { client ->
            // L'elenco dentro l'app può essere di mesi fa, e l'impronta non tornerebbe: vale quello di adesso.
            val oggi = if (adessoMs() - elencoMs < ELENCO_VALE_MS) elenco else nuovoElenco(client, indirizzo)
            oggi?.citta?.firstOrNull { it.id == c.id }?.takeIf { prendi(client, indirizzo, it) }
        }
        if (presa != null) return apri(presa)
        nonScaricate = nonScaricate + c.nome
        return null
    }

    /** Una richiesta a GitHub; se non riesce, per un minuto non si riprova: chi cerca un viaggio non deve aspettare ogni volta. */
    private suspend fun <T> conRete(richiesta: suspend (HttpClient) -> T?): T? {
        if (adessoMs() - fallitoMs < RIPROVA_MS) return null
        val client = cliente()
        val esito = try {
            richiesta(client)
        } finally {
            client.close()
        }
        if (esito == null) fallitoMs = adessoMs()
        return esito
    }

    private suspend fun nuovoElenco(client: HttpClient, indirizzo: String): IndiceCitta? {
        val dati = scarica(client, indirizzo + INDICE) { it } ?: return null
        val nuovo = indice(dati.decodeToString()) ?: return null
        elencoMs = adessoMs()
        if (nuovo.data >= elenco?.data.orEmpty()) {
            archivio.salva(INDICE, dati)
            elencoInUso = nuovo
        }
        return nuovo
    }

    /** Scarica e salva il pacchetto [c]: vale solo un file con la lunghezza e l'impronta dell'elenco, che si legge. */
    private suspend fun prendi(client: HttpClient, indirizzo: String, c: VoceCitta): Boolean {
        if (c.byte !in 1..MASSIMO_BYTE) return false
        val dati = scarica(client, indirizzo + c.id + ".bin") { it } ?: return false
        if (dati.size != c.byte || Sha256.esadecimale(dati) != c.sha256.lowercase() || ReteUrbana.leggi(dati) == null) return false
        // Senza i nomi per la diretta restano gli orari: si riprova al prossimo aggiornamento.
        val vivo = c.vivo?.takeIf { v ->
            val nomi = if (v.byte in 1..MASSIMO_BYTE) scarica(client, indirizzo + c.id + ".vivo") { it } else null
            nomi != null && nomi.size == v.byte && Sha256.esadecimale(nomi) == v.sha256.lowercase() && archivio.salva("${c.id}.vivo", nomi)
        }
        // Le caselle delle fermate servono solo nell'elenco.
        val voce = formato.encodeToString(VoceCitta.serializer(), c.copy(celle = emptyList(), vivo = vivo)).encodeToByteArray()
        if (!archivio.salva("${c.id}.bin", dati) || !archivio.salva("${c.id}.json", voce)) return false
        aperte.remove(c.id)
        return true
    }

    /** Scarica gli orari nuovi delle città usate. Falso se GitHub non risponde. */
    @Throws(Exception::class)
    suspend fun aggiorna(client: HttpClient, indirizzo: String = INDIRIZZO): Boolean {
        if (blocco.withLock { usate() }.isEmpty()) return true
        // A pezzi: intanto chi cerca un viaggio non aspetta.
        val nuove = blocco.withLock { nuovoElenco(client, indirizzo) }?.citta ?: return false
        var tutte = true
        for (c in nuove) blocco.withLock {
            if (c.id !in usate()) return@withLock
            val qui = scaricato(c.id)
            // Si riprende anche se la volta scorsa erano mancati solo i nomi per la diretta.
            val serve = c.primo > qui?.primo.orEmpty() || c.vivo != null && qui != null && qui.vivo == null
            if (serve && !prendi(client, indirizzo, c)) tutte = false
        }
        return tutte
    }

    /** Per Swift, che non ha un client Ktor. */
    @Throws(Exception::class)
    suspend fun aggiorna(): Boolean {
        val client = AggiornamentoOrario.client()
        return try {
            aggiorna(client, indirizzo)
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
        private const val RIPROVA_MS = 60_000L
        private const val ELENCO_VALE_MS = 3_600_000L
        private const val GIORNO_MS = 86_400_000L

        /** Chi cerca un viaggio aspetta: con una rete che non va si passa presto alle mappe. */
        private fun clientBreve(): HttpClient = HttpClient {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 6_000
                requestTimeoutMillis = 25_000
                socketTimeoutMillis = 8_000
            }
        }

        private val formato = Json { ignoreUnknownKeys = true }
    }
}
