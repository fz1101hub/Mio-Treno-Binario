package it.miotreno.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.calendario.Calendario
import it.miotreno.core.calendario.Proposta
import it.miotreno.core.vicino.UltimoTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.app.calendario.LettoreCalendario
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Funzione «Calendario»: per gli appuntamenti in altre città, il treno da prendere dalla stazione di casa. */
@Composable
fun SchedaCalendario(app: MioTrenoApp, casa: Stazione?) {
    val contesto = LocalContext.current
    var permesso by remember { mutableStateOf(LettoreCalendario.permesso(contesto)) }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concesso -> permesso = concesso }
    var proposte by remember { mutableStateOf<List<Proposta>?>(null) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(permesso, casa?.codice) {
        if (!permesso || casa == null) return@LaunchedEffect
        val adesso = adessoMs()
        val memoria = app.ultimeProposte
        if (memoria != null && adesso - memoria.first < 30 * 60_000L) {
            proposte = memoria.second
            return@LaunchedEffect
        }
        val appuntamenti = withContext(Dispatchers.IO) {
            LettoreCalendario.appuntamenti(contesto, adesso, adesso + Calendario.GIORNI * 86_400_000L)
        }
        val trovate = mutableListOf<Proposta>()
        for (a in Calendario.daGuardare(appuntamenti, adesso)) {
            try {
                Calendario.proponi(app.leFrecce, casa, a)?.let { trovate += it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
            }
        }
        app.ultimeProposte = adesso to trovate
        proposte = trovate
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val elenco = proposte
            when {
                !permesso -> {
                    Text(Testi.t(Chiave.CALENDARIO_PERMESSO))
                    TextButton(onClick = { chiedi.launch(android.Manifest.permission.READ_CALENDAR) }) {
                        Text(Testi.t(Chiave.CALENDARIO_CONSENTI))
                    }
                }
                casa == null -> Text(Testi.t(Chiave.NESSUNA_TRATTA), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco == null -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco.isEmpty() -> Text(
                    Testi.t(if (errore) Chiave.ERRORE_RETE else Chiave.CALENDARIO_NESSUNO),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> elenco.forEach { p ->
                    Column {
                        Text(p.appuntamento.titolo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(p.quando, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(p.treno, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Text(
                Testi.t(Chiave.CALENDARIO_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


/** Funzione «Non perdere l'ultimo treno»: gli ultimi due treni della sera per tornare a casa. */
@Composable
fun SchedaUltimo(app: MioTrenoApp, tratta: Tratta) {
    val verso = remember(tratta.id) { tratta.ritorno() }
    var treni by remember(tratta.id) { mutableStateOf<List<it.miotreno.core.fonti.Soluzione>?>(null) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(tratta.id) {
        try {
            treni = UltimoTreno.cerca(app.leFrecce, verso, adessoMs(), 2)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val elenco = treni
            when {
                elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco == null -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco.isEmpty() -> Text(Testi.t(Chiave.ULTIMO_NESSUNO), color = LocalColoriStato.current.avviso)
                else -> elenco.forEachIndexed { i, s ->
                    Text(
                        UltimoTreno.descrizione(s, verso),
                        style = if (i == elenco.lastIndex) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (i == elenco.lastIndex) FontWeight.Bold else null,
                    )
                }
            }
            Text(
                Testi.t(Chiave.ULTIMO_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
