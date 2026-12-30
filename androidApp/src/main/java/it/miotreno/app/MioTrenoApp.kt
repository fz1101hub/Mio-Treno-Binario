package it.miotreno.app

import it.miotreno.core.modello.Andamento
import it.miotreno.core.schermate.CambioDeiTuoi
import it.miotreno.core.seguito.SeguitoScaduto
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.sincro.EsitoUnione
import android.net.ConnectivityManager
import it.miotreno.app.agenda.PromemoriaAgenda
import it.miotreno.core.agenda.ViaggioInProgramma
import it.miotreno.core.testi.Formati
import it.miotreno.core.citta.ArchivioCitta
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.RetiUrbane
import it.miotreno.core.orario.AccessoStazione
import it.miotreno.core.orario.AggiornamentoOrario
import it.miotreno.core.modello.Stazione
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.SoluzionePorta
import android.app.Application
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.segui.ServizioSegui
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import it.miotreno.core.calendario.Proposta
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.AvvisiRfi
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.orari.OrarioSalvato
import it.miotreno.core.orari.OrariSalvati
import it.miotreno.core.viaggi.DiarioViaggi
import it.miotreno.core.viaggi.Viaggio
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.CalcoloSalvato
import it.miotreno.core.linee.Linee
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.schermate.Polso
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.sincro.CopieSicurezza
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.app.abbonamento.PromemoriaAbbonamenti
import it.miotreno.app.abbonamento.PromemoriaRinnovo
import it.miotreno.app.promemoria.Promemoria
import it.miotreno.app.registro.ControlloRegistro
import it.miotreno.app.lavori.ControlloLavori
import it.miotreno.app.avvisi.PromemoriaScioperi
import it.miotreno.app.sveglia.SvegliaAndroid
import it.miotreno.app.sveglia.SvegliaAvvio
import it.miotreno.app.scorciatoie.Scorciatoie
import it.miotreno.app.riepilogo.RiepilogoMattino
import it.miotreno.app.sempre.ControlloSempre
import it.miotreno.app.widget.WidgetPartenze
import it.miotreno.app.widget.WidgetTratta
import it.miotreno.core.funzioni.Funzione
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import it.miotreno.core.puntualita.StatistichePuntualita
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** Gli oggetti condivisi da tutta l'app: dati dell'utente e accesso alle fonti. */
class MioTrenoApp : Application() {
    lateinit var dati: DatiUtente
        private set
    val viaggiaTreno: ViaggiaTreno by lazy { ViaggiaTreno() }
    val leFrecce: LeFrecce by lazy { LeFrecce() }

    /** Orari salvati: fotografie che restano solo su questo telefono. */
    lateinit var orari: OrariSalvati
        private set
    private val _orariSalvati = MutableStateFlow<List<OrarioSalvato>>(emptyList())
    val orariSalvati: StateFlow<List<OrarioSalvato>> get() = _orariSalvati

    /** Diario dei viaggi (treni seguiti fino all'arrivo): solo su questo telefono. */
    lateinit var diario: DiarioViaggi
        private set
    private val _viaggi = MutableStateFlow<List<Viaggio>>(emptyList())
    val viaggi: StateFlow<List<Viaggio>> get() = _viaggi

    val avvisiRfi: AvvisiRfi by lazy { AvvisiRfi() }
    val accessibilitaRfi: it.miotreno.core.fonti.AccessibilitaRfi by lazy { it.miotreno.core.fonti.AccessibilitaRfi() }
    val monitorRfi: it.miotreno.core.fonti.MonitorRfi by lazy { it.miotreno.core.fonti.MonitorRfi() }

    private val bloccoOrario = Any()

    @Volatile
    private var orarioInUso: Orario? = null

    @Volatile
    private var pianificatoreInUso: Pianificatore? = null

    /** Dove si salva l'orario scaricato con l'aggiornamento settimanale (fuori dal backup: si riscarica). */
    private val fileOrario: File get() = File(noBackupFilesDir, "orario/orario.bin")

