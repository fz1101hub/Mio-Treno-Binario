package it.miotreno.core.sincro

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.orari.OrariSalvati
import it.miotreno.core.orari.OrarioSalvato
import it.miotreno.core.schermate.PaginaFunzioni
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.viaggi.DiarioViaggi
import it.miotreno.core.viaggi.Viaggio
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Marca temporale ibrida (HLC): ora del dispositivo + contatore + dispositivo.
 * L'ordine è totale, quindi due dispositivi scelgono sempre lo stesso vincitore.
 */
@Serializable
data class Marca(
    val ms: Long,
    val contatore: Int,
    val dispositivo: String,
) : Comparable<Marca> {
    override fun compareTo(other: Marca): Int = when {
        ms != other.ms -> ms.compareTo(other.ms)
        contatore != other.contatore -> contatore.compareTo(other.contatore)
        else -> dispositivo.compareTo(other.dispositivo)
    }
}

/** Un valore con la marca dell'ultima modifica. [valore] null = cancellato (resta come "lapide"). */
@Serializable
data class Voce(
    val valore: String?,
    val marca: Marca,
)

/**
 * Lo stato dei dati dell'utente come mappa chiave → voce. Si unisce voce per voce:
 * vince la modifica più recente (last-writer-wins). L'unione è commutativa, associativa
 * e idempotente: i dispositivi convergono qualunque sia l'ordine degli scambi.
 */
@Serializable
data class StatoSincronizzato(
    val voci: Map<String, Voce> = emptyMap(),
    /**
     * «Cancella tutto»: le voci con una marca fino a questa non ci sono più, qualunque dispositivo le abbia ancora. Una
     * marca sola, invece di un elenco di quello che c'era.
     */
    val azzerato: Marca? = null,
) {
    fun valore(chiave: String): String? = voci[chiave]?.valore

    /** Le chiavi vive (non cancellate) che iniziano con [prefisso]. */
    fun chiavi(prefisso: String): List<String> =
        voci.filter { (k, v) -> k.startsWith(prefisso) && v.valore != null }.keys.sorted()

    fun unisci(altro: StatoSincronizzato): StatoSincronizzato {
        val taglio = listOfNotNull(azzerato, altro.azzerato).maxOrNull()
        if (altro.voci.isEmpty() && taglio == azzerato) return this
        if (voci.isEmpty() && taglio == altro.azzerato) return altro
        val risultato = HashMap<String, Voce>(voci)
        for ((chiave, sua) in altro.voci) {
            val mia = risultato[chiave]
            if (mia == null || vince(sua, mia)) risultato[chiave] = sua
        }
        // La sveglia e le altre voci di un solo dispositivo restano a chi le ha.
        if (taglio != null) risultato.entries.removeAll { (chiave, voce) -> voce.marca <= taglio && chiave !in SOLO_QUI }
        return StatoSincronizzato(risultato, taglio)
    }

    /** Senza le voci che valgono solo su un dispositivo: è quello che si manda agli altri, e che si accetta da loro. */
    fun daCondividere(): StatoSincronizzato = copy(voci = voci.filterKeys { it !in SOLO_QUI })

    /** C'è qualcosa di nuovo per chi ha [altro]? Allora conviene rimandargli questo stato. */
    fun haQualcosaPer(altro: StatoSincronizzato): Boolean =
        (azzerato != null && (altro.azzerato == null || azzerato > altro.azzerato)) || daCondividere().voci.any { (chiave, voce) -> altro.voci[chiave].let { it == null || vince(voce, it) } }

    /**
     * Senza le cancellazioni ormai arrivate ovunque: servono solo a dire agli altri dispositivi che una voce non c'è più, e
     * dopo tre mesi non servono; quelle dei viaggi in programma, che scadono da soli, dopo uno.
     */
    fun senzaLapidiVecchie(adessoMs: Long): StatoSincronizzato {
        val tenute = voci.filterNot { (chiave, voce) ->
            voce.valore == null && voce.marca.ms < adessoMs - (if (chiave.startsWith(DatiUtente.AGENDA)) 30 else 90) * 86_400_000L
        }
        return if (tenute.size == voci.size) this else copy(voci = tenute)
    }

    /** La marca più recente: serve all'orologio per non restare indietro dopo un'unione. */
    fun marcaMassima(): Marca? = (voci.values.map { it.marca } + listOfNotNull(azzerato)).maxOrNull()

    companion object {
        /** Le voci «Solo su questo dispositivo»: la Sveglia, le altre funzioni che usano permessi e servizi del telefono, gli indirizzi. */
        private val SOLO_QUI: Set<String> by lazy { PaginaFunzioni.SOLO_QUI.map { DatiUtente.FUNZIONE + it.chiave }.toSet() + DatiUtente.SVEGLIA + DatiUtente.LUOGHI + DatiUtente.INDIRIZZO_CASA + DatiUtente.FINITO }

        /** [a] batte [b]? A parità di marca (non dovrebbe succedere) decide il valore, per restare deterministici. */
        fun vince(a: Voce, b: Voce): Boolean {
            val confronto = a.marca.compareTo(b.marca)
            if (confronto != 0) return confronto > 0
            return (a.valore ?: "") > (b.valore ?: "")
        }
    }
}

