package it.miotreno.wear

import kotlinx.coroutines.CoroutineScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Colors
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.core.schermate.Polso
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val coloriOrologio = Colors(
    primary = Color(0xFF7EE2B0),
    primaryVariant = Color(0xFF00703E),
    onPrimary = Color(0xFF003A28),
)

private val Arancione = Color(0xFFFFB86B)
private val Rosso = Color(0xFFFFB4AB)
private val Verde = Color(0xFF7EE2B0)

class MainActivity : ComponentActivity() {
    /** Quante volte si è toccato «Segui» nel riquadro: ogni tocco ricomincia da lì, anche con l'app già aperta. */
    private var tocchi by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(SEGUI, false)) tocchi++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        Testi.unisciNumeri = true
        val app = application as MioTrenoWear
        if (savedInstanceState == null && intent?.getBooleanExtra(SEGUI, false) == true) tocchi = 1
        setContent {
            MaterialTheme(colors = coloriOrologio) {
                key(tocchi) { AppOrologio(app, tocchi > 0) }
            }
        }
    }

    companion object {
        /** Dal tile: segue subito il prossimo treno della prima tratta. */
        const val SEGUI = "it.miotreno.wear.SEGUI"
    }
}

@Composable
fun AppOrologio(app: MioTrenoWear, segui: Boolean = false) {
    val stato by app.stato.collectAsStateWithLifecycle()
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    var scelta by remember { mutableStateOf<Stazione?>(null) }
    var trattaScelta by remember { mutableStateOf(if (segui) tratte.firstOrNull() else null) }
    // «Segui» toccato nel riquadro vale una volta sola, per quella tratta.
    var daSeguire by remember { mutableStateOf(segui) }
    val stazione = scelta
    val tratta = trattaScelta
    when {
        stazione != null -> {
            BackHandler { scelta = null }
            Partenze(app, stazione)
        }
        tratta != null -> {
            BackHandler {
                trattaScelta = null
                daSeguire = false
            }
            TrattaOrologio(app, tratta, daSeguire) { daSeguire = false }
        }
        else -> Stazioni(tratte, preferite, onTratta = { trattaScelta = it }) { scelta = it }
    }
}

/** Come LaunchedEffect, ma si ferma quando l'orologio spegne lo schermo o si torna al quadrante. */
@Composable
private fun MentreSiVede(chiave: Any?, blocco: suspend CoroutineScope.() -> Unit) {
    val ciclo = LocalLifecycleOwner.current
    LaunchedEffect(ciclo, chiave) { ciclo.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED, blocco) }
}