    /**
     * L'orario ufficiale sul telefono: il più nuovo fra quello dentro l'app (costruito in CI) e quello scaricato con
     * l'aggiornamento settimanale; null se mancano entrambi. Si legge la prima volta che serve.
     */
    val orario: Orario?
        get() = orarioInUso ?: synchronized(bloccoOrario) {
            orarioInUso ?: run {
                val scaricato = if (fileOrario.exists()) runCatching { Orario.leggi(fileOrario.readBytes()) }.getOrNull() else null
                val incluso = runCatching { assets.open("orario/orario.bin").use { f -> f.readBytes() } }.getOrNull()
                    ?.let { dati -> Orario.leggi(dati) }
                // A parità di giorno vince quello dentro l'app: può avere fonti in più.
                listOfNotNull(incluso, scaricato).maxByOrNull { it.primoGiorno }.also { orarioInUso = it }
            }
        }

    /** I tracciati veri delle linee, con gallerie e panorami: dentro l'app, costruiti in CI. Null se mancano. */
    private val lineeVere: Linee? by lazy { runCatching { assets.open("orario/linee.bin").use { it.readBytes() } }.getOrNull()?.let { Linee.leggi(it) } }

    val pianificatore: Pianificatore?
        get() = pianificatoreInUso ?: orario?.let { o ->
            synchronized(bloccoOrario) { pianificatoreInUso?.takeIf { orarioInUso === o } ?: Pianificatore(o).also { pianificatoreInUso = it } }
        }

    /** Il giorno dell'orario in uso («24 dicembre 2026»), per le fonti dei dati; null senza orario. */
    suspend fun dataOrario(): String? = withContext(Dispatchers.Default) {
        orario?.let { o -> Formati.giornoMeseAnno(o.primoGiorno + 1L) }
    }

    /**
     * Una volta a settimana guarda se su GitHub c'è un orario più nuovo (lo pubblica il workflow «Orari ufficiali») e,
     * se c'è e passa i controlli, lo salva e lo usa da subito. Con una rete a consumo aspetta fino a due settimane.
     */
    private fun aggiornaOrarioSeServe() {
        val preferenze = getSharedPreferences("orario", Context.MODE_PRIVATE)
        val passati = System.currentTimeMillis() - preferenze.getLong("controlloMs", 0L)
        if (passati < SETTIMANA_MS) return
        val consumo = runCatching { getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull() ?: true
        if (consumo && passati < 2 * SETTIMANA_MS) return
        ambito.launch(Dispatchers.IO) {
            // Anche metro e bus, ma solo delle città già usate con «Porta a porta».
            val citta = runCatching { reti.aggiorna() }.getOrDefault(false)
            val esito = aggiornamento.controlla(orario)
            if (esito !is AggiornamentoOrario.Esito.NonRaggiungibile) {
                // Se le città non hanno risposto si riprova domani, non fra una settimana.
                val quando = System.currentTimeMillis() - if (citta) 0L else 6 * SETTIMANA_MS / 7
                preferenze.edit().putLong("controlloMs", quando).apply()
            }
            if (esito is AggiornamentoOrario.Esito.Nuovo) {
                val salvato = runCatching {
                    fileOrario.parentFile?.mkdirs()
                    val temporaneo = File(fileOrario.parentFile, "orario.bin.tmp")
                    temporaneo.writeBytes(esito.dati)
                    check(temporaneo.renameTo(fileOrario))
                }.isSuccess
                if (salvato) {
                    synchronized(bloccoOrario) {
                        orarioInUso = esito.orario
                        pianificatoreInUso = null
                    }
                }
            }
        }
    }

    private val aggiornamento by lazy { AggiornamentoOrario() }

    /**
     * Le stazioni dell'orario sul telefono che [testo] indica, anche quelle che ViaggiaTreno non conosce (le ferrovie
     * regionali: «Napoli P. Garibaldi» dell'EAV, «Stia» della TFT). Vuota senza orario.
     */
    suspend fun stazioniDalTelefono(testo: String, quante: Int): List<Stazione> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            orario?.cercaStazioni(testo, quante).orEmpty().map { n -> Stazione(n.codice, n.nome) }
        }

    /** Le soluzioni calcolate sul telefono (vuota senza orario); il calcolo è uno alla volta. */
    suspend fun soluzioniDalTelefono(da: String, a: String, partenzaMs: Long): List<Soluzione> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { calcolo.soluzioni(da, a, partenzaMs) }

