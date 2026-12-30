package it.miotreno.core.orari

import it.miotreno.core.citta.Luogo
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.schermate.SchedaUrbana
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.testi.Formati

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
    /** Il giorno dell'orario (non del salvataggio): la prima partenza. */
    val giornoMs: Long?
        get() = when (tipo) {
            TipoOrario.SOLUZIONI -> soluzioni.firstOrNull()?.partenzaMs
            TipoOrario.TABELLONE -> righe.firstOrNull()?.orarioMs
            TipoOrario.CORSA -> andamento?.fermate?.firstOrNull()?.orarioProgrammatoMs ?: andamento?.dataPartenzaMs?.takeIf { it > 0 }
        }

    /** Come nella tavola: "Oggi, salvato alle 17:28", "Lunedì 7 dicembre, salvato ieri alle 21:10". */
    fun quandoCompleto(adessoMs: Long): String {
        val ora = OraRoma.oraMinuti(salvatoMs)
        val oggi = OraRoma.mezzanotte(adessoMs)
        val salvato = when {
            salvatoMs >= oggi -> Testi.t(Chiave.SALVATO_ALLE, ora)
            salvatoMs >= OraRoma.mezzanotte(oggi - 3_600_000L) -> Testi.t(Chiave.SALVATO_IERI_ALLE, ora)
            else -> Testi.t(Chiave.SALVATO_IL_ALLE, OraRoma.data(salvatoMs), ora)
        }
        val g = giornoMs ?: return salvato.replaceFirstChar { it.uppercase() }
        val inizio = OraRoma.mezzanotte(g)
        val giorno = when (inizio) {
            oggi -> Testi.t(Chiave.OGGI)
            OraRoma.mezzanotte(oggi + 36 * 3_600_000L) -> Testi.t(Chiave.DOMANI)
            OraRoma.mezzanotte(oggi - 3_600_000L) -> Testi.t(Chiave.IERI)
            else -> Formati.giornoEsteso(g, conAnno = false).replaceFirstChar { it.uppercase() }
        }
        return Testi.t(Chiave.GIORNO_SALVATO, giorno, salvato)
    }

    /** Il testo da condividere (solo testo, come deciso): l'orario fotografato, riga per riga. */
    fun testo(): String {
        val righeTesto = when (tipo) {
            // Con «Porta a porta» si dicono le stazioni, mai gli indirizzi.
            TipoOrario.SOLUZIONI -> soluzioni.map { s ->
                if (s.tratte.isEmpty()) "${s.partenza} → ${s.arrivo} · " + SchedaUrbana.mezzi(s.prima)
                else "${s.tratte.first().partenza} → ${s.tratte.last().arrivo} · " + s.tratte.joinToString(" + ") { t -> "${NomiTreni.lungo(t.sigla)} ${t.numero ?: ""}".trim() }
            }
            TipoOrario.TABELLONE -> righe.map { r ->
                listOfNotNull(r.orario, r.sigla, NomiStazioni.bello(r.luogo), (r.binarioEffettivo ?: r.binarioProgrammato)?.let { Testi.t(Chiave.BINARIO, it) })
                    .joinToString(" · ")
            }
            TipoOrario.CORSA -> andamento?.fermate.orEmpty().filter { !it.soppressa }.mapNotNull { f ->
                f.orarioProgrammatoMs?.let { "${OraRoma.oraMinuti(it)} ${f.nomeBello}" }
            }
        }
        return (listOf(nome, cosa) + righeTesto).joinToString("\n")
    }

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
            Testi.t(Chiave.ORARIO_UNA_SOLUZIONE, NomiStazioni.corto(da.nomeBello), NomiStazioni.corto(a.nomeBello), ora)
        } else {
            Testi.t(Chiave.ORARIO_SOLUZIONI, NomiStazioni.corto(da.nomeBello), NomiStazioni.corto(a.nomeBello), soluzioni.size.toString(), ora)
        }
        return aggiungi(
            OrarioSalvato(
                id = "s$adessoMs", tipo = TipoOrario.SOLUZIONI, nome = a.nomeBello, cosa = cosa,
                salvatoMs = adessoMs, da = da, a = a, soluzioni = soluzioni,
            ),
        )
    }

    /** Un viaggio aperto da qualunque pagina: le stazioni sono le sue, non quelle dell'ultima ricerca. */
    fun salvaViaggio(v: SoluzioneViva, adessoMs: Long): OrarioSalvato {
        val s = v.soluzione
        // Con «Indirizzi e mezzi pubblici» si parte e si arriva a un indirizzo, scritto com'è.
        val da = s.prima.firstOrNull()?.let { Luogo.stazione(s.origine, it.latitudineDa, it.longitudineDa) }
            ?: Stazione(v.tratti.firstOrNull()?.codicePartenza.orEmpty(), s.tratte.firstOrNull()?.origine ?: s.origine)
        val a = s.dopo.lastOrNull()?.let { Luogo.stazione(s.destinazione, it.latitudineA, it.longitudineA) }
            ?: Stazione(v.tratti.lastOrNull()?.codiceArrivo.orEmpty(), s.tratte.lastOrNull()?.destinazione ?: s.destinazione)
        return salvaSoluzioni(da, a, listOf(s), adessoMs)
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
        val descrizione = "${NomiTreni.lungo(andamento.categoria)} ${andamento.numero}".trim()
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

    /** Gli orari di un file di «Esporta tutti i dati» che qui non ci sono; vero se ne ha aggiunti. */
    fun unisciFile(testo: String): Boolean {
        val qui = elenco.map { it.id }.toSet()
        val nuovi = Registro.file(testo)?.orari.orEmpty().filter { it.id !in qui }.distinctBy { it.id }
        if (nuovi.isNotEmpty()) cambia((elenco + nuovi).sortedByDescending { it.salvatoMs }.take(MASSIMO))
        return nuovi.isNotEmpty()
    }

    /** Come [Registro.ricarica]. */
    fun ricarica() {
        val letti = carica()
        if (letti.isEmpty()) return
        val qui = letti.map { it.id }.toSet()
        elenco = (letti + elenco.filter { it.id !in qui }).take(MASSIMO)
        for (o in osservatori.toList()) o(elenco)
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
