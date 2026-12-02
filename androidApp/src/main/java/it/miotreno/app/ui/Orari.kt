@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orari.OrarioSalvato
import it.miotreno.core.orari.TipoOrario
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Per te › Orari salvati: le fotografie dell'orario, dal più recente. */
@Composable
fun SchermataOrariSalvati(app: MioTrenoApp, onApri: (OrarioSalvato) -> Unit, onIndietro: () -> Unit) {
    val orari by app.orariSalvati.collectAsStateWithLifecycle()
    val adesso = remember(orari) { adessoMs() }
    var daRinominare by remember { mutableStateOf<OrarioSalvato?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.ORARI_SALVATI)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text(
                    Testi.t(Chiave.ORARI_SALVATI_NOTA),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(orari, key = { it.id }) { o ->
                ListItem(
                    overlineContent = { Text(Testi.t(Chiave.NON_SI_AGGIORNA).uppercase()) },
                    headlineContent = { Text(o.nome) },
                    supportingContent = { Text(o.cosa + "\n" + o.quando(adesso)) },
                    trailingContent = {
                        Column {
                            IconButton(onClick = { daRinominare = o }) {
                                Icon(Icons.Filled.Edit, contentDescription = Testi.t(Chiave.RINOMINA) + " " + o.nome)
                            }
                            IconButton(onClick = { app.orari.togli(o.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = Testi.t(Chiave.ELIMINA) + " " + o.nome)
                            }
                        }
                    },
                    modifier = Modifier.clickable { onApri(o) },
                )
                HorizontalDivider()
            }
            item {
                Text(
                    Testi.t(Chiave.ORARI_SALVATI_VUOTO),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }

    daRinominare?.let { o ->
        var nome by remember(o.id) { mutableStateOf(o.nome) }
        AlertDialog(
            onDismissRequest = { daRinominare = null },
            title = { Text(Testi.t(Chiave.RINOMINA)) },
            text = {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it.take(60) },
                    label = { Text(Testi.t(Chiave.NOME)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    app.orari.rinomina(o.id, nome)
                    daRinominare = null
                }) { Text(Testi.t(Chiave.SALVA)) }
            },
            dismissButton = { TextButton(onClick = { daRinominare = null }) { Text(Testi.t(Chiave.ANNULLA)) } },
        )
    }
}

/**
 * Un orario salvato, senza rete. I treni si possono aprire: quella schermata invece è dal vivo
 * (ritardi e binari aggiornati), se c'è rete.
 */
@Composable
fun SchermataOrarioSalvato(
    app: MioTrenoApp,
    id: String,
    onTreno: (Int) -> Unit,
    onCorsa: (RigaTabellone) -> Unit,
    onIndietro: () -> Unit,
) {
    val orari by app.orariSalvati.collectAsStateWithLifecycle()
    val o = orari.firstOrNull { it.id == id }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(o?.nome.orEmpty()) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
        )
        if (o == null) {
            Messaggio(Testi.t(Chiave.ORARI_SALVATI_VUOTO))
            return@Column
        }
        FasciaNonSiAggiorna(o.quando(adessoMs()))
        Text(
            o.cosa,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        when (o.tipo) {
            TipoOrario.SOLUZIONI -> SoluzioniSalvate(o.soluzioni, onTreno)
            TipoOrario.TABELLONE -> LazyColumn(Modifier.fillMaxSize()) {
                items(o.righe) { riga ->
                    RigaTreno(riga, o.tipoTabellone ?: TipoTabellone.PARTENZE, onClick = { onCorsa(riga) })
                    HorizontalDivider()
                }
            }
            TipoOrario.CORSA -> o.andamento?.let { VistaAndamento(it, o.salvatoMs) }
        }
    }
}

@Composable
private fun SoluzioniSalvate(soluzioni: List<Soluzione>, onTreno: (Int) -> Unit) {
    var aperta by remember { mutableStateOf<Soluzione?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        items(soluzioni) { s ->
            SchedaSoluzione(s = s, aperta = aperta == s, onClick = { aperta = if (aperta == s) null else s }, onTreno = onTreno)
            Spacer(Modifier.height(10.dp))
        }
    }
}