    /** Il calcolo dei viaggi, uno alla volta: blocca chi lo chiama, quindi mai dal main. */
    private val calcolo = object : CalcoloSulTelefono {
        override val orario: Orario? get() = this@MioTrenoApp.orario
        override val linee: Linee? get() = lineeVere

        override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> {
            val p = pianificatore ?: return emptyList()
            return synchronized(p) { runCatching { p.soluzioni(da, a, partenzaMs, quante = 8) }.getOrDefault(emptyList()) }
        }

        override fun soluzioniPorta(da: List<AccessoStazione>, a: List<AccessoStazione>, partenzaMs: Long, quante: Int): List<SoluzionePorta> {
            val p = pianificatore ?: return emptyList()
            return synchronized(p) { p.soluzioniPorta(da, a, partenzaMs, quante) }
        }
    }

    /** Gli orari di metro, tram e bus: nell'app c'è l'elenco delle città, il resto si scarica quando serve, fuori dal backup. */
    private val archivioCitta = object : ArchivioCitta {
        override fun dallApp(nome: String): ByteArray? = runCatching { assets.open("citta/$nome").use { it.readBytes() } }.getOrNull()

        override fun scaricato(nome: String): ByteArray? = runCatching { File(cartellaCitta, nome).takeIf { it.exists() }?.readBytes() }.getOrNull()

        override fun salva(nome: String, dati: ByteArray): Boolean = runCatching {
            cartellaCitta.mkdirs()
            val temporaneo = File(cartellaCitta, "$nome.tmp")
            temporaneo.writeBytes(dati)
            check(temporaneo.renameTo(File(cartellaCitta, nome)))
        }.isSuccess
    }
    private val cartellaCitta: File get() = File(noBackupFilesDir, "citta")
    private val reti by lazy { RetiUrbane(archivioCitta) }

    val calendarioScioperi: Scioperi by lazy { Scioperi() }
    val meteo: it.miotreno.core.fonti.Meteo by lazy { it.miotreno.core.fonti.Meteo() }
    val locali: ImpostazioniLocali by lazy { ImpostazioniLocali(this) }
    /** Una schermata da aprire perché l'utente ha toccato una notifica (es. «inViaggio»). */
    val daAprire = MutableStateFlow<String?>(null)

    private val _scioperi = MutableStateFlow<List<Sciopero>>(emptyList())

    /** Gli scioperi dei treni, e dei mezzi nelle città che si usano, dal calendario del Ministero: aggiornati al massimo ogni mezz'ora. */
    val scioperi: StateFlow<List<Sciopero>> get() = _scioperi
    private var scioperiMs = 0L

    /** Il calendario degli scioperi è stato letto almeno una volta: un elenco vuoto è davvero vuoto. */
    val scioperiLetti: Boolean get() = scioperiMs > 0L

