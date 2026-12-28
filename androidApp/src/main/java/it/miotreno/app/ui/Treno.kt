@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import it.miotreno.core.stima.TrenoPossibile
import it.miotreno.core.stima.SuCheTreno
import it.miotreno.core.stima.EsitoSuCheTreno
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.schermate.datiTreno
import it.miotreno.core.schermate.trenoPreferitoDa
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import androidx.compose.material3.Button
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.stima.Stima
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.app.segui.ServizioSegui
import it.miotreno.core.modello.Andamento
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Cerca un treno per numero, o lo riconosce da dove si è. */
@Composable
fun SchermataTreno(app: MioTrenoApp, onIndietro: () -> Unit, onCerca: (Int) -> Unit) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    val tastiera = LocalSoftwareKeyboardController.current
    var testo by rememberSaveable { mutableStateOf("") }
    var cerco by remember { mutableStateOf(false) }
    // Resta mentre si guarda un treno trovato: se non è lui si torna agli altri.
    var esito by rememberSaveable(stateSaver = ricordo(EsitoSuCheTreno.serializer())) { mutableStateOf<EsitoSuCheTreno?>(null) }
    val campo = remember { FocusRequester() }
    // Tornando da un treno trovato la tastiera coprirebbe gli altri.
    LaunchedEffect(Unit) { if (esito == null) runCatching { campo.requestFocus() } }
    val riconosci: () -> Unit = {
        tastiera?.hide()
        cerco = true
        ambito.launch {
            val r = PosizioneTelefono.rilevamento(contesto)
            esito = if (r == null) EsitoSuCheTreno("", emptyList(), Testi.t(Chiave.STIMA_NO_POSIZIONE)) else SuCheTreno.riconosci(app.viaggiaTreno, r)
            cerco = false
        }
    }
    val permesso = rememberPermesso(*PERMESSI_POSIZIONE) { dato -> if (dato) riconosci() }
    ContenutoCercaTreno(
        testo, { testo = it }, campo, cerco, esito,
        onIndietro = onIndietro,
        onCerca = { testo.trim().toIntOrNull()?.let(onCerca) },
        onSuCheTreno = { if (PosizioneTelefono.permesso(contesto)) riconosci() else permesso() },
        onTreno = onCerca,
    )
}

/** La ricerca per numero e «Su che treno sono?», senza dati né posizione. */
@Composable
fun ContenutoCercaTreno(
    testo: String,
    onTesto: (String) -> Unit,
    campo: FocusRequester,
    cerco: Boolean,
    esito: EsitoSuCheTreno?,
    onIndietro: () -> Unit = {},
    onCerca: () -> Unit = {},
    onSuCheTreno: () -> Unit = {},
    onTreno: (Int) -> Unit = {},
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.CERCA_TRENO_NUMERO), onIndietro)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                value = testo,
                onValueChange = { nuovo -> onTesto(nuovo.filter { it.isDigit() }.take(6)) },
                label = { Text(Testi.t(Chiave.CERCA_TRENO)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = p.bordo,
                    focusedBorderColor = p.primario,
                    unfocusedContainerColor = p.superficie,
                    focusedContainerColor = p.superficie,
                ),
                leadingIcon = { Icon(Icone.Treno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(22.dp)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onCerca() }),
                modifier = Modifier.fillMaxWidth().focusRequester(campo),
            )
            PulsantePieno(Testi.t(Chiave.CERCA), onCerca, abilitato = testo.isNotBlank())
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.barra)
                    .clickable(enabled = !cerco, role = Role.Button, onClick = onSuCheTreno).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icone.Mirino, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(Testi.t(Chiave.SU_CHE_TRENO), style = stile(15, FontWeight.Bold, p.testo))
                    Text(Testi.t(if (cerco) Chiave.SU_CHE_TRENO_CERCO else Chiave.SU_CHE_TRENO_SOTTO), style = stile(12, colore = p.testo2))
                }
                Icon(if (esito == null) Icone.Avanti else Icone.Ricarica, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
            }
            if (cerco) Attesa()
            else if (esito != null) TreniQui(esito, onTreno)
        }
    }
}

@Composable
private fun TreniQui(esito: EsitoSuCheTreno, onTreno: (Int) -> Unit) {
    val p = colori
    val messaggio = esito.messaggio
    if (messaggio != null) {
        Text(messaggio, style = stile(14, colore = p.testo2))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitoloSezioneLink(esito.titolo)
        ElencoUnito { for (t in esito.treni) RigaTrenoQui(t) { onTreno(t.numero) } }
        Text(Testi.t(Chiave.SU_CHE_TRENO_TOCCA), style = stile(13, colore = p.testo2))
    }
}