/** Orologio logico ibrido: non torna mai indietro, anche se l'ora del telefono viene spostata. */
class OrologioIbrido(
    private val dispositivo: String,
    private val muro: () -> Long = { adessoMs() },
) {
    private var ultimoMs = 0L
    private var contatore = 0

    fun prossima(): Marca {
        val m = muro()
        if (m > ultimoMs) {
            ultimoMs = m
            contatore = 0
        } else {
            contatore++
        }
        return Marca(ultimoMs, contatore, dispositivo)
    }

    fun osserva(marca: Marca) {
        if (marca.ms > ultimoMs) {
            ultimoMs = marca.ms
            contatore = marca.contatore
        } else if (marca.ms == ultimoMs && marca.contatore > contatore) {
            contatore = marca.contatore
        }
    }
}

/** Dove il registro salva i suoi dati sul dispositivo (file, UserDefaults…). */
interface Archivio {
    fun leggi(): String?
    fun scrivi(testo: String)
}

/** Archivio in memoria, per i test e le anteprime. */
class ArchivioInMemoria(private var contenuto: String? = null) : Archivio {
    override fun leggi(): String? = contenuto
    override fun scrivi(testo: String) {
        contenuto = testo
    }
}

/**
 * I dati dell'utente su questo dispositivo, pronti per essere sincronizzati.
 * Ogni modifica riceve una marca; [unisciDa] accoglie i dati di un altro dispositivo.
 */
