package it.miotreno.core.dati

import it.miotreno.core.citta.FermataSalvata
import it.miotreno.core.citta.Luogo
import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.ContoAbbonamento
import it.miotreno.core.agenda.ViaggioInProgramma
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.sveglia.ImpostazioniSveglia
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CasaLavoro
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.StatoSincronizzato
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * I dati dell'utente letti e scritti in modo comodo, sopra il [Registro] sincronizzabile.
 * Tutto parte vuoto e spento: le funzioni si accendono solo se l'utente lo sceglie.
 */
class DatiUtente(val registro: Registro) {
    private val json = Json { ignoreUnknownKeys = true }

    // --- Primo avvio ------------------------------------------------------------------------

    val primoAvvioFatto: Boolean get() = registro.valore(PRIMO_AVVIO) == "1"

    fun segnaPrimoAvvioFatto() = registro.imposta(PRIMO_AVVIO, "1")

    // --- Funzioni ---------------------------------------------------------------------------

    fun attiva(funzione: Funzione): Boolean = registro.valore(FUNZIONE + funzione.chiave) == "1"

    fun impostaFunzione(funzione: Funzione, accesa: Boolean) {
        registro.imposta(FUNZIONE + funzione.chiave, if (accesa) "1" else "0")
        // Spenta «Porta a porta», gli indirizzi cercati non servono più a niente.
        if (funzione == Funzione.PORTA && !accesa) dimenticaLuoghi()
        if (funzione == Funzione.ULTIMO && !accesa && registro.valore(INDIRIZZO_CASA) != null) indirizzoCasa = null
    }

    /** Quante funzioni sono accese tra quelle già disponibili. */
    fun numeroFunzioniAttive(): Int = Funzione.entries.count { it.disponibile && attiva(it) }

    // --- Stazioni preferite -----------------------------------------------------------------

    fun stazioniPreferite(): List<Stazione> = stazioniPreferiteDa(registro.stato)

    fun stazioniPreferiteDa(stato: StatoSincronizzato): List<Stazione> =
        stato.chiavi(STAZIONE).mapNotNull { chiave ->
            stato.valore(chiave)?.let { runCatching { json.decodeFromString<Stazione>(it) }.getOrNull() }
        }.sortedBy { it.nomeBello }

    fun preferita(codice: String): Boolean = registro.valore(STAZIONE + codice) != null

    fun aggiungiPreferita(stazione: Stazione) =
        registro.imposta(STAZIONE + stazione.codice, json.encodeToString(stazione))

    fun togliPreferita(codice: String) = registro.cancella(STAZIONE + codice)

    /** Ultima stazione aperta nel tabellone, per riaprire l'app dove la si era lasciata. */
    var ultimaStazione: Stazione?
        get() = registro.valore(ULTIMA_STAZIONE)?.let { runCatching { json.decodeFromString<Stazione>(it) }.getOrNull() }
        set(valore) = registro.imposta(ULTIMA_STAZIONE, valore?.let { json.encodeToString(it) })

    // --- Indirizzi di «Porta a porta» ---------------------------------------------------------

    /** Gli ultimi indirizzi usati in Pianifica, dal più recente. Restano su questo dispositivo: di solito c'è casa. */
    fun luoghiRecenti(): List<Stazione> =
        registro.valore(LUOGHI)?.let { runCatching { json.decodeFromString<List<Stazione>>(it) }.getOrNull() }.orEmpty()

    fun usaLuogo(luogo: Stazione) {
        if (!Luogo.vale(luogo.codice)) return
        val altri = luoghiRecenti().filter { it.codice != luogo.codice && it.nome != luogo.nome }
        registro.imposta(LUOGHI, json.encodeToString((listOf(luogo) + altri).take(MASSIMO_LUOGHI)))
    }

    /** «Cancella» accanto a «Indirizzi recenti». */
    fun dimenticaLuoghi() {
        if (registro.valore(LUOGHI) != null) registro.imposta(LUOGHI, null)
    }

    /** L'indirizzo di casa per «Non perdere l'ultimo treno»: facoltativo, resta solo su questo telefono come gli indirizzi recenti. */
    var indirizzoCasa: Stazione?
        get() = registro.valore(INDIRIZZO_CASA)?.let { runCatching { json.decodeFromString<Stazione>(it) }.getOrNull() }
        set(valore) = registro.imposta(INDIRIZZO_CASA, valore?.let { json.encodeToString(it) })