@Composable
private fun RigaTrenoQui(t: TrenoPossibile, onClick: () -> Unit) {
    val p = colori
    val descrizione = listOf(t.nome, t.verso, t.dove, ritardoAParole(t.ritardo, storico = false, soppresso = false)).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).height(IntrinsicSize.Min).background(p.superficie).clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = descrizione
                role = Role.Button
            },
    ) {
        Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.nome, style = stile(16, FontWeight.Medium, p.testo))
            Text(t.verso.replaceFirstChar { it.uppercase() }, style = stile(14, colore = p.testo))
            Text(t.dove.replaceFirstChar { it.uppercase() }, style = stile(12, colore = p.testo2))
        }
        DivisoreTratteggiato()
        ColonnaRitardoTratta(t.ritardo, storico = false, soppresso = false)
    }
}

/** Una corsa aperta dal tabellone. */
@Composable
fun SchermataCorsa(
    app: MioTrenoApp,
    codiceOrigine: String,
    numero: Int,
    dataPartenzaMs: Long,
    onIndietro: () -> Unit,
    onIndennizzo: (Andamento) -> Unit = {},
    onRiepilogo: (Andamento) -> Unit = {},
) = SchermataAndamento(app, numero, onIndietro, onIndennizzo, onRiepilogo) { app.viaggiaTreno.andamento(codiceOrigine, numero, dataPartenzaMs) }

/** Un treno aperto da una soluzione di viaggio: la corsa di oggi con quel numero. */
@Composable
fun SchermataTrenoNumero(
    app: MioTrenoApp, numero: Int, onIndietro: () -> Unit, onIndennizzo: (Andamento) -> Unit = {}, onRiepilogo: (Andamento) -> Unit = {},
) {
    // Due imprese possono dare lo stesso numero a due treni: si mostra il primo e si offre l'altro.
    var trovati by remember(numero) { mutableStateOf<List<Andamento>>(emptyList()) }
    var scelto by rememberSaveable(numero) { mutableStateOf<String?>(null) }
    fun chiave(a: Andamento) = ViaggiaTreno.chiaveCorsa(a)
    key(scelto) {
        SchermataAndamento(
            app, numero, onIndietro, onIndennizzo, onRiepilogo,
            altri = trovati.filter { a -> chiave(a) != (scelto ?: trovati.firstOrNull()?.let(::chiave)) }.map { a -> a to { scelto = chiave(a) } },
        ) {
            trovati = app.viaggiaTreno.andamentiDiOggi(numero)
            trovati.firstOrNull { chiave(it) == scelto } ?: trovati.firstOrNull()
        }
    }
}

