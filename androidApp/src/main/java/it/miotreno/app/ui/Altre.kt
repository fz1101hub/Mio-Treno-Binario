@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import it.miotreno.app.BuildConfig
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.funzioni.GruppoFunzioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

@Composable
fun SchermataPreferiti(app: MioTrenoApp, stato: StatoSincronizzato, onApri: (Stazione) -> Unit) {
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(Testi.t(Chiave.schedaPreferiti)) })
        if (preferite.isEmpty()) {
            Messaggio(Testi.t(Chiave.nessunaPreferita))
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(preferite, key = { it.codice }) { s ->
                    ListItem(
                        headlineContent = { Text(s.nomeBello) },
                        trailingContent = {
                            IconButton(onClick = { app.dati.togliPreferita(s.codice) }) {
                                Icon(Icons.Filled.Delete, contentDescription = Testi.t(Chiave.togliPreferiti) + " " + s.nomeBello)
                            }
                        },
                        modifier = Modifier.clickable { onApri(s) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun SchermataImpostazioni(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    onFunzioni: () -> Unit,
    onInformazioni: () -> Unit,
) {
    val attive = remember(stato) { app.dati.numeroFunzioniAttive() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopAppBar(title = { Text(Testi.t(Chiave.schedaImpostazioni)) })
        VoceImpostazioni(
            Testi.t(Chiave.funzioniTitolo),
            Testi.t(Chiave.funzioniAttive, attive.toString(), Funzione.entries.size.toString()),
            onFunzioni,
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text(Testi.t(Chiave.tema)) },
            supportingContent = { Text(Testi.t(Chiave.temaBinario) + " · " + Testi.t(Chiave.temiInArrivo)) },
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text(Testi.t(Chiave.lingua)) },
            supportingContent = { Text(Testi.t(Chiave.linguaSistema)) },
        )
        HorizontalDivider()
        VoceImpostazioni(Testi.t(Chiave.informazioni), Testi.t(Chiave.versione, BuildConfig.VERSION_NAME), onInformazioni)
    }
}

@Composable
private fun VoceImpostazioni(titolo: String, nota: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(titolo) },
        supportingContent = { Text(nota) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun SchermataFunzioni(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.funzioniTitolo)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.indietro))
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text(
                    Testi.t(Chiave.funzioniSpiegazione),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            for (gruppo in GruppoFunzioni.entries) {
                item(key = gruppo.name) { TitoloSezione(Testi.t(gruppo.titolo)) }
                items(Funzione.perGruppo(gruppo), key = { it.chiave }) { funzione ->
                    // "stato" rende la riga ricalcolata a ogni modifica dei dati
                    val accesa = remember(stato, funzione) { app.dati.attiva(funzione) }
                    ListItem(
                        headlineContent = { Text(Testi.t(funzione.nome)) },
                        supportingContent = { Text(Testi.t(funzione.nota)) },
                        trailingContent = { Switch(checked = accesa, onCheckedChange = null) },
                        modifier = Modifier.toggleable(
                            value = accesa,
                            role = Role.Switch,
                            onValueChange = { app.dati.impostaFunzione(funzione, it) },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
fun SchermataInformazioni(onIndietro: () -> Unit) {
    val link = LocalUriHandler.current
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.informazioni)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.indietro))
                }
            },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(Testi.t(Chiave.appNome), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(Testi.t(Chiave.versione, BuildConfig.VERSION_NAME), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Testi.t(Chiave.licenza), style = MaterialTheme.typography.bodyLarge)
            Text(Testi.t(Chiave.fonteDati), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = { link.openUri(INDIRIZZO_CODICE) }) {
                Text(Testi.t(Chiave.codiceSorgente))
            }
        }
    }
}

@Composable
fun SchermataPrimoAvvio(onScegli: () -> Unit, onInizia: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(48.dp))
        Text(
            Testi.t(Chiave.primoAvvioTitolo),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(Testi.t(Chiave.primoAvvioTesto), style = MaterialTheme.typography.bodyLarge)
        Text(Testi.t(Chiave.primoAvvioFunzioni), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onInizia, modifier = Modifier.fillMaxWidth()) { Text(Testi.t(Chiave.primoAvvioInizia)) }
        OutlinedButton(onClick = onScegli, modifier = Modifier.fillMaxWidth()) { Text(Testi.t(Chiave.primoAvvioScegli)) }
    }
}

const val INDIRIZZO_CODICE = "https://github.com/fz1101hub/Mio-Treno-Binario"