    // --- Preferenze di viaggio ----------------------------------------------------------------

    var preferenzeViaggio: PreferenzeViaggio
        get() = preferenzeViaggioDa(registro.stato)
        set(valore) = registro.imposta(PREFERENZE_VIAGGIO, json.encodeToString(valore))

    fun preferenzeViaggioDa(stato: StatoSincronizzato): PreferenzeViaggio =
        stato.valore(PREFERENZE_VIAGGIO)?.let { runCatching { json.decodeFromString<PreferenzeViaggio>(it) }.getOrNull() }
            ?: PreferenzeViaggio()

    // --- La carrozza giusta ------------------------------------------------------------------

    /** Dov'era l'uscita in una stazione, come la scrive [it.miotreno.core.linee.Uscite]. */
    internal fun uscita(codice: String): String? = registro.valore(USCITA + codice)

    internal fun segnaUscita(codice: String, testo: String) = registro.imposta(USCITA + codice, testo)

    // --- Avvisi e scioperi -------------------------------------------------------------------

    /** «Ricordami gli scioperi»: alle 18 del giorno prima, se tocca i tuoi treni. */
    var promemoriaScioperi: Boolean
        get() = registro.valore(PROMEMORIA_SCIOPERI) == "1"
        set(valore) = registro.imposta(PROMEMORIA_SCIOPERI, if (valore) "1" else null)

    fun promemoriaScioperiDa(stato: StatoSincronizzato): Boolean = stato.valore(PROMEMORIA_SCIOPERI) == "1"

    /** «Dalle 13 mostra il ritorno» (Impostazioni): tratte, widget e scorciatoie si girano da soli. Acceso di base. */
    var ritornoDalle13: Boolean
        get() = registro.valore(RITORNO) != "0"
        set(valore) = registro.imposta(RITORNO, if (valore) null else "0")

    fun ritornoDalle13Da(stato: StatoSincronizzato): Boolean = stato.valore(RITORNO) != "0"

    /** Abbonamento › «Parti dalla tratta dell'abbonamento»: Pianifica propone le sue stazioni. Acceso di base. */
    var partiDaAbbonamento: Boolean
        get() = registro.valore(PARTI_DA_ABBONAMENTO) != "0"
        set(valore) = registro.imposta(PARTI_DA_ABBONAMENTO, if (valore) null else "0")

    /** Abbonamento › «Solo i treni validi»: nei risultati niente Frecce e Italo. Acceso di base. */
    var soloTreniValidi: Boolean
        get() = registro.valore(SOLO_TRENI_VALIDI) != "0"
        set(valore) = registro.imposta(SOLO_TRENI_VALIDI, if (valore) null else "0")

    /** Indennizzo dell'abbonamento › «Ricordamelo»: il giorno dopo la scadenza. Acceso di base. */
    var ricordaIndennizzo: Boolean
        get() = registro.valore(RICORDA_INDENNIZZO) != "0"
        set(valore) = registro.imposta(RICORDA_INDENNIZZO, if (valore) null else "0")

    /** Spese per il 730 › «Ricordamelo in primavera». Acceso di base. */
    var ricorda730: Boolean
        get() = registro.valore(RICORDA_730) != "0"
        set(valore) = registro.imposta(RICORDA_730, if (valore) null else "0")

    /** «Meteo nel riepilogo» (Impostazioni). Acceso di base. */
    var meteoRiepilogo: Boolean
        get() = registro.valore(METEO) != "0"
        set(valore) = registro.imposta(METEO, if (valore) null else "0")

    fun meteoRiepilogoDa(stato: StatoSincronizzato): Boolean = stato.valore(METEO) != "0"

    // --- Fermate di bus e metro preferite ---------------------------------------------------

    fun fermatePreferiteDa(stato: StatoSincronizzato): List<FermataSalvata> =
        stato.chiavi(FERMATA).mapNotNull { chiave ->
            stato.valore(chiave)?.let { runCatching { json.decodeFromString<FermataSalvata>(it) }.getOrNull() }
        }.sortedBy { it.nome }

    fun fermatePreferite(): List<FermataSalvata> = fermatePreferiteDa(registro.stato)

    fun fermataPreferita(f: FermataSalvata): Boolean = registro.valore(FERMATA + f.chiave) != null

    /** Aggiunge la fermata ai preferiti, o la toglie se c'è già. */
    fun commutaFermata(f: FermataSalvata) = if (fermataPreferita(f)) registro.cancella(FERMATA + f.chiave) else registro.imposta(FERMATA + f.chiave, json.encodeToString(f))