    /** False se il Ministero non ha risposto: resta l'ultimo elenco scaricato. */
    suspend fun aggiornaScioperi(forza: Boolean = false): Boolean {
        if (!forza && adessoMs() - scioperiMs < 30 * 60_000L) return true
        return try {
            _scioperi.value = calendarioScioperi.tuoi(dati)
            scioperiMs = adessoMs()
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private var statistiche: StatistichePuntualita? = null
    private var statisticheLette = false
    private val chiaveStatistiche = kotlinx.coroutines.sync.Mutex()

    /**
     * Le statistiche di puntualità di Binario incluse nell'app (null se la build non le ha).
     * Si leggono una volta sola, fuori dal thread principale.
     */
    suspend fun puntualita(): StatistichePuntualita? = chiaveStatistiche.withLock {
        if (!statisticheLette) {
            statistiche = withContext(Dispatchers.IO) {
                runCatching { assets.open("puntualita.tsv").bufferedReader().use { it.readText() } }
                    .mapCatching { StatistichePuntualita(it) }
                    .getOrNull()
            }
            statisticheLette = true
        }
        statistiche
    }

    /** L'ultimo dato del treno seguito e quando è arrivato: lo scrive chi lo segue, lo mostra «In viaggio» anche in galleria. */
    @Volatile
    var ultimoSeguito: Pair<Long, Andamento>? = null

    fun ultimoDi(treno: TrenoSeguito): Andamento? =
        ultimoSeguito?.second?.takeIf { it.numero == treno.numero && it.dataPartenzaMs == treno.dataPartenzaMs }

    /** Unisce un file di Mio Treno: i dati condivisi e, se è quello di «Esporta tutti i dati», anche viaggi, orari salvati e registro. */
    fun unisciFile(testo: String): EsitoUnione {
        val esito = copie.unisciFile(testo, adessoMs())
        if (esito == EsitoUnione.NON_VALIDO) return esito
        val viaggi = diario.unisciFile(testo)
        val salvati = orari.unisciFile(testo)
        val giorni = ControlloRegistro.unisciFile(this, testo)
        return if (viaggi || salvati || giorni) EsitoUnione.UNITI else esito
    }

    /** Ogni volta che si apre l'app: la copia del giorno e, se è acceso, il registro dei treni preferiti. */
    fun allApertura() {
        val adesso = adessoMs()
        ambito.launch(Dispatchers.IO) { runCatching { copie.diOggi(adesso) } }
        ambito.launch {
            runCatching {
                SeguitoScaduto.registra(viaggiaTreno, dati, diario, adesso)
                // Finito il primo treno si può essere passati al secondo, ancora in viaggio.
                ServizioSegui.riprendi(this@MioTrenoApp)
            }
        }
        if (locali.registraPreferiti && adesso - registroMs > 3_600_000L) {
            registroMs = adesso
            ambito.launch { runCatching { ControlloRegistro.controllaAllApertura(this@MioTrenoApp) } }
        }
    }
    private var registroMs = 0L

    /** Ultimi avvisi RFI scaricati e quando (si riscaricano dopo mezz'ora). */
    var ultimiAvvisi: Pair<Long, List<AvvisoRfi>>? = null

    /** I treni proposti per gli appuntamenti partendo dalla stazione [casa] (si ricalcolano dopo mezz'ora). */
    class Proposte(val quandoMs: Long, val casa: String, val proposte: List<Proposta>)

    var ultimeProposte: Proposte? = null

    private val _stato = MutableStateFlow(StatoSincronizzato())

    /** Cambia a ogni modifica dei dati: le schermate lo osservano per aggiornarsi. */
    val stato: StateFlow<StatoSincronizzato> get() = _stato

    /** Le copie di sicurezza dei dati, solo su questo telefono. */
    lateinit var copie: CopieSicurezza
        private set

    /** Il file di Mio Treno arrivato da un'altra app, in attesa della conferma nella schermata Allinea. */
    val fileDaUnire = MutableStateFlow<String?>(null)

    /** Il testo della mail del biglietto condiviso da un'altra app, da leggere in «Viaggi in programma». */
    val testoBiglietto = MutableStateFlow<String?>(null)

    /** Cambiata la lingua dentro l'app (Android 12 e precedenti): si riscrive quello che sta fuori dalle schermate. */
    fun linguaCambiata() {
        Scorciatoie.aggiorna(this)
        ambito.launch {
            WidgetPartenze.aggiorna(this@MioTrenoApp)
            WidgetTratta.aggiorna(this@MioTrenoApp)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (nomeProcesso().endsWith(SvegliaAvvio.PROCESSO)) return
        // Prima di tutto: anche i promemoria preparati qui sotto si scrivono nella lingua del telefono.
        LinguaApp.applica(this)
        ProssimiTreni.calcolo = calcolo
        PortaAPorta.reti = reti
        PortaAPorta.preferenze = { dati.preferenzeViaggio }
        aggiornaOrarioSeServe()
        val registro = Registro(ArchivioFile(File(filesDir, "dati.json")), idDispositivo(this))
        dati = DatiUtente(registro)
        copie = CopieSicurezza(ArchivioFile(File(filesDir, "copie.json")), registro)
        copie.diOggi(adessoMs())
        orari = OrariSalvati(ArchivioFile(File(filesDir, "orari.json")))
        _orariSalvati.value = orari.tutti()
        orari.osserva { _orariSalvati.value = it }
        // Dopo un arresto forzato le sveglie di sistema non ci sono più: si rimettono.
        Promemoria.ripristina(this)
        if (locali.registraPreferiti) ControlloRegistro.programma(this)
        diario = DiarioViaggi(ArchivioFile(File(filesDir, "viaggi.json")))
        _viaggi.value = diario.tutti()
        diario.osserva { _viaggi.value = it }
        registro.osserva {
            _stato.value = it
            inviaAllOrologio(registro.esporta())
            preparaViaggi()
            // Il widget mostra la stazione aperta per ultima: si aggiorna quando cambia.
            val perWidget = it.valore(DatiUtente.ULTIMA_STAZIONE) + "|" + it.chiavi(DatiUtente.STAZIONE).firstOrNull()
            if (perWidget != ultimaPerWidget) {
                ultimaPerWidget = perWidget
                ambito.launch { WidgetPartenze.aggiorna(this@MioTrenoApp) }
            }
            // Il widget della tratta mostra la prima tratta salvata, o quella scelta.
            val perWidgetTratta = it.valore(DatiUtente.PRIMA_TRATTA) + "|" + it.valore(DatiUtente.CASA_LAVORO) + "|" + it.chiavi(DatiUtente.TRATTA).joinToString(",") + "|" + it.valore(DatiUtente.RITORNO)
            if (perWidgetTratta != ultimaTrattaWidget) {
                ultimaTrattaWidget = perWidgetTratta
                ambito.launch { WidgetTratta.aggiorna(this@MioTrenoApp) }
            }
            // Le scorciatoie dell'icona seguono la prima tratta, il verso e la stazione aperta per ultima.
            val perScorciatoie = listOf(perWidgetTratta, it.valore(DatiUtente.ULTIMA_STAZIONE), it.valore(DatiUtente.RITORNO)).joinToString("|")
            if (perScorciatoie != ultimePerScorciatoie) {
                if (ultimePerScorciatoie == null) Scorciatoie.programma(this)
                ultimePerScorciatoie = perScorciatoie
                Scorciatoie.aggiorna(this)
            }
            // «Il treno di sempre»: il prossimo controllo segue i treni preferiti (anche tolti da un altro dispositivo).
            val preferiti = dati.treniPreferitiDa(it)
            if (preferiti != ultimiPreferiti) {
                ultimiPreferiti = preferiti
                if (locali.sempre.attiva) ControlloSempre.programma(this)
            }
            // Riepilogo del mattino: sveglia programmata solo se la funzione è accesa.
            val riepilogo = dati.attiva(Funzione.RIEPILOGO)
            if (riepilogo != riepilogoAcceso) {
                riepilogoAcceso = riepilogo
                if (riepilogo) RiepilogoMattino.programma(this) else RiepilogoMattino.cancella(this)
            }
            // Lavori e bus sostitutivi: controllo serale solo se la funzione è accesa.
            val lavori = dati.attiva(Funzione.LAVORI)
            if (lavori != lavoriAcceso) {
                if (lavori) ControlloLavori.programma(this) else if (lavoriAcceso == true) ControlloLavori.cancella(this)
                lavoriAcceso = lavori
            }
            // Sveglia: si riprogramma quando cambiano la funzione o le impostazioni.
            val firmaSveglia = dati.attiva(Funzione.SVEGLIA).toString() + it.valore(DatiUtente.SVEGLIA)
            if (firmaSveglia != ultimaFirmaSveglia) {
                ultimaFirmaSveglia = firmaSveglia
                SvegliaAndroid.aggiorna(this, firmaSveglia)
            }
            // «Ricordami gli scioperi»: controllo delle 18 solo se acceso.
            val scioperi = dati.promemoriaScioperiDa(it)
            if (scioperi != promemoriaScioperi) {
                if (scioperi) PromemoriaScioperi.programma(this) else if (promemoriaScioperi == true) PromemoriaScioperi.cancella(this)
                promemoriaScioperi = scioperi
            }
            // I promemoria dei viaggi in programma.
            val agenda = dati.viaggiInProgrammaDa(it, adessoMs())
            if (agenda != viaggiInAgenda) {
                viaggiInAgenda = agenda
                PromemoriaAgenda.aggiorna(this, agenda)
            }
            // «Cambio orario»: un promemoria due settimane prima che cambino gli orari.
            val cambio = dati.attiva(Funzione.CAMBIO_ORARIO)
            if (cambio != cambioAcceso) {
                if (cambio) {
                    val avviso = CambioDeiTuoi.promemoria(adessoMs())
                    Promemoria.programma(this, avviso.quandoMs, Promemoria.ID_CAMBIO, avviso.titolo, avviso.testo, "cambioOrario")
                } else if (cambioAcceso == true) {
                    Promemoria.annulla(this, Promemoria.ID_CAMBIO)
                }
                cambioAcceso = cambio
            }
            // I promemoria dell'indennizzo e del 730.
            val perAbbonamenti = it.voci.filterKeys { k -> k.startsWith(DatiUtente.ABBONAMENTO) || k == DatiUtente.RICORDA_INDENNIZZO || k == DatiUtente.RICORDA_730 }
                .mapValues { v -> v.value.valore }.toString() + dati.attiva(Funzione.BONUS) + dati.attiva(Funzione.SPESE)
            if (perAbbonamenti != ultimiAbbonamenti) {
                ultimiAbbonamenti = perAbbonamenti
                PromemoriaAbbonamenti.aggiorna(this)
            }
            // Promemoria per il rinnovo dell'abbonamento: si sposta quando cambia l'abbonamento o l'anticipo.
            val rinnovo = dati.prossimoPromemoriaRinnovo(adessoMs())
            if (rinnovo != promemoriaRinnovo) {
                promemoriaRinnovo = rinnovo
                PromemoriaRinnovo.aggiorna(this, rinnovo)
            }
        }
    }

    /** «Cancella tutto» (Privacy e dati): dati, copie, file, impostazioni del telefono e promemoria già programmati. */
    fun cancellaTutto() {
        ServizioSegui.ferma(this)
        // Prima agli altri: l'orologio riceve le cancellazioni, e ogni funzione toglie le sue sveglie.
        dati.registro.cancellaTutto()
        copie.cancellaTutte()
        orariSalvati.value.forEach { orari.togli(it.id) }
        viaggi.value.forEach { diario.togli(it.id) }
        ControlloRegistro.annulla(this)
        ControlloSempre.annulla(this)
        ControlloRegistro.cancellaTutto(this)
        Promemoria.annullaTutti(this)
        locali.azzera()
        for (nome in listOf("agenda", "lavori", "segui", "sveglia", "sveglie", "widget_tratta", "altre_ferrovie")) {
            getSharedPreferences(nome, Context.MODE_PRIVATE).edit().clear().apply()
        }
        File(cacheDir, "condivisi").deleteRecursively()
        File(cacheDir, "widget-partenze.json").delete()
        ultimoSeguito = null
        cartellaCitta.deleteRecursively()
        NotificationManagerCompat.from(this).cancelAll()
    }

    /** Il processo in cui gira questa istanza: la sveglia dopo un riavvio ne ha uno suo. */
    private fun nomeProcesso(): String =
        if (Build.VERSION.SDK_INT >= 28) getProcessName()
        else runCatching { File("/proc/self/cmdline").readText().trim('\u0000', ' ') }.getOrDefault(packageName)

    private var riepilogoAcceso: Boolean? = null
    private var ultimiPreferiti: List<TrenoPreferito>? = null
    private var cambioAcceso: Boolean? = null
    private var ultimiAbbonamenti: String? = null
    private var viaggiInAgenda: List<ViaggioInProgramma>? = null
    private var lavoriAcceso: Boolean? = null
    private var promemoriaScioperi: Boolean? = null
    private var ultimaFirmaSveglia: String? = null
    private var promemoriaRinnovo: Long? = NON_ANCORA

    private val ambito = MainScope()
    private var ultimaPerWidget: String? = null
    private var ultimePerScorciatoie: String? = null
    private var ultimaTrattaWidget: String? = "?"

    /** Manda i dati all'orologio Wear OS, se c'è. Senza Google Play Services non fa niente. */
    private fun inviaAllOrologio(json: String) {
        runCatching {
            val richiesta = PutDataMapRequest.create(PERCORSO_REGISTRO).apply {
                dataMap.putString("json", json)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(this).putDataItem(richiesta).addOnFailureListener { }
        }
    }

    /** I prossimi treni chiesti dall'orologio ([Polso.domanda]); [fatto] riceve la risposta, o null se non ce n'è una. */
    fun rispondiAllOrologio(domanda: String, fatto: (String?) -> Unit) {
        ambito.launch(Dispatchers.Default) {
            fatto(runCatching { withTimeoutOrNull(8_000) { Polso.rispondi(leFrecce, viaggiaTreno, domanda) } }.getOrNull())
        }
        // L'orologio è vicino: è il momento buono per dargli i viaggi dei prossimi giorni.
        ambito.launch { preparaViaggi() }
    }

    private var firmaViaggi: String? = null
    private var viaggiMs = 0L

    /**
     * Lascia all'orologio, se c'è, i viaggi delle tratte salvate (Italo, ferrovie regionali, treni francesi): pochi KB, così
     * non deve avere l'orario intero. Quando cambiano le tratte, o se quelli di prima hanno più di sei ore. Senza tratte si
     * cancellano quelli che l'orologio aveva.
     */
    fun preparaViaggi() {
        val tratte = dati.tratte()
        val seguito = dati.trenoSeguito(adessoMs())
        val firma = tratte.joinToString(",") { it.da.codice + "|" + it.a.codice } + "|" + seguito?.numero
        if (firma == firmaViaggi && adessoMs() - viaggiMs < 6 * 3_600_000L) return
        firmaViaggi = firma
        viaggiMs = adessoMs()
        runCatching {
            Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodi ->
                if (nodi.isEmpty()) {
                    viaggiMs = 0L
                    return@addOnSuccessListener
                }
                ambito.launch(Dispatchers.Default) {
                    runCatching {
                        val testo = if (tratte.isEmpty() && seguito == null) "" else {
                            val o = orario ?: return@launch
                            val p = pianificatore ?: return@launch
                            synchronized(p) { CalcoloSalvato.prepara(o, p, tratte, seguito, adessoMs()) }
                        }
                        Wearable.getDataClient(this@MioTrenoApp).putDataItem(
                            PutDataMapRequest.create(PERCORSO_VIAGGI).apply { dataMap.putString("testo", testo) }.asPutDataRequest().setUrgent(),
                        )
                    }
                }
            }.addOnFailureListener { viaggiMs = 0L }
        }
    }

    companion object {
        const val PERCORSO_REGISTRO = "/registro"
        const val PERCORSO_VIAGGI = "/viaggi"

        private const val SETTIMANA_MS = 7L * 24 * 60 * 60 * 1000

        /** Segnaposto: il promemoria non è ancora stato programmato in questa esecuzione. */
        private const val NON_ANCORA = -1L

        /** Un identificativo casuale di questo dispositivo, solo per la sincronizzazione. Non lascia il telefono se non nei dati sincronizzati. */
        fun idDispositivo(context: Context): String {
            val preferenze = context.getSharedPreferences("dispositivo", Context.MODE_PRIVATE)
            preferenze.getString("id", null)?.let { return it }
            val nuovo = "android-" + UUID.randomUUID().toString().take(8)
            preferenze.edit().putString("id", nuovo).apply()
            return nuovo
        }
    }
}

/** Salva i dati in un file, scrivendo prima una copia temporanea per non perderli a metà. */
class ArchivioFile(private val file: File) : Archivio {
    override fun leggi(): String? = if (file.exists()) runCatching { file.readText() }.getOrNull() else null

    override fun scrivi(testo: String) {
        val temporaneo = File(file.parentFile, file.name + ".tmp")
        // Scritto davvero sul disco prima di prendere il posto di quello buono: vale anche se il telefono si spegne.
        FileOutputStream(temporaneo).use { f ->
            f.write(testo.toByteArray())
            f.fd.sync()
        }
        if (!temporaneo.renameTo(file)) {
            file.writeText(testo)
            temporaneo.delete()
        }
    }
}

val Context.app: MioTrenoApp get() = applicationContext as MioTrenoApp
