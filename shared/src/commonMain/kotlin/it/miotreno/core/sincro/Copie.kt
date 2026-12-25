package it.miotreno.core.sincro

import it.miotreno.core.tempo.OraRoma
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
enum class TipoCopia { GIORNO, PRIMA_CODICE, PRIMA_FILE, PRIMA_RIPRISTINO }

@Serializable
data class CopiaSicurezza(val quandoMs: Long, val tipo: TipoCopia, val stato: StatoSincronizzato) {
    val id: String get() = "$quandoMs-${tipo.name}"
}

/**
 * Le copie di sicurezza (tavola Copie): una al giorno per sette giorni, più una prima di ogni importazione e di ogni
 * ripristino. Restano sul telefono, in un file a parte, e non si sincronizzano.
 */
class CopieSicurezza(private val archivio: Archivio, private val registro: Registro) {
    private var copie: List<CopiaSicurezza> = carica()

    private fun carica(): List<CopiaSicurezza> = archivio.leggi()
        ?.let { t -> runCatching { Registro.formato.decodeFromString<List<CopiaSicurezza>>(t) }.getOrNull() }.orEmpty()

    /** Come [Registro.ricarica]. */
    fun ricarica() {
        val lette = carica()
        if (lette.isNotEmpty()) copie = (lette + copie).distinctBy { it.id }.sortedByDescending { it.quandoMs }
    }

    init {
        // Il file dei dati non si leggeva (telefono spento a metà di una scrittura): si riparte dall'ultima copia.
        if (registro.rovinato) copie.firstOrNull()?.let { registro.recupera(it.stato) }
    }

    /** Dalla più recente. */
    fun tutte(): List<CopiaSicurezza> = copie

    /** La copia di oggi, se non c'è ancora: da chiamare quando l'app si apre. Senza dati da salvare non fa niente. */
    fun diOggi(adessoMs: Long) {
        if (registro.stato.voci.isEmpty()) return
        if (copie.any { it.tipo == TipoCopia.GIORNO && OraRoma.stessoGiorno(it.quandoMs, adessoMs) }) return
        aggiungi(TipoCopia.GIORNO, adessoMs)
    }

    /** Unisce il file di un altro telefono, salvando prima una copia. */
    fun unisciFile(testo: String, adessoMs: Long): EsitoUnione = conCopia(TipoCopia.PRIMA_FILE, adessoMs) { registro.unisciDaFile(testo) }

    /** Unisce i dati di un codice QR inquadrato, salvando prima una copia. */
    fun unisciCodice(codice: String, adessoMs: Long): EsitoUnione = conCopia(TipoCopia.PRIMA_CODICE, adessoMs) { registro.unisciDaCodice(codice) }

    /** La copia si tiene solo se l'unione ha cambiato qualcosa. */
    private fun conCopia(tipo: TipoCopia, adessoMs: Long, unisci: () -> EsitoUnione): EsitoUnione {
        val prima = registro.stato
        val esito = unisci()
        if (esito == EsitoUnione.UNITI && prima.voci.isNotEmpty()) aggiungi(tipo, adessoMs, prima)
        return esito
    }

    /** Riporta i dati a com'erano; quelli di adesso diventano una copia. Il ripristino vale anche per gli altri dispositivi. */
    fun ripristina(id: String, adessoMs: Long): Boolean {
        val copia = copie.firstOrNull { it.id == id } ?: return false
        aggiungi(TipoCopia.PRIMA_RIPRISTINO, adessoMs)
        registro.riporta(copia.stato)
        return true
    }

    /** «Cancella tutto»: anche le copie. */
    fun cancellaTutte() {
        copie = emptyList()
        salva()
    }

    private fun aggiungi(tipo: TipoCopia, adessoMs: Long, stato: StatoSincronizzato = registro.stato) {
        val tutte = (listOf(CopiaSicurezza(adessoMs, tipo, stato)) + copie).sortedByDescending { it.quandoMs }
        val giorni = tutte.filter { it.tipo == TipoCopia.GIORNO }.take(GIORNI)
        val altre = tutte.filter { it.tipo != TipoCopia.GIORNO }.take(ALTRE)
        copie = (giorni + altre).sortedByDescending { it.quandoMs }
        salva()
    }

    private fun salva() = archivio.scrivi(Registro.formato.encodeToString(copie))

    companion object {
        const val GIORNI = 7
        const val ALTRE = 5
    }
}