    // --- Treni preferiti ---------------------------------------------------------------------

    fun treniPreferiti(): List<TrenoPreferito> = treniPreferitiDa(registro.stato)

    fun treniPreferitiDa(stato: StatoSincronizzato): List<TrenoPreferito> =
        stato.chiavi(TRENO_PREFERITO).mapNotNull { chiave ->
            stato.valore(chiave)?.let { runCatching { json.decodeFromString<TrenoPreferito>(it) }.getOrNull() }
        }.sortedBy { it.partenza.padStart(5, '0') }

    fun trenoPreferito(numero: Int): Boolean = registro.valore(TRENO_PREFERITO + numero) != null

    /** Salva un treno tra i preferiti; false se ce ne sono già [MASSIMO_TRENI_PREFERITI]. */
    fun aggiungiTrenoPreferito(treno: TrenoPreferito): Boolean {
        if (!trenoPreferito(treno.numero) && treniPreferiti().size >= MASSIMO_TRENI_PREFERITI) return false
        registro.imposta(TRENO_PREFERITO + treno.numero, json.encodeToString(treno))
        return true
    }

    fun togliTrenoPreferito(numero: Int) = registro.cancella(TRENO_PREFERITO + numero)

    // --- Tratte -----------------------------------------------------------------------------

    fun tratte(): List<Tratta> = tratteDa(registro.stato)

    /**
     * Le tratte: per prima quella di sempre (la prima salvata, o quella scelta con [mettiPerPrima]), poi le altre in ordine
     * alfabetico. Sveglia, riepilogo, widget e Vista semplice usano la prima: aggiungerne una non deve cambiarla.
     */
    fun tratteDa(stato: StatoSincronizzato): List<Tratta> {
        val prima = stato.valore(PRIMA_TRATTA)
        val tutte = stato.chiavi(TRATTA).mapNotNull { chiave ->
            stato.valore(chiave)?.let { runCatching { json.decodeFromString<Tratta>(it) }.getOrNull() }
        }.sortedWith(compareBy({ it.id != prima }, { it.nome }))
        val casaLavoro = stato.valore(CASA_LAVORO)?.let { id -> tutte.firstOrNull { it.id == id } } ?: return tutte
        return tutte.map { t ->
            when {
                t.id == casaLavoro.id -> t.copy(casaLavoro = CasaLavoro.ANDATA)
                // Salvata anche al contrario: è il ritorno.
                t.da.codice == casaLavoro.a.codice && t.a.codice == casaLavoro.da.codice -> t.copy(casaLavoro = CasaLavoro.RITORNO)
                else -> t
            }
        }
    }

    /**
     * La tratta fra casa e lavoro, che si chiama «Casa → Lavoro» dappertutto: la chiede il primo avvio, e si sceglie tenendo
     * premuta una tratta in Per te. null = si usano i nomi delle stazioni.
     */
    fun impostaCasaLavoro(id: String?) {
        if (registro.valore(CASA_LAVORO) != id) registro.imposta(CASA_LAVORO, id)
    }

    /** Dal primo avvio: la tratta fra casa e lavoro, e la stazione di casa fra le tue (tavola Per te: «Casa · Roma Ostiense»). */
    fun salvaCasaLavoro(casa: Stazione, lavoro: Stazione) {
        impostaCasaLavoro(aggiungiTratta(casa, lavoro).id)
        aggiungiPreferita(casa)
        aggiungiPreferita(lavoro)
    }

    private fun casaLavoro(): Tratta? = tratte().firstOrNull { it.casaLavoro == CasaLavoro.ANDATA }

    /** «Casa · Roma Ostiense», «Lavoro · Roma Tiburtina»; per le altre stazioni solo il nome. */
    fun nomeConLuogo(s: Stazione): String {
        return "${Testi.t(luogo(s) ?: return s.nomeBello)} · ${s.nomeBello}"
    }

    /** [Chiave.CASA] o [Chiave.LAVORO] se la stazione è una delle due. */
    fun luogo(s: Stazione): Chiave? {
        val t = casaLavoro()
        return if (s.codice == t?.da?.codice) Chiave.CASA else if (s.codice == t?.a?.codice) Chiave.LAVORO else null
    }

    /** La stazione detta a voce come «casa» o «lavoro»; null se non è un luogo tuo. */
    fun luogoDetto(nome: String): Stazione? {
        val t = casaLavoro() ?: return null
        return when (nome.trim().lowercase()) {
            in A_CASA -> t.da
            in AL_LAVORO -> t.a
            else -> null
        }
    }

