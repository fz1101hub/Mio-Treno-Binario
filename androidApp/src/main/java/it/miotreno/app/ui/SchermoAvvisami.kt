package it.miotreno.app.ui

import it.miotreno.core.schermate.con
import it.miotreno.core.schermate.opzioniVista
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.app.segui.ServizioSegui
import it.miotreno.core.schermate.BigliettoVista
import it.miotreno.core.schermate.bigliettoVista
import it.miotreno.core.schermate.conTariffa
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tariffa
import it.miotreno.core.voce.Assistente
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Il foglio «Segui il treno» come nella tavola M3-Avvisami. */
@Composable
fun ContenutoAvvisami(
    titolo: String,
    sottotitolo: String,
    opzioni: List<OpzioneVista>,
    anticipo: Int,
    onCambia: (Opzione, Boolean) -> Unit,
    onAnticipo: (Int) -> Unit,
    onAnteprima: () -> Unit,
    onFatto: () -> Unit,
    modifier: Modifier = Modifier,
    /** I permessi che mancano, sopra i pulsanti. */
    avvisi: @Composable () -> Unit = {},
    /** «Il tuo biglietto»; null dove le regole non si conoscono. */
    biglietto: BigliettoVista? = null,
    onTariffa: (Tariffa?) -> Unit = {},
) {
    val p = colori
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.superficie)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).size(width = 32.dp, height = 4.dp).background(p.bordo, RoundedCornerShape(2.dp)))
        Text(titolo, style = stile(22, FontWeight.Medium, p.testo))
        TestoTratta(sottotitolo, stile(14, colore = p.testo2), righe = 2)
        Column(Modifier.padding(top = 6.dp)) {
            opzioni.forEachIndexed { i, o ->
                val quale = Opzione.entries[i]
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(o.titolo, style = stile(15, FontWeight.Medium, p.testo))
                            Text(o.sotto, style = stile(12, colore = p.testo2))
                        }
                        Interruttore(o.acceso, o.titolo) { onCambia(quale, it) }
                    }
                    if (quale == Opzione.ARRIVO && o.acceso) {
                        Row(
                            Modifier.padding(top = 4.dp, bottom = 8.dp).selectableGroup().semantics { contentDescription = Testi.t(Chiave.QUANTO_PRIMA) },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (m in listOf(5, 10, 15)) {
                                val scelto = m == anticipo
                                Box(
                                    Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(16.dp)).background(if (scelto) p.selezione else p.chip)
                                        .selectable(selected = scelto, role = Role.RadioButton) { onAnticipo(m) }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(Testi.t(Chiave.MINUTI_PRIMA, m.toString()), style = stile(13, FontWeight.Medium, if (scelto) p.suSelezione else p.suChip))
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
            }
        }
        if (biglietto != null) SceltaBiglietto(biglietto, onTariffa)
        avvisi()
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PulsanteContorno(Testi.t(Chiave.ANTEPRIMA), null, onAnteprima, Modifier.weight(1f))
            Row(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.primario)
                    .clickable(role = Role.Button, onClick = onFatto),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Testi.t(Chiave.FATTO), style = stile(15, FontWeight.Medium, p.suPrimario))
            }
        }
    }
}

/** Il tipo di biglietto, e che cosa permette quello scelto. */
@Composable
private fun SceltaBiglietto(b: BigliettoVista, onTariffa: (Tariffa?) -> Unit) {
    val p = colori
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(Testi.t(Chiave.TARIFFA_TITOLO), style = stile(15, FontWeight.Medium, p.testo))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = Testi.t(Chiave.TARIFFA_TITOLO) },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { b.scelte.forEachIndexed { i, s -> ChipScelta(s.nome, i == b.scelta) { onTariffa(s.tariffa) } } }
        Text(b.regola, style = stile(13, colore = p.testo2))
    }
}

/**
 * Il foglio collegato ai dati: conta i minuti a piedi fino a dove sali (con la posizione e il tuo passo), e con
 * «Fatto» inizia a seguire il treno con le scelte fatte.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoglioAvvisami(app: MioTrenoApp, richiesta: RichiestaSegui, onChiudi: () -> Unit, onAnteprima: (TrenoSeguito) -> Unit) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    val stato = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var opzioni by remember { mutableStateOf(OpzioniSegui(coincidenza = richiesta.seguenti.isNotEmpty())) }
    var anticipo by remember { mutableIntStateOf(10) }
    var piedi by remember { mutableStateOf<Int?>(null) }
    var tariffa by remember { mutableStateOf<Tariffa?>(null) }
    var conta by remember { mutableIntStateOf(0) }

    LaunchedEffect(conta) {
        try {
            val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
            val codice = richiesta.sali ?: richiesta.andamento.fermate.firstOrNull()?.codice ?: return@LaunchedEffect
            val stazione = app.viaggiaTreno.posizioneStazione(codice) ?: return@LaunchedEffect
            // Da un'altra città i minuti a piedi non dicono niente.
            piedi = Assistente.minutiUtili(tu, stazione, app.dati.preferenzeViaggio.passo.metriAlMinuto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Senza posizione «Quando devo uscire» resta spento.
        }
    }
    val posizione = rememberPermesso(*PERMESSI_POSIZIONE) { conta++ }
    val esatte = alRitorno { sveglieEsatte(contesto) }
    val lontano = (richiesta.partenzaMs ?: 0L) - adessoMs() > 60 * 60_000L
    val treno: () -> TrenoSeguito = { richiesta.treno(opzioni, anticipo, piedi).conTariffa(tariffa) }
    val avvia: () -> Unit = {
        val t = treno()
        app.dati.segui(t)
        ServizioSegui.programma(contesto, t)
        ambito.launch { stato.hide() }.invokeOnCompletion { onChiudi() }
    }
    val conNotifiche = rememberConNotifiche()

    ModalBottomSheet(
        onDismissRequest = onChiudi,
        sheetState = stato,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colori.superficie,
        scrimColor = Color(0x7A10231B),
        dragHandle = null,
    ) {
        ContenutoAvvisami(
            titolo = richiesta.titolo,
            sottotitolo = richiesta.sottotitolo,
            opzioni = opzioniVista(richiesta, opzioni, piedi, iphone = false),
            anticipo = anticipo,
            onCambia = { quale, acceso ->
                opzioni = opzioni.con(quale, acceso)
                if (quale == Opzione.USCIRE && acceso && piedi == null) {
                    if (PosizioneTelefono.permesso(contesto)) conta++ else posizione()
                }
            },
            onAnticipo = { anticipo = it },
            biglietto = bigliettoVista(richiesta, tariffa),
            onTariffa = { tariffa = it },
            onAnteprima = { onAnteprima(treno()) },
            onFatto = {
                conNotifiche(avvia)
            },
            avvisi = {
                RiquadroNotificheSpente(Modifier.padding(top = 8.dp))
                if (!esatte && lontano) RiquadroPermesso(Testi.t(Chiave.SEGUI_SVEGLIE), { apriPermessoSveglie(contesto) }, Modifier.padding(top = 8.dp))
            },
        )
    }
}
