package it.miotreno.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import it.miotreno.core.modello.Andamento
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Una riga di «Segui il treno»: titolo, spiegazione, interruttore. */
data class OpzioneVista(val titolo: String, val sotto: String, val acceso: Boolean)

/** Le scelte possibili, nell'ordine della tavola. */
enum class Opzione { PARTENZA, ARRIVO, USCIRE, BINARIO, RITARDO, COINCIDENZA, SVEGLIA, EVIDENZA }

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
                                    Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (scelto) p.selezione else p.chip)
                                        .selectable(selected = scelto, role = Role.RadioButton) { onAnticipo(m) }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(Testi.t(Chiave.MINUTI_PRIMA, m.toString()), style = stile(13, FontWeight.Medium, if (scelto) Color.White else p.suChip))
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
            }
        }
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

/** Cosa seguire: il primo treno (già trovato su ViaggiaTreno), dove sali e scendi, i treni dopo. */
data class RichiestaSegui(
    val titolo: String,
    val sottotitolo: String,
    val andamento: Andamento,
    /** Codici ViaggiaTreno; null = capolinea. */
    val sali: String?,
    val scendi: String?,
    val attesoA: String?,
    val seguenti: List<TrattoSeguente> = emptyList(),
)

/** Le righe con i nomi delle stazioni giuste. */
fun opzioniVista(r: RichiestaSegui, o: OpzioniSegui, minutiAPiedi: Int?): List<OpzioneVista> {
    val a = r.andamento
    val sali = (Seguito.fermata(a, r.sali) ?: a.fermate.firstOrNull())?.nomeBello ?: ""
    val scendi = (Seguito.fermata(a, r.scendi) ?: a.fermate.lastOrNull { !it.soppressa })?.nomeBello ?: ""
    val atteso = (Seguito.fermata(a, r.attesoA) ?: a.fermate.lastOrNull { !it.soppressa })?.nomeBello ?: ""
    return listOf(
        OpzioneVista(Testi.t(Chiave.OPZ_PARTENZA), Testi.t(Chiave.OPZ_PARTENZA_SOTTO), o.primaDellaPartenza),
        OpzioneVista(Testi.t(Chiave.OPZ_ARRIVO_A, atteso), Testi.t(Chiave.OPZ_ARRIVO_SOTTO), o.arrivoA),
        OpzioneVista(
            Testi.t(Chiave.OPZ_USCIRE),
            if (minutiAPiedi != null) Testi.t(Chiave.OPZ_USCIRE_SOTTO, minutiAPiedi.toString(), sali) else Testi.t(Chiave.OPZ_USCIRE_SENZA, sali),
            o.uscire && minutiAPiedi != null,
        ),
        OpzioneVista(Testi.t(Chiave.OPZ_BINARIO), Testi.t(Chiave.OPZ_BINARIO_SOTTO), o.binario),
        OpzioneVista(Testi.t(Chiave.OPZ_RITARDO), Testi.t(Chiave.OPZ_RITARDO_SOTTO), o.ritardo),
        OpzioneVista(Testi.t(Chiave.OPZ_COINCIDENZA), Testi.t(Chiave.OPZ_COINCIDENZA_SOTTO), o.coincidenza),
        OpzioneVista(Testi.t(Chiave.OPZ_SVEGLIA), Testi.t(Chiave.OPZ_SVEGLIA_SOTTO, scendi), o.sveglia),
        OpzioneVista(Testi.t(Chiave.OPZ_EVIDENZA), Testi.t(Chiave.OPZ_EVIDENZA_SOTTO), o.inEvidenza),
    )
}

fun OpzioniSegui.con(quale: Opzione, acceso: Boolean): OpzioniSegui = when (quale) {
    Opzione.PARTENZA -> copy(primaDellaPartenza = acceso)
    Opzione.ARRIVO -> copy(arrivoA = acceso)
    Opzione.USCIRE -> copy(uscire = acceso)
    Opzione.BINARIO -> copy(binario = acceso)
    Opzione.RITARDO -> copy(ritardo = acceso)
    Opzione.COINCIDENZA -> copy(coincidenza = acceso)
    Opzione.SVEGLIA -> copy(sveglia = acceso)
    Opzione.EVIDENZA -> copy(inEvidenza = acceso)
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
    var conta by remember { mutableIntStateOf(0) }

    LaunchedEffect(conta) {
        try {
            val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
            val codice = richiesta.sali ?: richiesta.andamento.fermate.firstOrNull()?.codice ?: return@LaunchedEffect
            val stazione = app.viaggiaTreno.posizioneStazione(codice) ?: return@LaunchedEffect
            piedi = minutiAPiedi(tu, stazione, app.dati.preferenzeViaggio.passo.metriAlMinuto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Senza posizione «Quando devo uscire» resta spento.
        }
    }
    val posizione = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { conta++ }
    val treno: () -> TrenoSeguito = {
        val a = richiesta.andamento
        Seguito.daAndamento(a).copy(
            sali = richiesta.sali,
            scendi = richiesta.scendi,
            attesoA = richiesta.attesoA,
            minutiAPiedi = piedi,
            partenzaMs = (Seguito.fermata(a, richiesta.sali) ?: a.fermate.firstOrNull())?.partenzaProgrammataMs,
            seguenti = richiesta.seguenti,
            opzioni = opzioni.copy(anticipoArrivo = anticipo, uscire = opzioni.uscire && piedi != null),
        )
    }
    val avvia: () -> Unit = {
        val t = treno()
        app.dati.segui(t)
        ServizioSegui.programma(contesto, t)
        ambito.launch { stato.hide() }.invokeOnCompletion { onChiudi() }
    }
    val notifiche = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { avvia() }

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
            opzioni = opzioniVista(richiesta, opzioni, piedi),
            anticipo = anticipo,
            onCambia = { quale, acceso ->
                opzioni = opzioni.con(quale, acceso)
                if (quale == Opzione.USCIRE && acceso && piedi == null) {
                    if (PosizioneTelefono.permesso(contesto)) {
                        conta++
                    } else {
                        posizione.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                    }
                }
            },
            onAnticipo = { anticipo = it },
            onAnteprima = { onAnteprima(treno()) },
            onFatto = {
                if (Build.VERSION.SDK_INT >= 33) notifiche.launch(Manifest.permission.POST_NOTIFICATIONS) else avvia()
            },
        )
    }
}