@Composable
private fun Stazioni(tratte: List<Tratta>, preferite: List<Stazione>, onTratta: (Tratta) -> Unit, onScelta: (Stazione) -> Unit) {
    val lista = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = lista) }) {
        if (preferite.isEmpty() && tratte.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(Testi.t(Chiave.APRI_PREFERITI), textAlign = TextAlign.Center)
            }
        } else {
            ScalingLazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
                if (tratte.isNotEmpty()) {
                    item { ListHeader { Text(Testi.t(Chiave.LE_TUE_TRATTE)) } }
                    items(tratte) { t ->
                        Chip(
                            onClick = { onTratta(t) },
                            label = { Text(t.nomeBreve, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            colors = ChipDefaults.primaryChipColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item { ListHeader { Text(Testi.t(Chiave.SCHEDA_PREFERITI)) } }
                items(preferite) { s ->
                    Chip(
                        onClick = { onScelta(s) },
                        label = { Text(s.nomeBello, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun Partenze(app: MioTrenoWear, stazione: Stazione) {
    var righe by remember { mutableStateOf<List<RigaTabellone>?>(null) }
    var errore by remember { mutableStateOf(false) }
    MentreSiVede(stazione.codice) {
        while (true) {
            try {
                righe = app.viaggiaTreno.tabelloneConRitardatari(TipoTabellone.PARTENZE, stazione.codice).take(8)
                errore = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (righe == null) errore = true
            }
            delay(60_000)
        }
    }
    val lista = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = lista) }) {
        val elenco = righe
        when {
            errore -> Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(Testi.t(Chiave.ERRORE_RETE), textAlign = TextAlign.Center)
            }
            elenco == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> ScalingLazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
                item { ListHeader { Text(stazione.nomeBello, maxLines = 2, textAlign = TextAlign.Center) } }
                if (elenco.isEmpty()) item { Text(Testi.t(Chiave.NESSUN_TRENO), textAlign = TextAlign.Center) }
                items(elenco) { riga -> RigaOrologio(riga) }
            }
        }
    }
}

@Composable
private fun RigaOrologio(riga: RigaTabellone) {
    val (testoRitardo, colore) = when {
        riga.soppresso -> Testi.t(Chiave.SOPPRESSO) to Rosso
        riga.ritardo <= 0 -> TestoRitardo.numero(riga.ritardo) to Verde
        riga.ritardo < 10 -> Testi.t(Chiave.RITARDO_MINUTI, riga.ritardo.toString()) to Arancione
        else -> Testi.t(Chiave.RITARDO_MINUTI, riga.ritardo.toString()) to Rosso
    }
    Chip(
        onClick = {},
        colors = ChipDefaults.secondaryChipColors(),
        modifier = Modifier.fillMaxWidth(),
        label = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(riga.orario, fontWeight = FontWeight.Bold)
                Text(testoRitardo, color = colore, fontWeight = FontWeight.Bold)
            }
        },
        secondaryLabel = {
            Column {
                Text(riga.luogoBello, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val binario = riga.binario
                if (binario != null) Text(Testi.t(Chiave.BINARIO, binario), color = if (riga.binarioCambiato) Arancione else Color.Unspecified)
            }
        },
    )
}

/** I prossimi treni di una tratta nel verso del momento, e «Segui» per ricevere gli avvisi (tavola M3-Orologio). */
@Composable
private fun TrattaOrologio(app: MioTrenoWear, salvata: Tratta, seguiSubito: Boolean, onSeguito: () -> Unit) {
    var treni by remember { mutableStateOf<List<ProssimoTreno>?>(null) }
    var errore by remember { mutableStateOf(false) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    var daFare by remember { mutableStateOf(seguiSubito) }
    val tratta = remember(salvata.id) { salvata.versoDelMomento(adessoMs(), app.dati.ritornoDalle13) }
    suspend fun segui(p: ProssimoTreno) {
        messaggio = try {
            val treno = Polso.daSeguire(app.viaggiaTreno, p, tratta)
            if (treno == null) Testi.t(Chiave.POLSO_NON_TROVATO)
            else if (app.segui(treno)) Testi.t(Chiave.POLSO_SEGUO) else Testi.t(Chiave.ERRORE_RETE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Testi.t(Chiave.ERRORE_RETE)
        }
    }
    MentreSiVede(tratta.id) {
        while (true) {
            try {
                val trovati = app.treni(tratta, 3)
                treni = trovati
                errore = false
                if (daFare) {
                    daFare = false
                    onSeguito()
                    // A parte: se intanto lo schermo si spegne, la richiesta va avanti lo stesso.
                    trovati.firstOrNull { !it.soppresso }?.let { ambito.launch { segui(it) } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (treni == null) errore = true
            }
            delay(60_000)
        }
    }
    val lista = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = lista) }) {
        val elenco = treni
        when {
            errore -> Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(Testi.t(Chiave.ERRORE_RETE), textAlign = TextAlign.Center)
            }
            elenco == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> ScalingLazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
                item { ListHeader { Text(tratta.nomeBreve, maxLines = 2, textAlign = TextAlign.Center, color = Verde) } }
                if (elenco.isEmpty()) item { Text(Polso.vuoto(tratta), textAlign = TextAlign.Center) }
                items(elenco) { p -> RigaCorsa(Polso.corsa(p)) }
                val primo = elenco.firstOrNull { !it.soppresso }
                if (primo != null) {
                    item {
                        Chip(
                            onClick = { ambito.launch { segui(primo) } },
                            label = { Text(Testi.t(Chiave.POLSO_SEGUI), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), fontWeight = FontWeight.Bold) },
                            colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF00703E), contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                messaggio?.let { m -> item { Text(m, textAlign = TextAlign.Center, style = MaterialTheme.typography.caption2) } }
            }
        }
    }
}

/** «17:40 +5′» e sotto «FR 9518 · bin. 12». */
@Composable
private fun RigaCorsa(c: CorsaBreve) {
    Chip(
        onClick = {},
        colors = ChipDefaults.secondaryChipColors(),
        modifier = Modifier.fillMaxWidth(),
        label = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.ora, fontWeight = FontWeight.Bold)
                Text(c.ritardoTesto, color = Color(c.gravita.argb), fontWeight = FontWeight.Bold)
            }
        },
        secondaryLabel = { Text(c.sotto, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}