class Registro(
    private val archivio: Archivio,
    dispositivo: String,
    private val muro: () -> Long,
) {
    /** Con l'orologio del dispositivo (e per Swift, che non vede i valori predefiniti). */
    constructor(archivio: Archivio, dispositivo: String) : this(archivio, dispositivo, { adessoMs() })

    private val orologio = OrologioIbrido(dispositivo, muro)
    private val ascoltatori = mutableListOf<(StatoSincronizzato) -> Unit>()

    /** Il file dei dati c'era ma non si leggeva: [CopieSicurezza] rimette l'ultima copia buona. */
    var rovinato: Boolean = false
        private set

    var stato: StatoSincronizzato = carica()
        private set

    init {
        stato.marcaMassima()?.let { orologio.osserva(it) }
    }

    fun valore(chiave: String): String? = stato.valore(chiave)

    fun imposta(chiave: String, valore: String?) {
        val attuale = stato.voci[chiave]
        if (attuale == null && valore == null) return
        if (attuale != null && attuale.valore == valore) return
        val nuovo = stato.voci.toMutableMap()
        nuovo[chiave] = Voce(valore, orologio.prossima())
        aggiorna(stato.copy(voci = nuovo))
    }

    fun cancella(chiave: String) = imposta(chiave, null)

    /**
     * «Cancella tutto» (Privacy e dati): qui non resta niente, nemmeno l'elenco di quello che c'era; gli altri dispositivi,
     * quando ricevono [StatoSincronizzato.azzerato], cancellano anche loro.
     */
    fun cancellaTutto() {
        if (stato.voci.isEmpty()) return
        aggiorna(StatoSincronizzato(emptyMap(), orologio.prossima()))
    }

    /** I dati di una copia al posto di un file che non si leggeva più. */
    internal fun recupera(copia: StatoSincronizzato) {
        rovinato = false
        copia.marcaMassima()?.let { orologio.osserva(it) }
        aggiorna(copia)
    }

    /** Unisce i dati di un altro dispositivo (JSON di [esporta]). Restituisce true se è cambiato qualcosa. */
    fun unisciDa(json: String): Boolean {
        val altro = runCatching { formato.decodeFromString<StatoSincronizzato>(json) }.getOrNull() ?: return false
        return unisci(altro) == EsitoUnione.UNITI
    }

    /** Quello che si manda agli altri dispositivi (iCloud, orologio). */
    fun esporta(): String = formato.encodeToString(stato.daCondividere())

    /** Dopo aver unito [json], c'è qualcosa che chi l'ha mandato non ha ancora? Allora conviene rispondere con [esporta]. */
    fun haQualcosaPer(json: String): Boolean =
        runCatching { formato.decodeFromString<StatoSincronizzato>(json) }.getOrNull()?.let { stato.haQualcosaPer(it) } ?: true

    /** Il file da passare a mano a un altro telefono (Allinea), riconoscibile come file di Mio Treno. */
    fun esportaFile(): String = formato.encodeToString(FileMioTreno(APP, VERSIONE_FILE, stato.daCondividere().copy(azzerato = null)))

    /**
     * «Esporta tutti i dati»: anche i viaggi fatti, gli orari salvati, il registro dei [preferiti] e quello che vale solo qui. Si
     * reimporta come il file di Allinea (Registro, diario, orari e registro dei preferiti prendono ognuno il suo pezzo).
     */
    fun esportaTutto(diario: DiarioViaggi, orari: OrariSalvati, preferiti: String): String =
        formato.encodeToString(FileMioTreno(APP, VERSIONE_FILE, stato.copy(azzerato = null), diario.tutti(), orari.tutti(), preferiti))

    /** Unisce un file creato da [esportaFile], anche da un'altra piattaforma. */
    fun unisciDaFile(testo: String): EsitoUnione {
        val file = file(testo) ?: return EsitoUnione.NON_VALIDO
        val esito = unisciAMano(file.stato)
        // Quello che vale solo su un telefono (la sveglia, la vista semplice) c'è solo in «Esporta tutti i dati»: serve a chi cambia
        // telefono, e non tocca quello che qui è già scelto.
        val soloSuo = file.stato.voci.filter { (chiave, voce) -> voce.valore != null && chiave !in file.stato.daCondividere().voci && stato.valore(chiave) == null }
        if (soloSuo.isEmpty()) return esito
        aggiorna(stato.copy(voci = stato.voci + soloSuo.mapValues { (_, voce) -> voce.copy(marca = orologio.prossima()) }))
        return EsitoUnione.UNITI
    }

    /** Unisce i dati di un codice QR di «Allinea». */
    fun unisciDaCodice(codice: String): EsitoUnione = CodiceAllinea.leggi(codice)?.let { unisciAMano(it) } ?: EsitoUnione.NON_VALIDO

    /** Riporta tutto a com'era in [copia]: ogni differenza è una modifica nuova, così arriva anche agli altri dispositivi. */
    fun riporta(copia: StatoSincronizzato) {
        val nuovo = stato.voci.toMutableMap()
        for (chiave in stato.voci.keys + copia.voci.keys) {
            val valore = copia.valore(chiave)
            if (stato.valore(chiave) != valore) nuovo[chiave] = Voce(valore, orologio.prossima())
        }
        if (nuovo != stato.voci) aggiorna(stato.copy(voci = nuovo))
    }

    /**
     * Un file o un codice scelto da te: il «cancella tutto» di chi l'ha fatto non cancella i dati di questo telefono, e
     * quello che contiene vale anche se è di prima del «cancella tutto» fatto qui (è il modo di riavere i dati).
     */
    private fun unisciAMano(ricevuto: StatoSincronizzato): EsitoUnione {
        val taglio = stato.azzerato ?: return unisci(ricevuto.copy(azzerato = null))
        val voci = ricevuto.voci.mapNotNull { (chiave, voce) ->
            when {
                voce.marca > taglio -> chiave to voce
                voce.valore == null || chiave in stato.voci -> null
                else -> chiave to voce.copy(marca = orologio.prossima())
            }
        }.toMap()
        return unisci(StatoSincronizzato(voci))
    }

    private fun unisci(ricevuto: StatoSincronizzato): EsitoUnione {
        // Una marca senza senso (un file rovinato) non deve bloccare per sempre le modifiche di questo telefono.
        fun sensata(m: Marca) = m.ms in 0..MASSIMO_MS && m.contatore in 0..MASSIMO_CONTATORE
        val altro = ricevuto.daCondividere().let { x -> x.copy(voci = x.voci.filterValues { sensata(it.marca) }, azzerato = x.azzerato?.takeIf(::sensata)) }
        altro.marcaMassima()?.let { orologio.osserva(it) }
        val unito = stato.unisci(altro).senzaLapidiVecchie(muro())
        if (unito == stato) return EsitoUnione.UGUALI
        aggiorna(unito)
        return EsitoUnione.UNITI
    }

    /** Avvisa [ascoltatore] a ogni cambiamento (anche subito, con lo stato attuale). */
    fun osserva(ascoltatore: (StatoSincronizzato) -> Unit) {
        ascoltatori += ascoltatore
        ascoltatore(stato)
    }

    fun smettiDiOsservare(ascoltatore: (StatoSincronizzato) -> Unit) {
        ascoltatori -= ascoltatore
    }

    private fun aggiorna(nuovo: StatoSincronizzato) {
        stato = nuovo
        archivio.scrivi(formato.encodeToString(nuovo))
        ascoltatori.toList().forEach { it(nuovo) }
    }

    /** Rilegge i dati dall'archivio: su iPhone, dopo un riavvio, il file si legge solo dal primo sblocco. */
    fun ricarica() {
        val letto = carica()
        if (letto.voci.isEmpty() && letto.azzerato == null) return
        letto.marcaMassima()?.let { orologio.osserva(it) }
        val unito = letto.unisci(stato)
        stato = unito
        ascoltatori.toList().forEach { it(unito) }
    }

    private fun carica(): StatoSincronizzato {
        val testo = archivio.leggi() ?: return StatoSincronizzato()
        val letto = runCatching { formato.decodeFromString<StatoSincronizzato>(testo) }.getOrNull()
        rovinato = letto == null
        return (letto ?: StatoSincronizzato()).senzaLapidiVecchie(muro())
    }

    companion object {
        /** L'anno 2100: oltre, la data è sbagliata di sicuro. */
        private const val MASSIMO_MS = 4_102_444_800_000L
        private const val MASSIMO_CONTATORE = 1_000_000_000

        internal val formato = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private const val APP = "miotreno"
        private const val VERSIONE_FILE = 1

        /** Il file di Mio Treno in [testo], o null se non è uno dei nostri. */
        internal fun file(testo: String): FileMioTreno? =
            runCatching { formato.decodeFromString<FileMioTreno>(testo) }.getOrNull()?.takeIf { it.app == APP }
    }
}

enum class EsitoUnione { UNITI, UGUALI, NON_VALIDO }

@Serializable
internal data class FileMioTreno(
    val app: String,
    val versione: Int,
    val stato: StatoSincronizzato,
    /** Solo in «Esporta tutti i dati». */
    val viaggi: List<Viaggio> = emptyList(),
    val orari: List<OrarioSalvato> = emptyList(),
    /** Il registro di puntualità dei preferiti, com'è nel suo file. */
    val preferiti: String = "",
)
