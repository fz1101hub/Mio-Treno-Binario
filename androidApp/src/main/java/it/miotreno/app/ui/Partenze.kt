@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun SchermataPartenze(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    stazione: Stazione?,
    onStazione: (Stazione?) -> Unit,
    onTreno: (RigaTabellone) -> Unit,
) {
    if (stazione == null) {
        RicercaStazione(app, stato, Testi.t(Chiave.SCHEDA_PARTENZE), onIndietro = null, onScelta = onStazione)
    } else {
        Tabellone(app, stato, stazione, onCambia = { onStazione(null) }, onTreno = onTreno)
    }
}

@Composable
fun RicercaStazione(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    titolo: String,
    onIndietro: (() -> Unit)?,
    onScelta: (Stazione) -> Unit,
) {
    var testo by remember { mutableStateOf("") }
    var risultati by remember { mutableStateOf<List<Stazione>>(emptyList()) }
    var errore by remember { mutableStateOf(false) }
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }

    LaunchedEffect(testo) {
        errore = false
        if (testo.trim().length < 2) {
            risultati = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        try {
            risultati = app.viaggiaTreno.cercaStazioni(testo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(titolo) },
            navigationIcon = {
                if (onIndietro != null) {
                    IconButton(onClick = onIndietro) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                    }
                }
            },
        )
        OutlinedTextField(
            value = testo,
            onValueChange = { testo = it },
            label = { Text(Testi.t(Chiave.CERCA_STAZIONE)) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (testo.isNotEmpty()) {
                    IconButton(onClick = { testo = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = Testi.t(Chiave.CHIUDI))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        val elenco = if (testo.trim().length < 2) preferite else risultati
        if (errore) {
            Messaggio(Testi.t(Chiave.ERRORE_RETE))
        } else if (testo.trim().length >= 2 && risultati.isEmpty()) {
            Text(
                Testi.t(Chiave.NESSUN_RISULTATO),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        } else {
            if (testo.isBlank() && preferite.isNotEmpty()) TitoloSezione(Testi.t(Chiave.SCHEDA_PREFERITI))
            LazyColumn(Modifier.fillMaxSize()) {
                items(elenco, key = { it.codice }) { s ->
                    ListItem(
                        headlineContent = { Text(s.nomeBello) },
                        modifier = Modifier.clickable { onScelta(s) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun Tabellone(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    stazione: Stazione,
    onCambia: () -> Unit,
    onTreno: (RigaTabellone) -> Unit,
) {
    var tipo by remember { mutableStateOf(TipoTabellone.PARTENZE) }
    var caricamento by remember(stazione.codice, tipo) { mutableStateOf<Caricamento<List<RigaTabellone>>>(Caricamento.InCorso) }
    var giro by remember { mutableIntStateOf(0) }
    val preferita = remember(stato, stazione.codice) { app.dati.preferita(stazione.codice) }

    LaunchedEffect(stazione.codice, tipo, giro) {
        while (true) {
            try {
                val righe = app.viaggiaTreno.tabelloneConRitardatari(tipo, stazione.codice)
                caricamento = Caricamento.Pronto(righe, adessoMs())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (caricamento !is Caricamento.Pronto) caricamento = Caricamento.Errore(e.message ?: "")
            }
            delay(60_000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stazione.nomeBello, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            actions = {
                IconButton(onClick = {
                    if (preferita) app.dati.togliPreferita(stazione.codice) else app.dati.aggiungiPreferita(stazione)
                }) {
                    Icon(
                        if (preferita) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = Testi.t(if (preferita) Chiave.TOGLI_PREFERITI else Chiave.AGGIUNGI_PREFERITI),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = { giro++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = Testi.t(Chiave.RIPROVA))
                }
                IconButton(onClick = onCambia) {
                    Icon(Icons.Filled.Search, contentDescription = Testi.t(Chiave.CERCA_STAZIONE))
                }
                val pronto = caricamento as? Caricamento.Pronto
                if (pronto != null && pronto.dati.isNotEmpty()) {
                    MenuSalvaOrario { app.orari.salvaTabellone(stazione, tipo, pronto.dati, adessoMs()) }
                }
            },
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = tipo == TipoTabellone.PARTENZE,
                onClick = { tipo = TipoTabellone.PARTENZE },
                label = { Text(Testi.t(Chiave.SCHEDA_PARTENZE)) },
            )
            FilterChip(
                selected = tipo == TipoTabellone.ARRIVI,
                onClick = { tipo = TipoTabellone.ARRIVI },
                label = { Text(Testi.t(Chiave.SCHEDA_ARRIVI)) },
            )
        }
        when (val c = caricamento) {
            is Caricamento.InCorso -> Attesa()
            is Caricamento.Errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA)) { giro++ }
            is Caricamento.Pronto -> {
                if (c.dati.isEmpty()) {
                    Messaggio(Testi.t(Chiave.NESSUN_TRENO))
                } else {
                    Text(
                        Testi.t(Chiave.AGGIORNATO_ALLE, OraRoma.oraMinuti(c.quandoMs)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(c.dati, key = { "${it.codiceOrigine}/${it.numero}/${it.dataPartenzaMs}" }) { riga ->
                            RigaTreno(riga, tipo, onClick = { onTreno(riga) })
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RigaTreno(riga: RigaTabellone, tipo: TipoTabellone, onClick: () -> Unit) {
    val luogo = Testi.t(if (tipo == TipoTabellone.PARTENZE) Chiave.PER_LUOGO else Chiave.DA_LUOGO, riga.luogoBello)
    val descrizione = buildString {
        append(riga.orario).append(", ").append(riga.sigla).append(", ").append(luogo)
        riga.binario?.let { append(", ").append(Testi.t(Chiave.BINARIO, it)) }
        append(", ")
        append(
            when {
                riga.soppresso -> Testi.t(Chiave.SOPPRESSO)
                riga.ritardo > 0 -> Testi.t(Chiave.RITARDO_LUNGO, riga.ritardo.toString())
                else -> Testi.t(Chiave.IN_ORARIO)
            },
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = descrizione }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(Modifier.width(76.dp)) {
            Text(
                riga.orario,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textDecoration = if (riga.soppresso) TextDecoration.LineThrough else null,
            )
            EtichettaRitardo(riga.ritardo, riga.soppresso)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                riga.luogoBello,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                riga.sigla,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RiquadroBinario(riga.binario, riga.binarioCambiato)
    }
}
