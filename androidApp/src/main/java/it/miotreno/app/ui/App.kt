@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.fonti.Soluzione
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import it.miotreno.core.tratte.Tratta
import it.miotreno.app.widget.ScelteWidget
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
import androidx.navigation.NavGraph.Companion.findStartDestination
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
    val apriTreno: (Int) -> Unit = { numero -> nav.navigate("trenoNumero/$numero") }
    // La tratta aperta in «Le tue partenze» (da Pianifica, Per te o i widget); null = la prima.
    var trattaAttiva by rememberSaveable { mutableStateOf<String?>(null) }
    // Primo avvio: Casa e Lavoro, che diventano la prima tratta.
    var casaPrimoAvvio by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    var lavoroPrimoAvvio by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    // «+ Aggiungi» in Per te: la partenza scelta, in attesa dell'arrivo.
    var nuovaDa by rememberSaveable(stateSaver = ricordo(Stazione.serializer())) { mutableStateOf<Stazione?>(null) }
    // La soluzione aperta nel Dettaglio corsa (dai risultati o dalle partenze).
    var soluzioneAperta by rememberSaveable(stateSaver = ricordo(Soluzione.serializer())) { mutableStateOf<Soluzione?>(null) }
    val apriDettaglio: (Soluzione) -> Unit = { s ->
        soluzioneAperta = s
        // Con un cambio, o da porta a porta: la tavola «Viaggio con cambio»; un treno solo: il Dettaglio corsa.
        nav.navigate(if (s.aTratti) "viaggio" else "dettaglio")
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
            // Dalle scorciatoie dell'icona: i treni di adesso, nel verso scelto.
            richiesta.startsWith(MainActivity.APRI_TRATTA) || richiesta.startsWith(MainActivity.APRI_RITORNO) -> {
                val tratta = dati.tratte().firstOrNull { it.id == richiesta.substringAfter(':') } ?: return@LaunchedEffect
                val verso = if (richiesta.startsWith(MainActivity.APRI_RITORNO)) tratta.ritorno() else tratta
                piano.da = verso.da
                piano.a = verso.a
                piano.adesso()
                nav.navigate("risultati") { launchSingleTop = true }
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ripresa++ }
    LaunchedEffect(ripresa) {
        if (ripresa == 0 || !dati.primoAvvioFatto || !dati.attiva(Funzione.STAZIONE)) return@LaunchedEffect
        val adesso = adessoMs()
        if (adesso - ultimoControllo < ArrivoInStazione.INTERVALLO_MS) return@LaunchedEffect
        ultimoControllo = adesso
        if (!PosizioneTelefono.permesso(contesto)) return@LaunchedEffect
        val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
        val stazioni = ArrivoInStazione.stazioni(dati.stazioniPreferite(), dati.tratte())
        val vicina = runCatching { ArrivoInStazione.cerca(app.viaggiaTreno, stazioni, tu) }.getOrNull() ?: return@LaunchedEffect
        // Solo se sei su una scheda: non si interrompe una ricerca o una corsa aperta.
        if (Scheda.entries.none { it.rotta == nav.currentDestination?.route }) return@LaunchedEffect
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
        NavHost(
            navController = nav,
            startDestination = if (dati.primoAvvioFatto) Scheda.PIANIFICA.rotta else "primoAvvio",
            // Con la tastiera aperta i campi e i pulsanti in basso restano visibili.
            modifier = Modifier.padding(margini).consumeWindowInsets(margini).imePadding(),
        ) {
            composable("primoAvvio") {
                SchermataPrimoAvvio(
                    app = app,
                    casa = casaPrimoAvvio,
                    lavoro = lavoroPrimoAvvio,
                    onCasa = { nav.navigate("scegli/casa") },
                    onLavoro = { nav.navigate("scegli/lavoro") },
                    onFatto = {
                        dati.segnaPrimoAvvioFatto()
                        nav.navigate(Scheda.PIANIFICA.rotta) { popUpTo("primoAvvio") { inclusive = true } }
                    },
                )
            }
            composable(Scheda.PIANIFICA.rotta) {
                SchermataPianifica(
                    app = app,
                    piano = piano,
                    onScegliDa = { nav.navigate("scegli/da") },
                    onScegliA = { nav.navigate("scegli/a") },
                    onCerca = { nav.navigate("risultati") },
                    onCercaTreno = { nav.navigate("treno") },
                    onStazione = { nav.navigate("scegli/stazione") },
                    onAvvisi = { nav.navigate("avvisi") },
                    onPreferenze = { nav.navigate("preferenze") },
                    onVediTutte = { vaiAScheda(nav, Scheda.PARTENZE.rotta) },
                    onTratta = { id ->
                        trattaAttiva = id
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
                            "casa" -> Chiave.CASA
                            "lavoro" -> Chiave.LAVORO
                            "stazione" -> Chiave.SEG_STAZIONE
                            else -> Chiave.PARTENZA_DA
                        },
                    ),
                    onIndietro = { nav.popBackStack() },
                    // Il tabellone della stazione viene da ViaggiaTreno; per un viaggio vanno bene anche Nizza o Ostia.
                    ancheOrario = campo != "stazione",
                    // Gli indirizzi solo per il viaggio da cercare: tratte, casa e lavoro restano stazioni.
                    indirizzi = campo in listOf("da", "a") && dati.attiva(Funzione.PORTA),
                    onScelta = { s ->
                        when (campo) {
                            "a" -> piano.a = s
                            "casa" -> casaPrimoAvvio = s
                            "lavoro" -> lavoroPrimoAvvio = s
                            "nuovaDa" -> nuovaDa = s
                            "nuovaA" -> nuovaDa?.let { da -> dati.aggiungiTratta(da, s) }
                            "stazione" -> apriStazione(s)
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
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable(Scheda.PARTENZE.rotta) {
                SchermataLeTuePartenze(
                    app = app,
                    attiva = trattaAttiva,
                    onAvvisi = { nav.navigate("avvisi") },
                    onCorsa = { t -> apriDettaglio(t.soluzione) },
                    onPrimoUltimo = { t -> nav.navigate("primoUltimo/${t.id}") },
                    onMioMattino = { nav.navigate("mattino") },
                    onCercaTratta = { vaiAScheda(nav, Scheda.PIANIFICA.rotta) },
                    onPianoB = { t ->
                        trattaPianoB = t
                        trenoPianoB = null
                        nav.navigate("pianoB")
                    },
                )
            }
            composable("dettaglio") {
                val s = soluzioneAperta
                if (s != null) SchermataDettaglio(app, s, onAnteprima = anteprima, onIndietro = { nav.popBackStack() }) else TornaIndietro(nav)
            }
            composable("primoUltimo/{tratta}") { voce ->
                SchermataPrimoUltimo(app, voce.arguments?.getString("tratta"), onIndietro = { nav.popBackStack() })
            }
            composable("mattino") {
                SchermataMattino(
                    app = app,
                    trattaId = trattaAttiva,
                    onIndietro = { nav.popBackStack() },
                    onPartenze = { nav.popBackStack() },
                    onAvvisi = { nav.navigate("avvisi") },
                    onAnteprima = anteprima,
                    onIndennizzo = { nav.navigate("indennizzo") },
                )
            }
            composable("inViaggio") {
                SchermataInViaggio(
                    app, trenoAnteprima,
                    onIndietro = {
                        trenoAnteprima = null
                        nav.popBackStack()
                    },
                    onPianoB = { dove ->
                        trattaPianoB = dove.tratta
                        trenoPianoB = dove.numero
                        nav.navigate("pianoB")
                    },
                )
            }
            composable("viaggio") {
                val s = soluzioneAperta
                if (s != null) {
                    SchermataViaggio(
                        app = app,
                        soluzione = s,
                        da = piano.verso.da,
                        a = piano.verso.a,
                        onAlternativa = { alt -> apriDettaglio(alt) },
                        onAnteprima = anteprima,
                        onIndietro = { nav.popBackStack() },
                    )
                } else {
                    TornaIndietro(nav)
                }
            }
            composable("stazione") {
                val scelta = stazione
                if (scelta == null) {
                    RicercaStazione(app, stato, Testi.t(Chiave.SEG_STAZIONE), onIndietro = { nav.popBackStack() }, onScelta = apriStazione)
                } else {
                    SchermataStazione(
                        app = app,
                        stazione = scelta,
                        onIndietro = { nav.popBackStack() },
                        onTreno = { riga -> nav.navigate("corsa/${riga.codiceOrigine}/${riga.numero}/${riga.dataPartenzaMs}") },
                    )
                }
            }
            composable(Scheda.PER_TE.rotta) {
                SchermataPerTe(
                    app = app,
                    stato = stato,
                    onApri = { s ->
                        apriStazione(s)
                        nav.navigate("stazione")
                    },
                    onApriTratta = { t ->
                        trattaAttiva = t.id
                        vaiAScheda(nav, Scheda.PARTENZE.rotta)
                    },
                    onAggiungiTratta = { nav.navigate("scegli/nuovaDa") },
                    onTreniPreferiti = { nav.navigate("preferiti") },
                    onAbbonamento = { nav.navigate("abbonamento") },
                    onOrariSalvati = { nav.navigate("orari") },
                    onRiepilogo = { annuale -> nav.navigate(if (annuale) "riepilogo/anno" else "riepilogo/mese") },
                    onViaggiLavoro = { nav.navigate("lavoro") },
                    onLavori = { nav.navigate("lavori") },
                    onSeguito = { numero -> nav.navigate(if (numero != null) "trenoNumero/$numero" else "treno") },
                    onMattino = { nav.navigate("mattino") },
                    onPuntualita = { nav.navigate("puntualita") },
                    onAccessibilita = { nav.navigate("accessibilita") },
                    onCambioOrario = { nav.navigate("cambioOrario") },
                    onSveglia = { nav.navigate("sveglia") },
                    onImpostazioni = { nav.navigate("impostazioni") },
                    onAgenda = { nav.navigate("agenda") },
                    onAltreFerrovie = { nav.navigate("estero") },
                )
            }
            composable("preferenze") {
                SchermataPreferenze(
                    app = app,
                    onApplica = {
                        nav.popBackStack()
                        if (piano.da != null && piano.a != null) nav.navigate("risultati")
                    },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("avvisi") {
                SchermataAvvisi(app, onIndietro = { nav.popBackStack() })
            }
            composable("preferiti") {
                SchermataPreferiti(
                    app = app,
                    onIndietro = { nav.popBackStack() },
                    onAggiungi = { nav.navigate("treno") },
                    onTreno = apriTreno,
                )
            }
            composable("riepilogo/{periodo}") { voceRiepilogo ->
                if (voceRiepilogo.arguments?.getString("periodo") == "anno") {
                    SchermataAnno(app = app, onIndietro = { nav.popBackStack() })
                } else {
                    SchermataMese(app = app, onIndietro = { nav.popBackStack() }, onRitardo = { id -> nav.navigate("riepilogoRitardo?id=" + android.net.Uri.encode(id)) })
                }
            }
            composable("agenda") {
                SchermataAgenda(
                    app, onAggiungiViaggio = { vaiAScheda(nav, Scheda.PIANIFICA.rotta) }, onApri = { n -> nav.navigate("trenoNumero/$n") },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("estero") {
                SchermataEstero(app, onTreno = apriDettaglio, onRegionali = { nav.navigate("regionali") }, onIndietro = { nav.popBackStack() })
            }
            composable("regionali") {
                SchermataRegionali(app, onIndietro = { nav.popBackStack() })
            }
            composable("widget") {
                SchermataWidget(app, ScelteWidget.MODELLO, onIndietro = { nav.popBackStack() })
            }
            composable("pianoB") {
                SchermataPianoB(
                    app, trattaPianoB, trenoPianoB,
                    onIndietro = { nav.popBackStack() },
                    onRiepilogo = { n -> nav.navigate("riepilogoRitardo?numero=$n") },
                    onAnteprima = anteprima,
                )
            }
            composable("indennizzo?numero={numero}", arguments = listOf(facoltativo("numero"))) { v ->
                SchermataIndennizzo(app, v.arguments?.getString("numero")?.toIntOrNull(), onIndietro = { nav.popBackStack() })
            }
            composable("riepilogoRitardo?id={id}&numero={numero}", arguments = listOf(facoltativo("id"), facoltativo("numero"))) { v ->
                SchermataRiepilogoRitardo(
                    app, v.arguments?.getString("id"), v.arguments?.getString("numero")?.toIntOrNull(),
                    onRimborsi = { nav.navigate("indennizzo") }, onIndietro = { nav.popBackStack() },
                )
            }
            composable("sveglia") {
                SchermataSveglia(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("lavoro") {
                SchermataViaggiLavoro(app = app, onIndietro = { nav.popBackStack() })
            }
            composable("orari") {
                SchermataOrariSalvati(app = app, onApri = { o -> nav.navigate("orario/${o.id}") }, onIndietro = { nav.popBackStack() })
            }
            composable("orario/{id}") { voceOrario ->
                SchermataOrarioSalvato(
                    app = app,
                    id = voceOrario.arguments?.getString("id").orEmpty(),
                    onTreno = apriTreno,
                    onCorsa = { riga -> nav.navigate("corsa/${riga.codiceOrigine}/${riga.numero}/${riga.dataPartenzaMs}") },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("abbonamento") {
                SchermataAbbonamento(
                    app = app,
                    stato = stato,
                    onBonus = { nav.navigate("bonus") },
                    onSpese = { nav.navigate("spese730") },
                    onCerca = { a ->
                        // «Cerca un treno»: Pianifica con le stazioni dell'abbonamento, nel verso del momento.
                        val ritorno = dati.ritornoDalle13 && OraRoma.daEpoch(adessoMs()).ora >= 13
                        piano.da = if (ritorno) a.a else a.da
                        piano.a = if (ritorno) a.da else a.a
                        vaiAScheda(nav, Scheda.PIANIFICA.rotta)
                    },
                    onAggiungi = { nav.navigate("abbonamento/nuovo") },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("abbonamento/nuovo") {
                SchermataNuovoAbbonamento(app = app, stato = stato, onFatto = { nav.popBackStack() }, onIndietro = { nav.popBackStack() })
            }
            composable("bonus") {
                SchermataBonus(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("spese730") {
                SchermataSpese730(app = app, stato = stato, onAggiungi = { nav.navigate("abbonamento/nuovo") }, onIndietro = { nav.popBackStack() })
            }
            composable("treno") {
                SchermataTreno(onIndietro = { nav.popBackStack() }, onCerca = { n -> nav.navigate("trenoNumero/$n") })
            }
            composable("trenoNumero/{numero}") { voceTreno ->
                val numero = voceTreno.arguments?.getString("numero")?.toIntOrNull() ?: 0
                SchermataTrenoNumero(
                    app = app, numero = numero, onIndietro = { nav.popBackStack() },
                    onIndennizzo = { n -> nav.navigate("indennizzo?numero=$n") }, onRiepilogo = { n -> nav.navigate("riepilogoRitardo?numero=$n") },
                )
            }
            composable("impostazioni") {
                SchermataImpostazioni(
                    app = app,
                    stato = stato,
                    onSincro = { nav.navigate("sincronizzazione") },
                    onFunzioni = { nav.navigate("funzioni") },
                    onAbbonamento = { nav.navigate("abbonamento") },
                    onMese = { nav.navigate("riepilogo/mese") },
                    onBonus = { nav.navigate("bonus") },
                    onSpese = { nav.navigate("spese730") },
                    onIndennizzo = { nav.navigate("indennizzo") },
                    onWidget = { nav.navigate("widget") },
                    onInformazioni = { nav.navigate("informazioni") },
                    onAssistente = { nav.navigate("assistente") },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("assistente") {
                SchermataAssistente(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("cambioOrario") {
                SchermataCambioOrario(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("accessibilita") {
                SchermataAccessibilita(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("puntualita") {
                SchermataPuntualita(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("lavori") {
                SchermataLavori(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("sincronizzazione") {
                ContenutoSincronizzazione(onAllinea = { nav.navigate("allinea") }, onCopie = { nav.navigate("copie") }, onIndietro = { nav.popBackStack() })
            }
            composable("copie") {
                SchermataCopie(app = app, onIndietro = { nav.popBackStack() })
            }
            composable("allinea") {
                SchermataAllinea(app = app, onIndietro = { nav.popBackStack() })
            }
            composable("funzioni") {
                SchermataFunzioni(
                    app = app,
                    stato = stato,
                    onVedi = { f ->
                        when (f) {
                            Funzione.RIEPILOGO -> nav.navigate("mattino")
                            Funzione.BONUS -> nav.navigate("bonus")
                            Funzione.SPESE -> nav.navigate("spese730")
                            Funzione.NOTA_SPESE -> nav.navigate("lavoro")
                            Funzione.LAVORI -> nav.navigate("lavori")
                            Funzione.SALA_BLU -> nav.navigate("accessibilita")
                            Funzione.CAMBIO_ORARIO -> nav.navigate("cambioOrario")
                            Funzione.MESE -> nav.navigate("riepilogo/mese")
                            Funzione.ANNO -> nav.navigate("riepilogo/anno")
                            else -> {}
                        }
                    },
                    onSveglia = { nav.navigate("sveglia") },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("informazioni") {
                SchermataInformazioni(
                    onFonti = { nav.navigate("fonti") },
                    onPrivacy = { nav.navigate("privacy") },
                    onPresentazione = { nav.navigate("primoAvvio") },
                    onIndietro = { nav.popBackStack() },
                )
            }
            composable("fonti") {
                var dataOrario by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) { dataOrario = app.dataOrario() }
                ContenutoFonti(onIndietro = { nav.popBackStack() }, dataOrario = dataOrario)
            }
            composable("privacy") {
                SchermataPrivacy(app = app, onFonti = { nav.navigate("fonti") }, onIndietro = { nav.popBackStack() })
            }
            composable("corsa/{origine}/{numero}/{data}") { voceCorsa ->
                val argomenti = voceCorsa.arguments
                SchermataCorsa(
                    app = app,
                    codiceOrigine = argomenti?.getString("origine").orEmpty(),
                    numero = argomenti?.getString("numero")?.toIntOrNull() ?: 0,
                    dataPartenzaMs = argomenti?.getString("data")?.toLongOrNull() ?: 0L,
                    onIndietro = { nav.popBackStack() },
                    onIndennizzo = { n -> nav.navigate("indennizzo?numero=$n") },
                    onRiepilogo = { n -> nav.navigate("riepilogoRitardo?numero=$n") },
                )
            }
        }
    }
}

/** La schermata non ha più i suoi dati: invece di una pagina bianca, quella di prima. */
@Composable
private fun TornaIndietro(nav: NavHostController) = LaunchedEffect(Unit) { nav.popBackStack() }

private fun vaiAScheda(nav: NavHostController, rotta: String) {
    if (nav.currentDestination?.route == rotta) return
    // Pianifica sta sempre in fondo: ci si torna, senza riaprire quello che c'era sopra.
    if (rotta == Scheda.PIANIFICA.rotta && nav.popBackStack(rotta, inclusive = false, saveState = true)) return
    nav.navigate(rotta) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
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
