package it.miotreno.wear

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = application as MioTrenoWear
        setContent {
            MaterialTheme(colors = coloriOrologio) {
                AppOrologio(app)
            }
        }
    }
}

@Composable
fun AppOrologio(app: MioTrenoWear) {
    val stato by app.stato.collectAsStateWithLifecycle()
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    var scelta by remember { mutableStateOf<Stazione?>(null) }
    val stazione = scelta
    if (stazione != null) {
        BackHandler { scelta = null }
        Partenze(app, stazione)
    } else {
        Stazioni(preferite) { scelta = it }
    }
}

@Composable
private fun Stazioni(preferite: List<Stazione>, onScelta: (Stazione) -> Unit) {
    val lista = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = lista) }) {
        if (preferite.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(Testi.t(Chiave.APRI_PREFERITI), textAlign = TextAlign.Center)
            }
        } else {
            ScalingLazyColumn(state = lista, modifier = Modifier.fillMaxSize()) {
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
    LaunchedEffect(stazione.codice) {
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
        riga.ritardo <= 0 -> "0′" to Verde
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