@Composable
private fun SchermataAndamento(
    app: MioTrenoApp, numero: Int, onIndietro: () -> Unit, onIndennizzo: (Andamento) -> Unit, onRiepilogo: (Andamento) -> Unit,
    /** Gli altri treni con lo stesso numero, oggi. */
    altri: List<Pair<Andamento, () -> Unit>> = emptyList(),
    carica: suspend () -> Andamento?,
) {
    var giro by remember { mutableIntStateOf(0) }
    var caricamento by remember { mutableStateOf<Caricamento<Andamento?>>(Caricamento.InCorso) }
    val stato by app.stato.collectAsStateWithLifecycle()
    val contesto = LocalContext.current
    val seguito = remember(stato) { app.dati.trenoSeguito(adessoMs()) }
    val stimaAttiva = remember(stato) { app.dati.attiva(Funzione.STIMA) }
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }
    // «Anteprima»: si è già sulla corsa dal vivo, basta chiudere il foglio.
    richiesta?.let { r -> FoglioAvvisami(app, r, onChiudi = { richiesta = null }, onAnteprima = { richiesta = null }) }

    MentreSiVede(giro) {
        while (true) {
            try {
                caricamento = Caricamento.Pronto(carica(), adessoMs())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (caricamento !is Caricamento.Pronto) caricamento = Caricamento.Errore(e.message ?: "")
            }
            delay(60_000)
        }
    }

    val p = colori
    val seguiOSmetti: (Andamento) -> Unit = { a ->
        val questo = seguito != null && seguito.numero == a.numero && seguito.dataPartenzaMs == a.dataPartenzaMs
        if (questo) {
            app.dati.smettiDiSeguire()
            ServizioSegui.ferma(contesto)
        } else {
            richiesta = RichiestaSegui.perTreno(a)
        }
    }
    when (val c = caricamento) {
        is Caricamento.Pronto -> {
            val a = c.dati
            if (a == null) {
                Column(Modifier.fillMaxSize().background(p.sfondo)) {
                    TestataIndietro(numero.toString(), onIndietro)
                    Messaggio(Testi.t(Chiave.TRENO_NON_TROVATO))
                }
            } else {
                val questo = seguito != null && seguito.numero == a.numero && seguito.dataPartenzaMs == a.dataPartenzaMs
                val preferito = remember(stato, a.numero) { app.dati.trenoPreferito(a.numero) }
                ContenutoTreno(
                    d = datiTreno(a, c.quandoMs, preferito, questo),
                    azioni = AzioniTreno(
                        onIndietro = onIndietro,
                        onPreferito = {
                            if (preferito) {
                                app.dati.togliTrenoPreferito(a.numero)
                            } else {
                                val ok = app.dati.aggiungiTrenoPreferito(trenoPreferitoDa(a))
                                if (!ok) android.widget.Toast.makeText(contesto, Testi.t(Chiave.PREFERITI_PIENI), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        onAvvisami = {
                            when {
                                questo || (!a.soppresso && !a.arrivato) -> seguiOSmetti(a)
                                else -> Toast.makeText(contesto, Testi.t(if (a.soppresso) Chiave.TRENO_NON_SI_SEGUE else Chiave.TRENO_GIA_ARRIVATO), Toast.LENGTH_SHORT).show()
                            }
                        },
                    ),
                    extra = {
                        if (altri.isNotEmpty()) {
                            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                GruppoRighe {
                                    altri.forEachIndexed { i, (altro, apri) ->
                                        val parte = altro.fermate.firstOrNull()?.partenzaProgrammataMs?.let(OraRoma::oraMinuti).orEmpty()
                                        RigaVoce(NomiStazioni.tratta(NomiStazioni.bello(altro.origine), NomiStazioni.bello(altro.destinazione)), Testi.t(Chiave.STESSO_NUMERO, parte), i == 0) { apri() }
                                    }
                                }
                            }
                        }
                        // Funzione «Stima»: solo se il treno è tra due fermate.
                        if (stimaAttiva && Stima.tratto(a) != null) RigaStima(app, a)
                        // Treno arrivato in ritardo (o soppresso): il riepilogo da mostrare e che cosa spetta con un biglietto singolo.
                        val spetta = IndennizzoTreno.esito(a)
                        if (spetta != null || a.soppresso || (a.arrivato && a.ritardo >= 5)) {
                            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                GruppoRighe {
                                    if (spetta != null) RigaVoce(spetta.titolo, spetta.condizione, true, coloreNota = p.testo2) { onIndennizzo(a) }
                                    RigaVoce(Testi.t(Chiave.RITARDO_TITOLO), Testi.t(Chiave.RITARDO_APRI), spetta == null) { onRiepilogo(a) }
                                }
                            }
                        }
                    },
                )
            }
        }
        is Caricamento.InCorso -> Column(Modifier.fillMaxSize().background(p.sfondo)) {
            TestataIndietro(numero.toString(), onIndietro)
            Attesa()
        }
        is Caricamento.Errore -> Column(Modifier.fillMaxSize().background(p.sfondo)) {
            TestataIndietro(numero.toString(), onIndietro)
            Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA)) { giro++ }
        }
    }
}



/** Funzione «Stima»: alla richiesta, confronta la posizione del telefono con l'orario del tratto. */
@Composable
private fun RigaStima(app: MioTrenoApp, a: Andamento) {
    val p = colori
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var testo by remember(a.numero) { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    val calcola: () -> Unit = {
        inCorso = true
        ambito.launch {
            val posizione = PosizioneTelefono.attuale(contesto)
            testo = if (posizione == null) {
                Testi.t(Chiave.STIMA_NO_POSIZIONE)
            } else {
                val minuti = runCatching { Stima.stima(app.viaggiaTreno, a, posizione, adessoMs()) }.getOrNull()
                if (minuti == null) Testi.t(Chiave.STIMA_LONTANO) else Stima.testo(minuti)
            }
            inCorso = false
        }
    }
    val permesso = rememberPermesso(*PERMESSI_POSIZIONE) { dato -> if (dato) calcola() }
    // Come «Stima dalla tua posizione» della tavola In viaggio.
    val forma = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(forma).background(p.barra, forma)
            .clickable(enabled = !inCorso, role = Role.Button, onClickLabel = Testi.t(Chiave.STIMA_CALCOLA)) {
                if (PosizioneTelefono.permesso(contesto)) calcola() else permesso()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icone.Segnaposto, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(testo ?: Testi.t(Chiave.STIMA_TITOLO), style = stile(14, FontWeight.Bold, p.testo))
            Text(Testi.t(if (testo != null) Chiave.STIMA_NOTA else Chiave.STIMA_SPENTA_SOTTO), style = stile(12, colore = p.testo2))
        }
        Icon(if (testo == null) Icone.Avanti else Icone.Ricarica, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
    }
}