    /** Salva la tratta da → a (se non c'è già) e la restituisce. */
    fun aggiungiTratta(da: Stazione, a: Stazione): Tratta {
        val salvate = tratte()
        salvate.firstOrNull { it.da.codice == da.codice && it.a.codice == a.codice }?.let { return it }
        val tratta = Tratta("${da.codice}-${a.codice}", da, a)
        registro.imposta(TRATTA + tratta.id, json.encodeToString(tratta))
        // La prima resta quella che era.
        mettiPerPrima((salvate.firstOrNull() ?: tratta).id)
        return tratta
    }

    /** «Metti per prima»: la tratta di tutti i giorni. */
    fun mettiPerPrima(id: String) {
        if (registro.valore(PRIMA_TRATTA) != id) registro.imposta(PRIMA_TRATTA, id)
    }

    fun haTratta(da: Stazione, a: Stazione): Boolean = tratte().any { it.da.codice == da.codice && it.a.codice == a.codice }

    fun togliTratta(id: String) {
        val altre = tratte().filter { it.id != id }
        registro.cancella(TRATTA + id)
        if (registro.valore(CASA_LAVORO) == id) registro.imposta(CASA_LAVORO, null)
        if (registro.valore(PRIMA_TRATTA) == id) registro.imposta(PRIMA_TRATTA, altre.firstOrNull()?.id)
    }

    // --- Abbonamenti -------------------------------------------------------------------------

    /** Tutti gli abbonamenti salvati, dal più recente. */
    fun abbonamenti(): List<Abbonamento> = abbonamentiDa(registro.stato)

    fun abbonamentiDa(stato: StatoSincronizzato): List<Abbonamento> =
        stato.chiavi(ABBONAMENTO).mapNotNull { chiave ->
            stato.valore(chiave)?.let { runCatching { json.decodeFromString<Abbonamento>(it) }.getOrNull() }
        }.sortedByDescending { it.inizioMs }

    /** L'abbonamento valido adesso (il più recente), se c'è. */
    fun abbonamentoAttuale(adessoMs: Long): Abbonamento? = abbonamenti().firstOrNull { it.valido(adessoMs) }

    /** L'ultimo abbonamento salvato, anche se scaduto (per ricordare il rinnovo). */
    fun ultimoAbbonamento(): Abbonamento? = abbonamenti().firstOrNull()

    fun salvaAbbonamento(abbonamento: Abbonamento) =
        registro.imposta(ABBONAMENTO + abbonamento.id, json.encodeToString(abbonamento))

    /** «Ti conviene?»: i prezzi e i viaggi scritti dall'utente. */
    var contoAbbonamento: ContoAbbonamento?
        get() = registro.valore(CONTO_ABBONAMENTO)?.let { runCatching { json.decodeFromString<ContoAbbonamento>(it) }.getOrNull() }
        set(valore) = registro.imposta(CONTO_ABBONAMENTO, valore?.let { json.encodeToString(it) })

    fun togliAbbonamento(id: String) = registro.cancella(ABBONAMENTO + id)

    /** Quanti giorni prima della scadenza ricordare il rinnovo (1, 3 o 7; 0 = nessun promemoria, all'inizio). */
    var anticipoRinnovo: Int
        get() = registro.valore(ANTICIPO_RINNOVO)?.toIntOrNull() ?: 0
        set(valore) = registro.imposta(ANTICIPO_RINNOVO, valore.toString())

    /** Quando arriva il promemoria per l'ultimo abbonamento; null se è spento o se il momento è passato. */
    fun prossimoPromemoriaRinnovo(adessoMs: Long): Long? {
        val anticipo = anticipoRinnovo
        if (anticipo <= 0) return null
        val ultimo = ultimoAbbonamento() ?: return null
        return ultimo.istantePromemoria(anticipo).takeIf { it > adessoMs }
    }

    /** L'abbonamento da ricordare adesso (la sveglia è appena suonata), se non è stato già rinnovato. */
    fun abbonamentoDaRinnovare(adessoMs: Long): Abbonamento? {
        val anticipo = anticipoRinnovo
        if (anticipo <= 0) return null
        val ultimo = ultimoAbbonamento() ?: return null
        val pronto = adessoMs >= ultimo.istantePromemoria(anticipo) - 3_600_000L && ultimo.giorniAllaScadenza(adessoMs) >= 0
        return ultimo.takeIf { pronto }
    }

