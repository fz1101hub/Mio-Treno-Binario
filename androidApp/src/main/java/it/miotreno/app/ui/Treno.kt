@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import androidx.compose.material3.Button
import androidx.compose.ui.platform.LocalUriHandler
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.regole.EsitoIndennizzo
import it.miotreno.app.promemoria.Promemoria
import androidx.compose.material3.OutlinedButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.stima.Stima
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.app.segui.ServizioSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Cerca un treno per numero e ne mostra l'andamento. */
@Composable
fun SchermataTreno(app: MioTrenoApp, onIndietro: () -> Unit) {
    val stimaAttiva = remember { app.dati.attiva(Funzione.STIMA) }
    var testo by remember { mutableStateOf("") }
    var cercato by remember { mutableStateOf<Int?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    var caricamento by remember { mutableStateOf<Caricamento<Andamento?>?>(null) }

    LaunchedEffect(cercato, giro) {
        val numero = cercato ?: return@LaunchedEffect
        caricamento = Caricamento.InCorso
        while (true) {
            try {
                caricamento = Caricamento.Pronto(app.viaggiaTreno.andamentoDiOggi(numero), adessoMs())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (caricamento !is Caricamento.Pronto) caricamento = Caricamento.Errore(e.message ?: "")
            }
            delay(60_000)
        }
    }

    val cerca = {
        val numero = testo.trim().toIntOrNull()
        if (numero != null) {
            cercato = numero
            giro++
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.CERCA_TRENO_NUMERO)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
        )
        OutlinedTextField(
            value = testo,
            onValueChange = { nuovo -> testo = nuovo.filter { it.isDigit() }.take(6) },
            label = { Text(Testi.t(Chiave.CERCA_TRENO)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { cerca() }),
            trailingIcon = {
                IconButton(onClick = cerca) { Icon(Icons.Filled.Search, contentDescription = Testi.t(Chiave.CERCA)) }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        when (val c = caricamento) {
            null -> {}
            is Caricamento.InCorso -> Attesa()
            is Caricamento.Errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA)) { giro++ }
            is Caricamento.Pronto -> {
                val andamento = c.dati
                if (andamento == null) {
                    Messaggio(Testi.t(Chiave.TRENO_NON_TROVATO))
                } else {
                    // Funzione «Stima»: solo se il treno è tra due fermate.
                    if (stimaAttiva && Stima.tratto(andamento) != null) RigaStima(app, andamento)
                    VistaAndamento(andamento, c.quandoMs)
                }
            }
        }
    }
}

/** Una corsa aperta dal tabellone. */
@Composable
fun SchermataCorsa(
    app: MioTrenoApp,
    codiceOrigine: String,
    numero: Int,
    dataPartenzaMs: Long,
    onIndietro: () -> Unit,
) = SchermataAndamento(app, numero, onIndietro) { app.viaggiaTreno.andamento(codiceOrigine, numero, dataPartenzaMs) }

/** Un treno aperto da una soluzione di viaggio: la corsa di oggi con quel numero. */
@Composable
fun SchermataTrenoNumero(app: MioTrenoApp, numero: Int, onIndietro: () -> Unit) =
    SchermataAndamento(app, numero, onIndietro) { app.viaggiaTreno.andamentoDiOggi(numero) }

@Composable
private fun SchermataAndamento(app: MioTrenoApp, numero: Int, onIndietro: () -> Unit, carica: suspend () -> Andamento?) {
    var giro by remember { mutableIntStateOf(0) }
    var caricamento by remember { mutableStateOf<Caricamento<Andamento?>>(Caricamento.InCorso) }
    val stato by app.stato.collectAsStateWithLifecycle()
    val contesto = LocalContext.current
    val seguito = remember(stato) { app.dati.trenoSeguito(adessoMs()) }
    val stimaAttiva = remember(stato) { app.dati.attiva(Funzione.STIMA) }
    var daSeguire by remember { mutableStateOf<Andamento?>(null) }
    val avviaSegui: (Andamento) -> Unit = { a ->
        app.dati.segui(Seguito.daAndamento(a))
        ServizioSegui.avvia(contesto)
    }
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concesso ->
        val a = daSeguire
        if (concesso && a != null) avviaSegui(a)
        daSeguire = null
    }

    LaunchedEffect(giro) {
        while (true) {
            try {
                caricamento = Caricamento.Pronto(carica(), adessoMs())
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
            title = {
                val a = (caricamento as? Caricamento.Pronto)?.dati
                Text(if (a != null) "${a.categoria} $numero" else numero.toString())
            },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
            actions = {
                val a = (caricamento as? Caricamento.Pronto)?.dati
                if (a != null && !a.soppresso && !a.arrivato) {
                    val questo = seguito != null && seguito.numero == a.numero && seguito.dataPartenzaMs == a.dataPartenzaMs
                    IconButton(onClick = {
                        if (questo) {
                            ServizioSegui.ferma(contesto)
                        } else if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(contesto, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            daSeguire = a
                            permesso.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            avviaSegui(a)
                        }
                    }) {
                        Icon(
                            if (questo) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                            contentDescription = Testi.t(if (questo) Chiave.SMETTI_DI_SEGUIRE else Chiave.SEGUI),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = { giro++ }) { Icon(Icons.Filled.Refresh, contentDescription = Testi.t(Chiave.RIPROVA)) }
                if (a != null) MenuSalvaOrario { app.orari.salvaCorsa(a, adessoMs()) }
            },
        )
        when (val c = caricamento) {
            is Caricamento.InCorso -> Attesa()
            is Caricamento.Errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA)) { giro++ }
            is Caricamento.Pronto -> {
                val andamento = c.dati
                if (andamento == null) {
                    Messaggio(Testi.t(Chiave.TRENO_NON_TROVATO))
                } else {
                    // Funzione «Stima»: solo se il treno è tra due fermate.
                    if (stimaAttiva && Stima.tratto(andamento) != null) RigaStima(app, andamento)
                    VistaAndamento(andamento, c.quandoMs)
                }
            }
        }
    }
}

@Composable
fun VistaAndamento(a: Andamento, quandoMs: Long) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${a.categoria} ${a.numero}".trim(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "${a.origineBella} → ${a.destinazioneBella}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EtichettaRitardo(a.ritardo, a.soppresso)
                        val stato = when {
                            a.arrivato -> Testi.t(Chiave.ARRIVATO)
                            a.nonPartito -> Testi.t(Chiave.NON_PARTITO)
                            else -> null
                        }
                        if (stato != null) Text(stato, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    val luogo = a.ultimoRilevamentoLuogo
                    val ora = a.ultimoRilevamentoMs
                    if (luogo != null && ora != null && ora > 0) {
                        Text(
                            Testi.t(Chiave.ULTIMO_RILEVAMENTO, NomiStazioni.bello(luogo), OraRoma.oraMinuti(ora)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(
                        Testi.t(Chiave.AGGIORNATO_ALLE, OraRoma.oraMinuti(quandoMs)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            // Treno arrivato in ritardo: che cosa spetta con un biglietto singolo.
            IndennizzoTreno.esito(a)?.let { SchedaIndennizzo(it, a) }
            TitoloSezione(Testi.t(Chiave.FERMATE))
        }
        itemsIndexed(a.fermate) { _, fermata ->
            RigaFermata(fermata)
            HorizontalDivider()
        }
    }
}

@Composable
private fun RigaFermata(f: Fermata) {
    val orario = f.orarioProgrammatoMs?.let { OraRoma.oraMinuti(it) } ?: "–"
    val attenuato = f.passata || f.soppressa
    val coloreTesto = if (attenuato) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val descrizione = buildString {
        append(orario).append(", ").append(f.nomeBello)
        f.binario?.let { append(", ").append(Testi.t(Chiave.BINARIO, it)) }
        if (f.soppressa) append(", ").append(Testi.t(Chiave.FERMATA_SOPPRESSA))
        else if (f.ritardo > 0) append(", ").append(Testi.t(Chiave.RITARDO_LUNGO, f.ritardo.toString()))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = descrizione }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            orario,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = coloreTesto,
            modifier = Modifier.width(56.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                f.nomeBello,
                style = MaterialTheme.typography.bodyLarge,
                color = coloreTesto,
                textDecoration = if (f.soppressa) TextDecoration.LineThrough else null,
            )
            if (f.soppressa) {
                Text(Testi.t(Chiave.FERMATA_SOPPRESSA), color = LocalColoriStato.current.errore, style = MaterialTheme.typography.bodySmall)
            } else if (f.ritardo > 0) {
                Text(
                    Testi.t(Chiave.RITARDO_MINUTI, f.ritardo.toString()),
                    color = LocalColoriStato.current.avviso,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (f.binario != null) {
            Text(Testi.t(Chiave.BINARIO, f.binario ?: ""), color = coloreTesto, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Funzione «Stima»: alla richiesta, confronta la posizione del telefono con l'orario del tratto. */
@Composable
private fun RigaStima(app: MioTrenoApp, a: Andamento) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var testo by remember(a.numero) { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    val calcola: () -> Unit = {
        inCorso = true
        ambito.launch {
            val posizione = PosizioneTelefono.attuale(contesto)
            testo = if (posizione == null) {
                Testi.t(Chiave.STIMA_NO_POSIZIONE)
            } else {
                val minuti = runCatching { Stima.stima(app.viaggiaTreno, a, posizione, adessoMs()) }.getOrNull()
                if (minuti == null) Testi.t(Chiave.STIMA_LONTANO) else Stima.testo(minuti)
            }
            inCorso = false
        }
    }
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { esiti ->
        if (esiti.values.any { it }) calcola()
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        val risultato = testo
        if (risultato != null) {
            Text(risultato, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                Testi.t(Chiave.STIMA_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            enabled = !inCorso,
            onClick = {
                if (PosizioneTelefono.permesso(contesto)) {
                    calcola()
                } else {
                    permesso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(Testi.t(Chiave.STIMA_CALCOLA)) }
    }
}

@Composable
private fun SchedaIndennizzo(e: EsitoIndennizzo, a: Andamento) {
    val c = LocalColoriStato.current
    val apri = LocalUriHandler.current
    val contesto = LocalContext.current
    var ricordato by remember(a.numero) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(Testi.t(Chiave.INDENNIZZO_TITOLO).uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(e.titolo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.ok)
            Text(e.condizione, style = MaterialTheme.typography.bodyMedium)
            IndennizzoTreno.fasce().forEachIndexed { i, (minuti, testo) ->
                val tuo = i == e.fascia
                Row(Modifier.fillMaxWidth()) {
                    Text(minuti, modifier = Modifier.width(96.dp), fontWeight = if (tuo) FontWeight.Bold else null)
                    Text(
                        testo + if (tuo) " · " + Testi.t(Chiave.INDENNIZZO_TUO_CASO) else "",
                        fontWeight = if (tuo) FontWeight.Bold else null,
                        color = if (tuo) c.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(Testi.t(Chiave.INDENNIZZO_REGOLA), style = MaterialTheme.typography.bodySmall)
            Text(Testi.t(Chiave.INDENNIZZO_NOTA), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { runCatching { apri.openUri(e.link) } }, modifier = Modifier.fillMaxWidth()) {
                Text(Testi.t(if (e.italo) Chiave.INDENNIZZO_VERIFICA_ITALO else Chiave.INDENNIZZO_CHIEDI_TRENITALIA))
            }
            if (ricordato) {
                Text(Testi.t(Chiave.INDENNIZZO_RICORDATO), color = c.ok)
            } else {
                OutlinedButton(onClick = {
                    val d = OraRoma.daEpoch(adessoMs())
                    val stasera = OraRoma.aEpoch(d.anno, d.mese, d.giorno, 20, 0)
                    val quando = if (stasera > adessoMs()) stasera else adessoMs() + 3_600_000L
                    Promemoria.programma(
                        contesto, quando, a.numero,
                        Testi.t(Chiave.INDENNIZZO_PROMEMORIA, "${a.categoria} ${a.numero}".trim()),
                        e.titolo + " " + e.condizione,
                    )
                    ricordato = true
                }, modifier = Modifier.fillMaxWidth()) { Text(Testi.t(Chiave.INDENNIZZO_RICORDA)) }
            }
        }
    }
}
