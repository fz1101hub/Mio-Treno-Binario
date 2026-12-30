@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import android.content.ContextWrapper
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.navigation.NavBackStackEntry
import it.miotreno.core.citta.FermataSalvata
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.fonti.Soluzione
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import it.miotreno.core.tratte.Tratta
import it.miotreno.app.widget.ScelteWidget
import it.miotreno.core.schermate.SchedaGite
import it.miotreno.core.schermate.TornoACasa
import it.miotreno.core.schermate.SchedaPianoB
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.vicino.ArrivoInStazione
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.serialization.json.Json

/** Le tre schede del progetto grafico: Pianifica, Partenze, Per te. */
private enum class Scheda(val rotta: String, val titolo: Chiave, val icona: ImageVector) {
    PIANIFICA("pianifica", Chiave.SCHEDA_PIANIFICA, Icone.Cerca),
    PARTENZE("partenze", Chiave.SCHEDA_PARTENZE, Icone.Treno),
    PER_TE("perTe", Chiave.SCHEDA_PER_TE, Icone.Persona),
}

@Composable
fun AppMioTreno(app: MioTrenoApp) {
    val stato by app.stato.collectAsStateWithLifecycle()
    val dati = app.dati
    val nav = rememberNavController()
    val piano = rememberSaveable(saver = PianoViaggio.Ricordo) { PianoViaggio() }
    var stazione by remember { mutableStateOf(dati.ultimaStazione) }
    val apriStazione: (Stazione?) -> Unit = { nuova ->
        stazione = nuova
        if (nuova != null) dati.ultimaStazione = nuova
    }
    val voce by nav.currentBackStackEntryAsState()
    val rottaAttuale = voce?.destination?.route
    // La barra in basso c'è nelle tre sezioni e, come nella tavola, anche nei risultati.
    val mostraBarra = Scheda.entries.any { it.rotta == rottaAttuale } || rottaAttuale == "risultati"
    val sezioneAttuale = when (rottaAttuale) {
        Scheda.PARTENZE.rotta -> 1
        Scheda.PER_TE.rotta -> 2
        else -> 0
    }
    val apriTreno: (Int) -> Unit = { numero -> nav.vai("trenoNumero/$numero") }
    // La tratta aperta in «Le tue partenze» (da Pianifica, Per te o i widget); null = la prima.
    var trattaAttiva by rememberSaveable { mutableStateOf<String?>(null) }
    // Il verso scelto da una scorciatoia dell'icona («ritorno» o «andata», e quando); null = quello del momento.
    var versoChiesto by rememberSaveable { mutableStateOf<String?>(null) }
    // «Bus e metro» in Partenze: se la si guarda, il luogo cercato (null: dove si è) e la fermata aperta.
    var conBus by rememberSaveable { mutableStateOf(false) }
    var gitaDa by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    // «A metà strada»: da dove parte l'altra persona.
    var gitaAltra by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    // «Stesso treno»: dove si va insieme.
    var gitaDove by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    var luogoFermate by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    var fermataAperta by rememberSaveable(stateSaver = ricordo(FermataSalvata.serializer())) { mutableStateOf<FermataSalvata?>(null) }
    // Primo avvio: Casa e Lavoro, che diventano la prima tratta.
    var casaPrimoAvvio by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    var lavoroPrimoAvvio by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    // «+ Aggiungi» in Per te: la partenza scelta, in attesa dell'arrivo.
    var nuovaDa by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    // La soluzione da aprire sta nella sua voce della pila: tornando indietro da «Se la perdi» c'è ancora il viaggio di prima.
    val apriDettaglio: (Soluzione) -> Unit = { s ->
        // Con un cambio, o da porta a porta: la tavola «Viaggio con cambio»; un treno solo: il Dettaglio corsa.
        if (nav.vai(if (s.aTratti) "viaggio" else "dettaglio")) {
            nav.currentBackStackEntry?.savedStateHandle?.set(SOLUZIONE, Json.encodeToString(Soluzione.serializer(), s))
        }
    }

    // «Anteprima» di Segui il treno: la schermata In viaggio del treno che si sta per seguire.
    var trenoAnteprima by rememberSaveable(stateSaver = ricordo(TrenoSeguito.serializer())) { mutableStateOf<TrenoSeguito?>(null) }
    val anteprima: (TrenoSeguito) -> Unit = { t ->
        trenoAnteprima = t
        nav.navigate("inViaggio")
    }
    // Il Piano B aperto: la tratta e, dalla notifica, il numero del treno che seguivi.
    var trattaPianoB by rememberSaveable(stateSaver = ricordo(Tratta.serializer())) { mutableStateOf<Tratta?>(null) }
    var trenoPianoB by rememberSaveable { mutableStateOf<Int?>(null) }
    // Tocco sulla notifica del treno seguito: In viaggio.
    val daAprire by app.daAprire.collectAsStateWithLifecycle()
    var completa by rememberSaveable { mutableStateOf(false) }
    // Chi usa la Vista semplice ci ritorna da solo: l'app completa resta aperta finché la si usa, e per qualche minuto.
    var lasciata by rememberSaveable { mutableLongStateOf(0L) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lasciata = adessoMs() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (lasciata > 0L && adessoMs() - lasciata > TORNA_SEMPLICE_MS && daAprire == null) completa = false }
    LaunchedEffect(daAprire) {
        val richiesta = daAprire ?: return@LaunchedEffect
        // Dalla «Vista semplice» si passa all'app completa, che ha la schermata chiesta.
        completa = true
        app.daAprire.value = null
        if (!dati.primoAvvioFatto) return@LaunchedEffect
        when {
            richiesta == MainActivity.APRI_IN_VIAGGIO -> {
                trenoAnteprima = null
                nav.navigate("inViaggio") { launchSingleTop = true }
            }
            richiesta in MainActivity.APRIBILI -> nav.navigate(richiesta) { launchSingleTop = true }
            // Dalle scorciatoie dell'icona: le partenze di adesso, nel verso scelto (come su iPhone).
            richiesta.startsWith(MainActivity.APRI_TRATTA) || richiesta.startsWith(MainActivity.APRI_RITORNO) -> {
                trattaAttiva = richiesta.substringAfter(':')
                versoChiesto = (if (richiesta.startsWith(MainActivity.APRI_RITORNO)) "ritorno " else "andata ") + adessoMs()
                vaiAScheda(nav, Scheda.PARTENZE.rotta)
            }
            // Dalla notifica «soppresso» o «molto in ritardo» del treno seguito.
            richiesta.startsWith(MainActivity.APRI_PIANO_B) -> {
                val dove = SchedaPianoB.daIndirizzo(richiesta.substringAfter(':')) ?: return@LaunchedEffect
                trattaPianoB = dove.tratta
                trenoPianoB = dove.numero
                nav.navigate("pianoB") { launchSingleTop = true }
            }
            richiesta.startsWith(MainActivity.APRI_TRENO) -> {
                richiesta.substringAfter(':').toIntOrNull()?.let { nav.navigate("trenoNumero/$it") { launchSingleTop = true } }
            }
            richiesta.startsWith(MainActivity.APRI_PARTENZE) -> {
                trattaAttiva = richiesta.substringAfter(':').ifEmpty { null }
                versoChiesto = null
                vaiAScheda(nav, Scheda.PARTENZE.rotta)
            }
            richiesta.startsWith(MainActivity.APRI_STAZIONE) -> {
                val (codice, nome) = richiesta.substringAfter(':').split('|', limit = 2).takeIf { it.size == 2 } ?: return@LaunchedEffect
                apriStazione(Stazione(codice, nome))
                nav.navigate("stazione") { launchSingleTop = true }
            }
        }
    }

    // Funzione «Vista semplice»: al posto delle schede, il prossimo treno della prima tratta.
    val trattaSemplice = remember(stato) {
        if (dati.primoAvvioFatto && dati.attiva(Funzione.VISTA_SEMPLICE)) dati.tratteDa(stato).firstOrNull() else null
    }
    if (trattaSemplice != null && !completa && daAprire == null) {
        VistaSemplice(app, trattaSemplice, onEsci = { completa = true })
        return
    }

    // Funzione «Arrivo in stazione»: tornando nell'app vicino a una tua stazione, Partenze si apre su quella.
    val contesto = LocalContext.current
    var ripresa by remember { mutableIntStateOf(0) }
    var ultimoControllo by remember { mutableLongStateOf(0L) }
    var stazioneTrovata by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ripresa++ }
    LaunchedEffect(ripresa) {
        if (ripresa == 0 || !dati.primoAvvioFatto || !dati.attiva(Funzione.STAZIONE)) return@LaunchedEffect
        val adesso = adessoMs()
        if (!ArrivoInStazione.daControllare(adesso, ultimoControllo, stazioneTrovata)) return@LaunchedEffect
        ultimoControllo = adesso
        stazioneTrovata = false
        if (!PosizioneTelefono.permesso(contesto)) return@LaunchedEffect
        val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
        val stazioni = ArrivoInStazione.stazioni(dati.stazioniPreferite(), dati.tratte())
        val vicina = runCatching { ArrivoInStazione.cerca(app.viaggiaTreno, stazioni, tu) }.getOrNull() ?: return@LaunchedEffect
        // Solo se sei su una scheda: non si interrompe una ricerca o una corsa aperta.
        if (Scheda.entries.none { it.rotta == nav.currentDestination?.route }) return@LaunchedEffect
        stazioneTrovata = true
        apriStazione(vicina)
        nav.navigate("stazione")
        Toast.makeText(contesto, ArrivoInStazione.messaggio(vicina), Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        containerColor = colori.sfondo,
        bottomBar = {
            if (mostraBarra) {
                BarraSezioni(
                    voci = Scheda.entries.map { VoceSezione(Testi.t(it.titolo), it.icona) },
                    scelta = sezioneAttuale,
                    onScegli = { vaiAScheda(nav, Scheda.entries[it].rotta) },
                )
            }
        },
    ) { margini ->
        // Sui tablet e sui pieghevoli aperti le schede restano larghe come un telefono grande.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { NavHost(
            navController = nav,
            startDestination = if (dati.primoAvvioFatto) Scheda.PIANIFICA.rotta else "primoAvvio",
            // Con la tastiera aperta i campi e i pulsanti in basso restano visibili.
            modifier = Modifier.padding(margini).consumeWindowInsets(margini).imePadding().widthIn(max = 640.dp).fillMaxSize(),
            enterTransition = { fadeIn(tween(DISSOLVENZA_MS)) },
            exitTransition = { fadeOut(tween(DISSOLVENZA_MS)) },
        ) {
            composable("primoAvvio") {
                SchermataPrimoAvvio(
                    app = app,
                    casa = casaPrimoAvvio,
                    lavoro = lavoroPrimoAvvio,
                    onCasa = { nav.vai("scegli/casa") },
                    onLavoro = { nav.vai("scegli/lavoro") },
                    onFatto = {
                        dati.segnaPrimoAvvioFatto()
                        // «Rivedi la presentazione» sta sopra il resto: si torna a Pianifica, senza aprirne un'altra.
                        if (!nav.popBackStack(Scheda.PIANIFICA.rotta, inclusive = false)) {
                            nav.navigate(Scheda.PIANIFICA.rotta) { popUpTo("primoAvvio") { inclusive = true } }
                        }
                        // La sveglia appena accesa: si vede a che ora suona, prima che suoni.
                        if (dati.attiva(Funzione.SVEGLIA) && !dati.svegliaConfermata) app.daAprire.value = "sveglia"
                    },
                )
            }
            composable(Scheda.PIANIFICA.rotta) {
                SchermataPianifica(
                    app = app,
                    piano = piano,
                    onScegliDa = { nav.vai("scegli/da") },
                    onScegliA = { nav.vai("scegli/a") },
                    onScegliTappa = { nav.vai("scegli/tappa") },
                    onCerca = { nav.vai("risultati") },
                    onCercaTreno = { nav.vai("treno") },
                    onStazione = { nav.vai("scegli/stazione") },
                    onAvvisi = { nav.vai("avvisi") },
                    onPreferenze = { nav.vai("preferenze") },
                    onVediTutte = { vaiAScheda(nav, Scheda.PARTENZE.rotta) },
                    onTratta = { id ->
                        trattaAttiva = id
                        versoChiesto = null
                        vaiAScheda(nav, Scheda.PARTENZE.rotta)
                    },
                )
            }
            composable("scegli/{campo}") { voceScelta ->
                val campo = voceScelta.arguments?.getString("campo")
                RicercaStazione(
                    app = app,
                    stato = stato,
                    titolo = Testi.t(
                        when (campo) {
                            "a", "nuovaA" -> Chiave.ARRIVO_A
                            "tappa" -> Chiave.TAPPA_DOVE
                            "casa" -> Chiave.CASA
                            "lavoro" -> Chiave.LAVORO
                            "stazione" -> Chiave.SEG_STAZIONE
                            "indirizzoCasa" -> Chiave.ULTIMO_INDIRIZZO_CASA
                            "gita" -> Chiave.GITA_PARTO_DA
                            "gitaAltra" -> Chiave.META_ALTRA_PERSONA
                            "gitaDove" -> Chiave.INSIEME_DOVE
                            else -> Chiave.PARTENZA_DA
                        },
                    ),
                    onIndietro = { nav.indietro() },
                    // Il tabellone della stazione viene da ViaggiaTreno; per un viaggio vanno bene anche Nizza o Ostia.
                    ancheOrario = campo != "stazione",
                    // Gli indirizzi solo per il viaggio da cercare: tratte, casa e lavoro restano stazioni.
                    indirizzi = campo in listOf("da", "a") && dati.attiva(Funzione.PORTA) || campo == "indirizzoCasa",
                    onScelta = scelta@{ s ->
                        if (!nav.ferma() || nav.currentBackStackEntry?.id != voceScelta.id) return@scelta
                        when (campo) {
                            "a" -> piano.a = s
                            "tappa" -> piano.tappa = s
                            "casa" -> casaPrimoAvvio = s
                            "lavoro" -> lavoroPrimoAvvio = s
                            "nuovaDa" -> nuovaDa = s
                            "nuovaA" -> nuovaDa?.let { da ->
                                if (da.codice == s.codice) Toast.makeText(contesto, Testi.t(Chiave.STAZIONI_UGUALI), Toast.LENGTH_SHORT).show() else dati.aggiungiTratta(da, s)
                            }
                            "stazione" -> apriStazione(s)
                            "indirizzoCasa" -> dati.indirizzoCasa = TornoACasa.indirizzo(s)
                            "gita" -> gitaDa = s
                            "gitaAltra" -> gitaAltra = s
                            "gitaDove" -> gitaDove = s
                            else -> piano.da = s
                        }
                        if (campo == "nuovaDa") {
                            nav.navigate("scegli/nuovaA") { popUpTo("scegli/{campo}") { inclusive = true } }
                        } else if (campo == "stazione") {
                            nav.navigate("stazione") { popUpTo("scegli/{campo}") { inclusive = true } }
                        } else {
                            nav.popBackStack()
                        }
                    },
                )
            }
            composable("risultati") {
                SchermataRisultati(
                    app = app,
                    piano = piano,
                    onDettagli = apriDettaglio,
                    onIndietro = { nav.indietro() },
                )
            }
            composable(Scheda.PARTENZE.rotta) {
                val fermate = remember(stato) { dati.attiva(Funzione.PORTA) }
                if (fermate && conBus) SchermataFermate(
                    app = app,
                    stato = stato,
                    luogo = luogoFermate,
                    onTreni = { conBus = false },
                    onAvvisi = { nav.vai("avvisi") },
                    onCerca = { nav.vai("cercaFermata") },
                    onFermata = { f ->
                        fermataAperta = f
                        nav.vai("fermata")
                    },
                    onVicinoATe = { luogoFermate = null },
                ) else SchermataLeTuePartenze(
                    app = app,
                    attiva = trattaAttiva,
                    versoChiesto = versoChiesto,
                    onAvvisi = { nav.vai("avvisi") },
                    onCorsa = { t -> apriDettaglio(t.soluzione) },
                    onPrimoUltimo = { t -> nav.vai("primoUltimo/${t.id}") },
                    onMioMattino = { nav.vai("mattino") },
                    onCercaTratta = { vaiAScheda(nav, Scheda.PIANIFICA.rotta) },
                    onPianoB = { t ->
                        trattaPianoB = t
                        trenoPianoB = null
                        nav.vai("pianoB")
                    },
                    onBus = if (fermate) ({ conBus = true }) else null,
                )
            }
            composable("cercaFermata") { voceCerca ->
                RicercaStazione(
                    app = app,
                    stato = stato,
                    titolo = Testi.t(Chiave.CERCA_FERMATA),
                    onIndietro = { nav.indietro() },
                    ancheOrario = true,
                    indirizzi = true,
                    onFermata = { f ->
                        fermataAperta = f
                        nav.navigate("fermata") { popUpTo("cercaFermata") { inclusive = true } }
                    },
                    onScelta = scelta@{ s ->
                        if (!nav.ferma() || nav.currentBackStackEntry?.id != voceCerca.id) return@scelta
                        // «La tua posizione»: le fermate vicine a te.
                        luogoFermate = s.takeIf { it.nome != Testi.t(Chiave.TUA_POSIZIONE) }
                        nav.popBackStack()
                    },
                )
            }
            composable("fermata") {
                val f = fermataAperta
                if (f == null) TornaIndietro(nav) else SchermataFermata(app, stato, f, onIndietro = { nav.indietro() }) { da ->
                    piano.da = da
                    vaiAScheda(nav, Scheda.PIANIFICA.rotta)
                }
            }
            composable("dettaglio") { voceDettaglio ->
                val s = soluzioneDi(voceDettaglio)
                if (s != null) SchermataDettaglio(app, s, onAnteprima = anteprima, onIndietro = { nav.indietro() }) else TornaIndietro(nav)
            }
            composable("primoUltimo/{tratta}") { voce ->
                SchermataPrimoUltimo(app, voce.arguments?.getString("tratta"), onIndietro = { nav.indietro() })
            }
            composable("mattino") {
                SchermataMattino(
                    app = app,
                    trattaId = trattaAttiva,
                    onIndietro = { nav.indietro() },
                    onSeLoPerdi = apriDettaglio,
                    onAvvisi = { nav.vai("avvisi") },
                    onAnteprima = anteprima,
                    onIndennizzo = { nav.vai("indennizzo") },
                )
            }
            composable("inViaggio") {
                SchermataInViaggio(
                    app, trenoAnteprima,
                    onIndietro = {
                        trenoAnteprima = null
                        nav.indietro()
                    },
                    onPianoB = { dove ->
                        trattaPianoB = dove.tratta
                        trenoPianoB = dove.numero
                        nav.vai("pianoB")
                    },
                )
            }
            composable("viaggio") { voceViaggio ->
                val s = soluzioneDi(voceViaggio)
                if (s != null) {
                    SchermataViaggio(
                        app = app,
                        cercata = s,
                        onAlternativa = { alt -> apriDettaglio(alt) },
                        onAnteprima = anteprima,
                        onIndietro = { nav.indietro() },
                    )
                } else {
                    TornaIndietro(nav)
                }
            }
            composable("stazione") {
                val scelta = stazione
                if (scelta == null) {
                    RicercaStazione(app, stato, Testi.t(Chiave.SEG_STAZIONE), onIndietro = { nav.indietro() }, onScelta = apriStazione)
                } else {
                    SchermataStazione(
                        app = app,
                        stazione = scelta,
                        onIndietro = { nav.indietro() },
                        onTreno = { riga -> nav.vai("corsa/${riga.codiceOrigine}/${riga.numero}/${riga.dataPartenzaMs}") },
                    )
                }
            }
            composable(Scheda.PER_TE.rotta) {
                SchermataPerTe(
                    app = app,
                    stato = stato,
                    onApri = { s ->
                        apriStazione(s)
                        nav.vai("stazione")
                    },
                    onApriTratta = { t ->
                        trattaAttiva = t.id
                        versoChiesto = null
                        vaiAScheda(nav, Scheda.PARTENZE.rotta)
                    },
                    onAggiungiTratta = { nav.vai("scegli/nuovaDa") },
                    onTreniPreferiti = { nav.vai("preferiti") },
                    onAbbonamento = { nav.vai("abbonamento") },
                    onOrariSalvati = { nav.vai("orari") },
                    onRiepilogo = { annuale -> nav.vai(if (annuale) "riepilogo/anno" else "riepilogo/mese") },
                    onViaggiLavoro = { nav.vai("lavoro") },
                    onLavori = { nav.vai("lavori") },
                    onSeguito = { numero ->
                        // Arrivati da poco: la scheda porta al viaggio appena finito, non alla ricerca.
                        nav.vai(
                            when {
                                numero != null -> "trenoNumero/$numero"
                                app.dati.appenaFinito(adessoMs()) != null -> "inViaggio"
                                else -> "treno"
                            },
                        )
                    },
                    onMattino = { nav.vai("mattino") },
                    onPuntualita = { nav.vai("puntualita") },
                    onAccessibilita = { nav.vai("accessibilita") },
                    onCambioOrario = { nav.vai("cambioOrario") },
                    onSveglia = { nav.vai("sveglia") },
                    onImpostazioni = { nav.vai("impostazioni") },
                    onAgenda = { nav.vai("agenda") },
                    onAltreFerrovie = { nav.vai("estero") },
                    onGita = { nav.vai("gita") },
                    onIndirizzoCasa = { nav.vai("scegli/indirizzoCasa") },
                )
            }
            composable("preferenze") {
                SchermataPreferenze(
                    app = app,
                    onApplica = {
                        if (nav.currentDestination?.route != "preferenze") return@SchermataPreferenze
                        nav.popBackStack()
                        if (piano.da != null && piano.a != null) nav.navigate("risultati")
                    },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("avvisi") {
                SchermataAvvisi(app, onIndietro = { nav.indietro() })
            }
            composable("preferiti") {
                SchermataPreferiti(
                    app = app,
                    onIndietro = { nav.indietro() },
                    onAggiungi = { nav.vai("treno") },
                    onTreno = apriTreno,
                )
            }
            composable("riepilogo/{periodo}") { voceRiepilogo ->
                if (voceRiepilogo.arguments?.getString("periodo") == "anno") {
                    SchermataAnno(app = app, onIndietro = { nav.indietro() })
                } else {
                    SchermataMese(app = app, onIndietro = { nav.indietro() }, onRitardo = { id -> nav.vai("riepilogoRitardo?id=" + android.net.Uri.encode(id)) })
                }
            }
            composable("agenda") {
                SchermataAgenda(
                    app, onAggiungiViaggio = { vaiAScheda(nav, Scheda.PIANIFICA.rotta) }, onApri = { n -> nav.vai("trenoNumero/$n") },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("estero") {
                SchermataEstero(app, onTreno = apriDettaglio, onRegionali = { nav.vai("regionali") }, onIndietro = { nav.indietro() })
            }
            composable("gita") {
                SchermataGite(
                    app = app,
                    da = gitaDa ?: remember(stato) { SchedaGite.partenza(dati) },
                    onDa = { nav.vai("scegli/gita") },
                    altra = gitaAltra,
                    onAltra = { nav.vai("scegli/gitaAltra") },
                    onTogliAltra = { gitaAltra = null },
                    dove = gitaDove,
                    onDove = { nav.vai("scegli/gitaDove") },
                    onViaggio = apriDettaglio,
                    onApri = { g ->
                        if (nav.currentDestination?.route != "gita") return@SchermataGite
                        piano.apri(g)
                        nav.vai("risultati")
                    },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("regionali") {
                SchermataRegionali(app, onIndietro = { nav.indietro() })
            }
            composable("widget") {
                SchermataWidget(app, ScelteWidget.MODELLO, onIndietro = { nav.indietro() })
            }
            composable("pianoB") {
                SchermataPianoB(
                    app, trattaPianoB, trenoPianoB,
                    onIndietro = { nav.indietro() },
                    onRiepilogo = { n -> nav.vai("riepilogoRitardo?numero=$n") },
                    onAnteprima = anteprima,
                )
            }
            composable("indennizzo?numero={numero}&corsa={corsa}", arguments = listOf(facoltativo("numero"), facoltativo("corsa"))) { v ->
                SchermataIndennizzo(app, v.arguments?.getString("numero")?.toIntOrNull(), v.arguments?.getString("corsa"), onIndietro = { nav.indietro() })
            }
            composable("riepilogoRitardo?id={id}&numero={numero}&corsa={corsa}", arguments = listOf(facoltativo("id"), facoltativo("numero"), facoltativo("corsa"))) { v ->
                SchermataRiepilogoRitardo(
                    app, v.arguments?.getString("id"), v.arguments?.getString("numero")?.toIntOrNull(), v.arguments?.getString("corsa"),
                    onRimborsi = { nav.vai("indennizzo") }, onIndietro = { nav.indietro() },
                )
            }
            composable("sveglia") {
                SchermataSveglia(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("lavoro") {
                SchermataViaggiLavoro(app = app, onIndietro = { nav.indietro() })
            }
            composable("orari") {
                SchermataOrariSalvati(app = app, onApri = { o -> nav.vai("orario/${o.id}") }, onIndietro = { nav.indietro() })
            }
            composable("orario/{id}") { voceOrario ->
                SchermataOrarioSalvato(
                    app = app,
                    id = voceOrario.arguments?.getString("id").orEmpty(),
                    onSoluzione = apriDettaglio,
                    onCorsa = { riga -> nav.vai("corsa/${riga.codiceOrigine}/${riga.numero}/${riga.dataPartenzaMs}") },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("abbonamento") {
                SchermataAbbonamento(
                    app = app,
                    stato = stato,
                    onBonus = { nav.vai("bonus") },
                    onSpese = { nav.vai("spese730") },
                    onCerca = { a ->
                        // «Cerca un treno»: Pianifica con le stazioni dell'abbonamento, nel verso del momento.
                        val ritorno = dati.ritornoDalle13 && OraRoma.daEpoch(adessoMs()).ora >= 13
                        piano.da = if (ritorno) a.a else a.da
                        piano.a = if (ritorno) a.da else a.a
                        vaiAScheda(nav, Scheda.PIANIFICA.rotta)
                    },
                    onAggiungi = { nav.vai("abbonamento/nuovo") },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("abbonamento/nuovo") {
                SchermataNuovoAbbonamento(
                    app = app, stato = stato, onFatto = { nav.indietro() }, onIndietro = { nav.indietro() }, onAggiungiTratta = { nav.vai("scegli/nuovaDa") },
                )
            }
            composable("bonus") {
                SchermataBonus(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("spese730") {
                SchermataSpese730(app = app, stato = stato, onAggiungi = { nav.vai("abbonamento/nuovo") }, onIndietro = { nav.indietro() })
            }
            composable("treno") {
                SchermataTreno(app, onIndietro = { nav.indietro() }, onCerca = { n -> nav.vai("trenoNumero/$n") })
            }
            composable("trenoNumero/{numero}") { voceTreno ->
                val numero = voceTreno.arguments?.getString("numero")?.toIntOrNull() ?: 0
                SchermataTrenoNumero(
                    app = app, numero = numero, onIndietro = { nav.indietro() },
                    onIndennizzo = { a -> nav.vai("indennizzo?" + corsaDi(a)) }, onRiepilogo = { a -> nav.vai("riepilogoRitardo?" + corsaDi(a)) },
                )
            }
            composable("impostazioni") {
                SchermataImpostazioni(
                    app = app,
                    stato = stato,
                    onSincro = { nav.vai("sincronizzazione") },
                    onFunzioni = { nav.vai("funzioni") },
                    onAbbonamento = { nav.vai("abbonamento") },
                    onMese = { nav.vai("riepilogo/mese") },
                    onBonus = { nav.vai("bonus") },
                    onSpese = { nav.vai("spese730") },
                    onIndennizzo = { nav.vai("indennizzo") },
                    onWidget = { nav.vai("widget") },
                    onInformazioni = { nav.vai("informazioni") },
                    onAssistente = { nav.vai("assistente") },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("assistente") {
                SchermataAssistente(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("cambioOrario") {
                SchermataCambioOrario(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("accessibilita") {
                SchermataAccessibilita(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("puntualita") {
                SchermataPuntualita(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("lavori") {
                SchermataLavori(app = app, stato = stato, onIndietro = { nav.indietro() })
            }
            composable("sincronizzazione") {
                ContenutoSincronizzazione(onAllinea = { nav.vai("allinea") }, onCopie = { nav.vai("copie") }, onIndietro = { nav.indietro() })
            }
            composable("copie") {
                SchermataCopie(app = app, onIndietro = { nav.indietro() })
            }
            composable("allinea") {
                SchermataAllinea(app = app, onIndietro = { nav.indietro() })
            }
            composable("funzioni") {
                SchermataFunzioni(
                    app = app,
                    stato = stato,
                    onVedi = { f ->
                        when (f) {
                            Funzione.RIEPILOGO -> nav.vai("mattino")
                            Funzione.BONUS -> nav.vai("bonus")
                            Funzione.SPESE -> nav.vai("spese730")
                            Funzione.NOTA_SPESE -> nav.vai("lavoro")
                            Funzione.LAVORI -> nav.vai("lavori")
                            Funzione.SALA_BLU -> nav.vai("accessibilita")
                            Funzione.CAMBIO_ORARIO -> nav.vai("cambioOrario")
                            Funzione.MESE -> nav.vai("riepilogo/mese")
                            Funzione.ANNO -> nav.vai("riepilogo/anno")
                            else -> {}
                        }
                    },
                    onSveglia = { nav.vai("sveglia") },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("informazioni") {
                SchermataInformazioni(
                    onFonti = { nav.vai("fonti") },
                    onPrivacy = { nav.vai("privacy") },
                    onPresentazione = { nav.vai("primoAvvio") },
                    onIndietro = { nav.indietro() },
                )
            }
            composable("fonti") {
                var dataOrario by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) { dataOrario = app.dataOrario() }
                ContenutoFonti(onIndietro = { nav.indietro() }, dataOrario = dataOrario)
            }
            composable("privacy") {
                SchermataPrivacy(app = app, onFonti = { nav.vai("fonti") }, onIndietro = { nav.indietro() })
            }
            composable("corsa/{origine}/{numero}/{data}") { voceCorsa ->
                val argomenti = voceCorsa.arguments
                SchermataCorsa(
                    app = app,
                    codiceOrigine = argomenti?.getString("origine").orEmpty(),
                    numero = argomenti?.getString("numero")?.toIntOrNull() ?: 0,
                    dataPartenzaMs = argomenti?.getString("data")?.toLongOrNull() ?: 0L,
                    onIndietro = { nav.indietro() },
                    onIndennizzo = { a -> nav.vai("indennizzo?" + corsaDi(a)) },
                    onRiepilogo = { a -> nav.vai("riepilogoRitardo?" + corsaDi(a)) },
                )
            }
        } }
    }
}

/** La schermata non ha più i suoi dati: invece di una pagina bianca, quella di prima. */
@Composable
private fun TornaIndietro(nav: NavHostController) = LaunchedEffect(Unit) { nav.popBackStack() }

/** Indietro una volta sola: un secondo tocco mentre la schermata sta uscendo toglierebbe anche quella sotto, fino alla pagina bianca. */
private fun NavHostController.indietro() {
    if (ferma() && previousBackStackEntry != null) popBackStack()
}

/**
 * La schermata è ferma, non sta entrando o uscendo. La risposta a un permesso arriva quando l'attività non è ancora in primo
 * piano: lì basta che la schermata sia allo stesso punto, altrimenti la pagina dopo non si aprirebbe mai.
 */
private fun NavHostController.ferma(): Boolean {
    val schermata = currentBackStackEntry?.lifecycle?.currentState ?: return false
    val attivita = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? LifecycleOwner }
    return schermata.isAtLeast(Lifecycle.State.STARTED) && schermata >= (attivita?.lifecycle?.currentState ?: Lifecycle.State.RESUMED)
}

/** Apre [rotta], se la schermata è ferma: due tocchi in fretta non la aprono due volte. */
private fun NavHostController.vai(rotta: String): Boolean {
    val pronta = ferma()
    if (pronta) navigate(rotta)
    return pronta
}

private const val DISSOLVENZA_MS = 200

/** Per aprire l'indennizzo o il riepilogo proprio di questa corsa, e non di un altro treno con lo stesso numero. */
private fun corsaDi(a: Andamento) = "numero=${a.numero}&corsa=" + android.net.Uri.encode(ViaggiaTreno.chiaveCorsa(a))

/** La soluzione con cui è stata aperta questa voce del Dettaglio o del Viaggio. */
@Composable
private fun soluzioneDi(voce: NavBackStackEntry): Soluzione? = remember(voce) {
    voce.savedStateHandle.get<String>(SOLUZIONE)?.let { testo -> runCatching { Json.decodeFromString(Soluzione.serializer(), testo) }.getOrNull() }
}

private const val SOLUZIONE = "soluzione"

/** Dopo quanto tempo fuori dall'app si torna alla Vista semplice. */
private const val TORNA_SEMPLICE_MS = 5 * 60_000L

private fun vaiAScheda(nav: NavHostController, rotta: String) {
    if (nav.currentDestination?.route == rotta) return
    // Pianifica sta sempre in fondo: ci si torna, senza riaprire quello che c'era sopra.
    if (rotta == Scheda.PIANIFICA.rotta && nav.popBackStack(rotta, inclusive = false, saveState = true)) return
    nav.navigate(rotta) {
        popUpTo(Scheda.PIANIFICA.rotta) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Un argomento che può mancare nella rotta. */
private fun facoltativo(nome: String) = androidx.navigation.navArgument(nome) {
    type = androidx.navigation.NavType.StringType
    nullable = true
    defaultValue = null
}