    // --- Sveglia ------------------------------------------------------------------------------

    /** Funzione «Sveglia»: ora, giorni, treno della mattina. */
    var sveglia: ImpostazioniSveglia
        get() = registro.valore(SVEGLIA)?.let { runCatching { json.decodeFromString<ImpostazioniSveglia>(it) }.getOrNull() }
            ?: ImpostazioniSveglia()
        set(valore) = registro.imposta(SVEGLIA, json.encodeToString(valore))

    /** L'ora della sveglia è stata vista: finché non lo è (funzione accesa al primo avvio, per curiosità) non suona. */
    val svegliaConfermata: Boolean get() = registro.valore(SVEGLIA) != null

    /** La schermata della sveglia è aperta e la funzione è accesa: da adesso suona all'ora che si vede. */
    fun confermaSveglia() {
        if (!svegliaConfermata && attiva(Funzione.SVEGLIA)) sveglia = sveglia
    }

    fun svegliaDa(stato: StatoSincronizzato): ImpostazioniSveglia =
        stato.valore(SVEGLIA)?.let { runCatching { json.decodeFromString<ImpostazioniSveglia>(it) }.getOrNull() }
            ?: ImpostazioniSveglia()

    // --- Viaggi in programma ------------------------------------------------------------------

    /** I viaggi non ancora finiti, dal più vicino. */
    fun viaggiInProgramma(adessoMs: Long): List<ViaggioInProgramma> = viaggiInProgrammaDa(registro.stato, adessoMs)

    fun viaggiInProgrammaDa(stato: StatoSincronizzato, adessoMs: Long): List<ViaggioInProgramma> =
        stato.chiavi(AGENDA).mapNotNull { chiave ->
            stato.valore(chiave)?.let { runCatching { json.decodeFromString<ViaggioInProgramma>(it) }.getOrNull() }
        }.filter { it.arrivoMs > adessoMs }.sortedBy { it.partenzaMs }

    /** Aggiunge o cambia un viaggio; toglie quelli finiti da più di un giorno. */
    fun salvaViaggio(viaggio: ViaggioInProgramma, adessoMs: Long) {
        val ieri = adessoMs - 86_400_000L
        for (chiave in registro.stato.chiavi(AGENDA)) {
            val v = registro.valore(chiave)?.let { runCatching { json.decodeFromString<ViaggioInProgramma>(it) }.getOrNull() }
            if (v == null || v.arrivoMs < ieri) registro.cancella(chiave)
        }
        registro.imposta(AGENDA + viaggio.id, json.encodeToString(viaggio))
    }

    fun togliViaggio(id: String) = registro.cancella(AGENDA + id)

    // --- Treno seguito -----------------------------------------------------------------------

    /** Il treno seguito, se c'è e non è scaduto. */
    fun trenoSeguito(adessoMs: Long): TrenoSeguito? {
        return seguitoDa(registro.valore(SEGUITO), adessoMs)
    }

    /** Il treno seguito che nessuno ha chiuso: l'arrivo è passato da ore e nel diario può mancare. */
    fun seguitoScaduto(adessoMs: Long): TrenoSeguito? {
        if (trenoSeguito(adessoMs) != null) return null
        return registro.valore(SEGUITO)?.let { runCatching { json.decodeFromString<TrenoSeguito>(it) }.getOrNull() }
    }

    fun segui(treno: TrenoSeguito) = registro.imposta(SEGUITO, json.encodeToString(treno))

    fun smettiDiSeguire() {
        registro.cancella(SEGUITO)
        if (registro.valore(FINITO) != null) registro.cancella(FINITO)
    }

    /** Arrivato: non si segue più, ma per un'ora «In viaggio» lo mostra ancora, con l'arrivo e la domanda sull'uscita. */
    fun viaggioFinito(treno: TrenoSeguito, adessoMs: Long) {
        smettiDiSeguire()
        registro.imposta(FINITO, "$adessoMs|" + json.encodeToString(treno))
    }

    /** Passata l'ora il viaggio finito non serve più: non resta nei dati. */
    fun dimenticaFinito(adessoMs: Long) {
        val quando = registro.valore(FINITO)?.substringBefore('|')?.toLongOrNull() ?: return
        if (adessoMs - quando > ANCORA_IN_VISTA) registro.cancella(FINITO)
    }

