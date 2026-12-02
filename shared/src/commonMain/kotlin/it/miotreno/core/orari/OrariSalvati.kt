package it.miotreno.core.orari

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class TipoOrario { SOLUZIONI, TABELLONE, CORSA }

/**
 * Una «fotografia» dell'orario: soluzioni di viaggio, un tabellone o tutte le fermate di un treno.
 * Si apre anche senza rete, ma non si aggiorna. Resta solo su questo dispositivo (non si sincronizza:
 * può essere grande, e sugli altri dispositivi sarebbe comunque vecchia).
 */
@Serializable
data class OrarioSalvato(
    val id: String,
    val tipo: TipoOrario,
    /** Nome scelto dall'utente (all'inizio: la destinazione, la stazione o il treno). */
    val nome: String,
    /** "Roma Termini → Torino P. Nuova · 4 soluzioni dalle 17:40". */
    val cosa: String,
    val salvatoMs: Long,
    val da: Stazione? = null,
    val a: Stazione? = null,
    val soluzioni: List<Soluzione> = emptyList(),
    val stazione: Stazione? = null,
    val tipoTabellone: TipoTabellone? = null,
    val righe: List<RigaTabellone> = emptyList(),
    val andamento: Andamento? = null,
) {
    /** "Salvato oggi alle 17:28", "Salvato ieri alle 21:10", "Salvato il 30/11/2026 alle 9:05". */
    fun quando(adessoMs: Long): String {
        val ora = OraRoma.oraMinuti(salvatoMs)
        val oggi = OraRoma.mezzanotte(adessoMs)
        return when {
            salvatoMs >= oggi -> Testi.t(Chiave.SALVATO_OGGI, ora)
            salvatoMs >= OraRoma.mezzanotte(oggi - 3_600_000L) -> Testi.t(Chiave.SALVATO_IERI, ora)
            else -> Testi.t(Chiave.SALVATO_IL, OraRoma.data(salvatoMs), ora)
        }
    }
}

/** Gli orari salvati, dal più recente. Al massimo [MASSIMO]: salvandone un altro, il più vecchio se ne va. */
class OrariSalvati(private val archivio: Archivio) {
    private val json = Json { ignoreUnknownKeys = true }
    private var elenco: List<OrarioSalvato> = carica()
    private val osservatori = mutableListOf<(List<OrarioSalvato>) -> Unit>()

    fun tutti(): List<OrarioSalvato> = elenco

    fun trova(id: String): OrarioSalvato? = elenco.firstOrNull { it.id == id }

    /** [funzione] è chiamata a ogni modifica, con l'elenco nuovo. */
    fun osserva(funzione: (List<OrarioSalvato>) -> Unit) {
        osservatori += funzione
    }

    fun salvaSoluzioni(da: Stazione, a: Stazione, soluzioni: List<Soluzione>, adessoMs: Long): OrarioSalvato {
        val prima = soluzioni.firstOrNull()
        val ora = prima?.let { orario(it.partenzaMs, adessoMs) } ?: ""
        val cosa = if (soluzioni.size == 1) {
            Testi.t(Chiave.ORARIO_UNA_SOLUZIONE, da.nomeBello, a.nomeBello, ora)
        } else {
            Testi.t(Chiave.ORARIO_SOLUZIONI, da.nomeBello, a.nomeBello, soluzioni.size.toString(), ora)
        }
        return aggiungi(
            OrarioSalvato(
                id = "s$adessoMs", tipo = TipoOrario.SOLUZIONI, nome = a.nomeBello, cosa = cosa,
                salvatoMs = adessoMs, da = da, a = a, soluzioni = soluzioni,
            ),
        )
    }

    fun salvaTabellone(stazione: Stazione, tipo: TipoTabellone, righe: List<RigaTabellone>, adessoMs: Long): OrarioSalvato {
        val ora = righe.firstOrNull()?.let { orario(it.orarioMs, adessoMs) } ?: OraRoma.oraMinuti(adessoMs)
        val chiave = if (tipo == TipoTabellone.ARRIVI) Chiave.ORARIO_ARRIVI else Chiave.ORARIO_PARTENZE
        return aggiungi(
            OrarioSalvato(
                id = "t$adessoMs", tipo = TipoOrario.TABELLONE, nome = stazione.nomeBello,
                cosa = Testi.t(chiave, stazione.nomeBello, ora), salvatoMs = adessoMs,
                stazione = stazione, tipoTabellone = tipo, righe = righe,
            ),
        )
    }

    fun salvaCorsa(andamento: Andamento, adessoMs: Long): OrarioSalvato {
        val treno = "${andamento.categoria} ${andamento.numero}".trim()
        val descrizione = "$treno · ${andamento.origineBella} → ${andamento.destinazioneBella}"
        return aggiungi(
            OrarioSalvato(
                id = "c$adessoMs", tipo = TipoOrario.CORSA, nome = treno,
                cosa = Testi.t(Chiave.ORARIO_CORSA, descrizione), salvatoMs = adessoMs, andamento = andamento,
            ),
        )
    }

    fun rinomina(id: String, nome: String) {
        val pulito = nome.trim().take(60)
        if (pulito.isEmpty()) return
        cambia(elenco.map { if (it.id == id) it.copy(nome = pulito) else it })
    }

    fun togli(id: String) = cambia(elenco.filterNot { it.id == id })

    private fun aggiungi(orario: OrarioSalvato): OrarioSalvato {
        cambia((listOf(orario) + elenco.filterNot { it.id == orario.id }).take(MASSIMO))
        return orario
    }

    private fun cambia(nuovo: List<OrarioSalvato>) {
        elenco = nuovo
        runCatching { archivio.scrivi(json.encodeToString(nuovo)) }
        for (o in osservatori.toList()) o(nuovo)
    }

    private fun carica(): List<OrarioSalvato> =
        archivio.leggi()?.let { runCatching { json.decodeFromString<List<OrarioSalvato>>(it) }.getOrNull() } ?: emptyList()

    /** "17:40" se è oggi, altrimenti "07/12/2026 17:40". */
    private fun orario(ms: Long, adessoMs: Long): String =
        if (OraRoma.stessoGiorno(ms, adessoMs)) OraRoma.oraMinuti(ms) else "${OraRoma.data(ms)} ${OraRoma.oraMinuti(ms)}"

    companion object {
        const val MASSIMO = 30
    }
}
