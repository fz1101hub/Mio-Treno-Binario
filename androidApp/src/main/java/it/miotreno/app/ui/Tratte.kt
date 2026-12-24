package it.miotreno.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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
        // Con un errore di rete la prossima volta si riprova: «nessuna proposta» non si tiene in memoria.
        if (!errore) app.ultimeProposte = adesso to trovate
        proposte = trovate
    }
    val p = colori
    Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val elenco = proposte
        when {
            !permesso -> {
                Text(Testi.t(Chiave.CALENDARIO_PERMESSO), style = stile(14, colore = p.testo))
                PulsanteContorno(Testi.t(Chiave.CALENDARIO_CONSENTI), null, { chiedi.launch(android.Manifest.permission.READ_CALENDAR) }, Modifier.fillMaxWidth())
            }
            casa == null -> Text(Testi.t(Chiave.NESSUNA_TRATTA), style = stile(14, colore = p.testo2))
            elenco == null -> Text("…", style = stile(14, colore = p.testo2))
            elenco.isEmpty() -> Text(
                Testi.t(if (errore) Chiave.ERRORE_RETE else Chiave.CALENDARIO_NESSUNO), style = stile(14, colore = p.testo2),
            )
            else -> elenco.forEach { x ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(x.appuntamento.titolo, style = stile(15, FontWeight.Medium, p.testo))
                    Text(x.quando, style = stile(12, colore = p.testo2))
                    Text(x.treno, style = stile(14, colore = p.testo))
                }
            }
        }
        Text(
            Testi.t(Chiave.CALENDARIO_NOTA), style = stile(12, colore = p.testo2),
        )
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
    val p = colori
    Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val elenco = treni
        when {
            elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), style = stile(14, colore = p.testo2))
            elenco == null -> Text("…", style = stile(14, colore = p.testo2))
            elenco.isEmpty() -> Text(Testi.t(Chiave.ULTIMO_NESSUNO), style = stile(14, colore = p.avviso))
            else -> elenco.forEachIndexed { i, s ->
                Text(UltimoTreno.descrizione(s, verso), style = stile(15, if (i == elenco.lastIndex) FontWeight.Bold else FontWeight.Normal, p.testo))
            }
        }
        Text(
            Testi.t(Chiave.ULTIMO_NOTA), style = stile(12, colore = p.testo2),
        )
    }
}