    /** Il viaggio appena finito, se non se ne segue un altro. */
    fun appenaFinito(adessoMs: Long): TrenoSeguito? {
        val testo = registro.valore(FINITO) ?: return null
        val quando = testo.substringBefore('|').toLongOrNull() ?: return null
        if (adessoMs - quando !in 0..ANCORA_IN_VISTA || trenoSeguito(adessoMs) != null) return null
        return runCatching { json.decodeFromString<TrenoSeguito>(testo.substringAfter('|')) }.getOrNull()
    }

    // --- Tema -------------------------------------------------------------------------------

    var tema: String
        get() = registro.valore(TEMA) ?: TEMA_PREDEFINITO
        set(valore) = registro.imposta(TEMA, valore)

    companion object {
        const val PRIMO_AVVIO = "app/primoAvvio"
        const val FUNZIONE = "funzioni/"
        const val STAZIONE = "preferiti/stazioni/"
        const val FERMATA = "preferiti/fermate/"
        const val ULTIMA_STAZIONE = "app/ultimaStazione"
        const val LUOGHI = "app/luoghiRecenti"
        const val INDIRIZZO_CASA = "app/indirizzoCasa"
        private const val MASSIMO_LUOGHI = 5
        const val TEMA = "app/tema"
        const val SEGUITO = "seguito/treno"
        const val FINITO = "seguito/finito"
        private const val ANCORA_IN_VISTA = 3_600_000L

        /** Il treno seguito dal valore salvato, se non è scaduto: lo legge anche il widget di iPhone, che ha solo quello. */
        fun seguitoDa(testo: String?, adessoMs: Long): TrenoSeguito? {
            if (testo == null) return null
            val t = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<TrenoSeguito>(testo) }.getOrNull() ?: return null
            return if (adessoMs > t.fineMs) null else t
        }

        const val TRATTA = "tratte/"
        const val PRIMA_TRATTA = "app/primaTratta"
        const val CASA_LAVORO = "app/casaLavoro"

        /** Come si dicono casa e lavoro nelle sei lingue: «da casa a Milano», «from work to Rome». */
        private val A_CASA = setOf(
            "casa", "casa mia", "home", "my home", "maison", "la maison", "chez moi", "mi casa", "zuhause", "zu hause", "nach hause", "hause", "minha casa",
        )
        private val AL_LAVORO = setOf(
            "lavoro", "il lavoro", "al lavoro", "ufficio", "l'ufficio", "work", "the office", "office", "travail", "le travail", "bureau", "le bureau", "trabajo", "el trabajo",
            "la oficina", "oficina", "arbeit", "der arbeit", "büro", "trabalho", "o trabalho", "escritório",
        )
        const val TRENO_PREFERITO = "preferiti/treni/"
        const val AGENDA = "agenda/"
        const val PROMEMORIA_SCIOPERI = "avvisi/promemoriaScioperi"
        const val PREFERENZE_VIAGGIO = "preferenze/viaggio"
        const val USCITA = "uscite/"
        const val RITORNO = "impostazioni/ritornoDalle13"
        const val CONTO_ABBONAMENTO = "abbonamento/conto"
        const val PARTI_DA_ABBONAMENTO = "abbonamento/partiDaTratta"
        const val SOLO_TRENI_VALIDI = "abbonamento/soloTreniValidi"
        const val RICORDA_INDENNIZZO = "abbonamento/ricordaIndennizzo"
        const val RICORDA_730 = "spese/ricorda730"
        const val METEO = "impostazioni/meteoRiepilogo"
        const val MASSIMO_TRENI_PREFERITI = 6
        const val ABBONAMENTO = "abbonamenti/"
        const val ANTICIPO_RINNOVO = "abbonamento/anticipoRinnovo"
        const val SVEGLIA = "sveglia/impostazioni"
        const val TEMA_PREDEFINITO = "binario"
    }
}

/** Un treno tra i preferiti (fino a 6): si aggiornano da soli nella schermata Treni preferiti. */
@kotlinx.serialization.Serializable
data class TrenoPreferito(
    val numero: Int,
    /** "FR 9518", "REG 3214". */
    val nome: String,
    /** Orario di partenza dalla stazione dove lo prendi, "17:40". */
    val partenza: String,
    /** Stazione dove lo prendi e stazione dove scendi, se si sa. */
    val da: Stazione? = null,
    val a: Stazione? = null,
) {
    /** "FR" di "FR 9518". */
    val sigla: String get() = nome.substringBeforeLast(' ', "").trim()
}
