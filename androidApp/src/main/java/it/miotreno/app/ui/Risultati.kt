@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.funzioni.Funzione
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

@Composable
fun SchermataRisultati(app: MioTrenoApp, piano: PianoViaggio, onTreno: (Int) -> Unit, onIndietro: () -> Unit) {
    val da = piano.da
    val a = piano.a
    val soluzioni = remember { mutableStateListOf<Soluzione>() }
    var stato by remember { mutableStateOf<Caricamento<Unit>>(Caricamento.InCorso) }
    var ancora by remember { mutableStateOf(false) }
    var ids by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    var aperta by remember { mutableStateOf<Soluzione?>(null) }

    LaunchedEffect(giro) {
        if (da == null || a == null) return@LaunchedEffect
        stato = Caricamento.InCorso
        try {
            val idDa = app.leFrecce.idDi(da)
            val idA = app.leFrecce.idDi(a)
            if (idDa == null || idA == null) {
                stato = Caricamento.Errore("id")
                return@LaunchedEffect
            }
            ids = idDa to idA
            soluzioni.clear()
            soluzioni.addAll(app.leFrecce.soluzioni(idDa, idA, piano.quandoMs()))
            stato = Caricamento.Pronto(Unit, adessoMs())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            stato = Caricamento.Errore(e.message ?: "")
        }
    }
    LaunchedEffect(ancora) {
        if (!ancora) return@LaunchedEffect
        val coppia = ids
        val ultima = soluzioni.lastOrNull()
        if (coppia != null && ultima != null) {
            try {
                val nuove = app.leFrecce.soluzioni(coppia.first, coppia.second, ultima.partenzaMs + 60_000L)
                val viste = soluzioni.map { it.partenzaMs to it.arrivoMs }.toSet()
                soluzioni.addAll(nuove.filter { (it.partenzaMs to it.arrivoMs) !in viste })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // le soluzioni già mostrate restano
            }
        }
        ancora = false
    }

    val statoDati by app.stato.collectAsStateWithLifecycle()
    val salvata = remember(statoDati) { da != null && a != null && app.dati.haTratta(da, a) }
    val salaBlu = remember(statoDati) { app.dati.attiva(Funzione.SALA_BLU) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(listOfNotNull(da?.nomeBello, a?.nomeBello).joinToString(" → ")) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
            actions = {
                if (da != null && a != null) {
                    IconButton(onClick = {
                        if (salvata) {
                            app.dati.tratte().firstOrNull { it.da.codice == da.codice && it.a.codice == a.codice }
                                ?.let { app.dati.togliTratta(it.id) }
                        } else {
                            app.dati.aggiungiTratta(da, a)
                        }
                    }) {
                        Icon(
                            if (salvata) Icons.Filled.Star else Icons.Outlined.Star,
                            contentDescription = Testi.t(if (salvata) Chiave.TOGLI_TRATTA else Chiave.SALVA_TRATTA),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (stato is Caricamento.Pronto && soluzioni.isNotEmpty()) {
                        MenuSalvaOrario { app.orari.salvaSoluzioni(da, a, soluzioni.toList(), adessoMs()) }
                    }
                }
            },
        )
        when (val c = stato) {
            is Caricamento.InCorso -> Attesa()
            is Caricamento.Errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA)) { giro++ }
            is Caricamento.Pronto -> {
                if (soluzioni.isEmpty()) {
                    Messaggio(Testi.t(Chiave.NESSUNA_SOLUZIONE))
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                        // Funzione «Accessibilità e Sala Blu»: il promemoria per prenotare l'assistenza.
                        if (salaBlu) {
                            item {
                                Text(
                                    Testi.t(Chiave.SALA_BLU_PROMEMORIA),
                                    color = LocalColoriStato.current.avviso,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(LocalColoriStato.current.avvisoSfondo, RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                        items(soluzioni) { s ->
                            SchedaSoluzione(
                                s = s,
                                aperta = aperta == s,
                                onClick = { aperta = if (aperta == s) null else s },
                                onTreno = onTreno,
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                        item {
                            OutlinedButton(
                                onClick = { ancora = true },
                                enabled = !ancora,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(Testi.t(Chiave.ALTRE_SOLUZIONI)) }
                            Text(
                                Testi.t(Chiave.FONTE_LE_FRECCE),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                            if (c.quandoMs > 0) Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SchedaSoluzione(s: Soluzione, aperta: Boolean, onClick: () -> Unit, onTreno: (Int) -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${s.partenza} → ${s.arrivo}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                s.prezzoCentesimi?.let {
                    Text(
                        Testi.t(Chiave.PREZZO_DA, Formati.euro(it)),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                Formati.durata(s.durataMinuti) + " · " + Formati.cambi(s.cambi),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(s.tratte.joinToString(" · ") { it.nomeTreno }, style = MaterialTheme.typography.bodyMedium)
            if (aperta) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                s.tratte.forEachIndexed { i, t ->
                    if (i > 0) {
                        Text(
                            Testi.t(Chiave.CAMBIO_A, t.origine),
                            style = MaterialTheme.typography.labelMedium,
                            color = LocalColoriStato.current.avviso,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    Text("${t.partenza} ${t.origine}", style = MaterialTheme.typography.bodyLarge)
                    Text("${t.arrivo} ${t.destinazione}", style = MaterialTheme.typography.bodyLarge)
                    val numero = t.numero
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOf(t.categoria, t.nomeTreno).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (numero != null) {
                            TextButton(onClick = { onTreno(numero) }) { Text(Testi.t(Chiave.STATO_TRENO)) }
                        }
                    }
                }
            }
        }
    }
}
