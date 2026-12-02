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
import androidx.compose.material.icons.filled.Settings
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
import it.miotreno.app.calendario.LettoreCalendario
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.vicino.UltimoTreno
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import it.miotreno.core.sincro.EsitoUnione
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.funzioni.GruppoFunzioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Scheda "Per te": stazioni preferite e, in alto, le impostazioni. */
@Composable
fun SchermataPerTe(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    onApri: (Stazione) -> Unit,
    onApriTratta: (Tratta) -> Unit,
    onCercaTreno: () -> Unit,
    onAbbonamento: () -> Unit,
    onOrariSalvati: () -> Unit,
    onRiepilogo: (annuale: Boolean) -> Unit,
    onViaggiLavoro: () -> Unit,
    onSveglia: () -> Unit,
    onImpostazioni: () -> Unit,
) {
    val orari by app.orariSalvati.collectAsStateWithLifecycle()
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    val abbonamento = remember(stato) {
        val tutti = app.dati.abbonamentiDa(stato)
        val adesso = adessoMs()
        (tutti.firstOrNull { it.valido(adesso) } ?: tutti.firstOrNull())?.let { "${it.nome} · ${it.stato(adesso)}" }
    }
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val mese = remember(stato) { app.dati.attiva(Funzione.MESE) }
    val anno = remember(stato) { app.dati.attiva(Funzione.ANNO) }
    val lavoro = remember(stato) { app.dati.attiva(Funzione.NOTA_SPESE) }
    val lavori = remember(stato) { app.dati.attiva(Funzione.LAVORI) }
    val calendario = remember(stato) { app.dati.attiva(Funzione.CALENDARIO) }
    val salaBlu = remember(stato) { app.dati.attiva(Funzione.SALA_BLU) }
    val ultimo = remember(stato) { app.dati.attiva(Funzione.ULTIMO) }
    val sveglia = remember(stato) { app.dati.attiva(Funzione.SVEGLIA) }
    val oggi = remember { OraRoma.daEpoch(adessoMs()) }
    val cambio = remember(stato) {
        if (app.dati.attiva(Funzione.CAMBIO_ORARIO)) CambioOrario.inEvidenza(adessoMs()) else null
    }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.SCHEDA_PER_TE)) },
            actions = {
                IconButton(onClick = onImpostazioni) {
                    Icon(Icons.Filled.Settings, contentDescription = Testi.t(Chiave.SCHEDA_IMPOSTAZIONI))
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item { TitoloSezione(Testi.t(Chiave.LE_TUE_TRATTE)) }
            if (tratte.isEmpty()) {
                item {
                    Text(
                        Testi.t(Chiave.NESSUNA_TRATTA),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(tratte, key = { "tratta-" + it.id }) { t -> SchedaTratta(app, t, onApriTratta) }
            // Funzione «Lavori e bus sostitutivi»: avvisi RFI che nominano le stazioni delle tratte.
            if (lavori && tratte.isNotEmpty()) {
                item { TitoloSezione(Testi.t(Chiave.LAVORI_TITOLO)) }
                item { SchedaLavori(app, tratte) }
            }
            // Funzione «Non perdere l'ultimo treno»: la sera, gli ultimi treni per casa.
            if (ultimo && tratte.isNotEmpty() && UltimoTreno.daMostrare(adessoMs())) {
                item { TitoloSezione(Testi.t(Chiave.ULTIMO_TITOLO)) }
                item { SchedaUltimo(app, tratte.first()) }
            }
            // Funzione «Accessibilità e Sala Blu».
            if (salaBlu) {
                item { TitoloSezione(Testi.t(Chiave.SALA_BLU_TITOLO)) }
                item { SchedaSalaBlu() }
            }
            // Funzione «Calendario»: treni per gli appuntamenti in altre città.
            if (calendario) {
                item { TitoloSezione(Testi.t(Chiave.CALENDARIO_TITOLO)) }
                item { SchedaCalendario(app, tratte.firstOrNull()?.da) }
            }
            // Funzione «Cambio orario»: dal mese prima a una settimana dopo il cambio.
            if (cambio != null && tratte.isNotEmpty()) {
                item { TitoloSezione(Testi.t(Chiave.CAMBIO_TITOLO, CambioOrario.dataScritta(cambio))) }
                items(tratte, key = { "cambio-" + it.id }) { t -> SchedaCambio(app, t, cambio) }
                item {
                    Text(
                        Testi.t(Chiave.CAMBIO_NOTA),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            item { TitoloSezione(Testi.t(Chiave.STAZIONI_PREFERITE)) }
            if (preferite.isEmpty()) {
                item {
                    Text(
                        Testi.t(Chiave.NESSUNA_PREFERITA),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(preferite, key = { it.codice }) { s ->
                ListItem(
                    headlineContent = { Text(s.nomeBello) },
                    trailingContent = {
                        IconButton(onClick = { app.dati.togliPreferita(s.codice) }) {
                            Icon(Icons.Filled.Delete, contentDescription = Testi.t(Chiave.TOGLI_PREFERITI) + " " + s.nomeBello)
                        }
                    },
                    modifier = Modifier.clickable { onApri(s) },
                )
                HorizontalDivider()
            }
            item {
                ListItem(
                    headlineContent = { Text(Testi.t(Chiave.ABBONAMENTO_TITOLO)) },
                    supportingContent = { Text(abbonamento ?: Testi.t(Chiave.ABBONAMENTO_NESSUNO)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onAbbonamento),
                )
                HorizontalDivider()
            }
            if (mese) {
                item {
                    ListItem(
                        headlineContent = { Text(Testi.t(Chiave.MESE_IN_TRENO, Formati.nomeMese(oggi.mese))) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        modifier = Modifier.clickable { onRiepilogo(false) },
                    )
                    HorizontalDivider()
                }
            }
            if (anno) {
                item {
                    ListItem(
                        headlineContent = { Text(Testi.t(Chiave.ANNO_IN_TRENO, oggi.anno.toString())) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        modifier = Modifier.clickable { onRiepilogo(true) },
                    )
                    HorizontalDivider()
                }
            }
            if (sveglia) {
                item {
                    val imp = remember(stato) { app.dati.svegliaDa(stato) }
                    ListItem(
                        headlineContent = { Text(Testi.t(Chiave.SVEGLIA_TITOLO)) },
                        supportingContent = { Text(imp.orario + (imp.treno?.let { " · $it" } ?: "")) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = onSveglia),
                    )
                    HorizontalDivider()
                }
            }
            if (lavoro) {
                item {
                    ListItem(
                        headlineContent = { Text(Testi.t(Chiave.FUNZIONE_NOTA_SPESE)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = onViaggiLavoro),
                    )
                    HorizontalDivider()
                }
            }
            item {
                ListItem(
                    headlineContent = { Text(Testi.t(Chiave.ORARI_SALVATI)) },
                    supportingContent = orari.firstOrNull()?.let { ultimo -> { Text(ultimo.nome) } },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (orari.isNotEmpty()) Text(orari.size.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                    modifier = Modifier.clickable(onClick = onOrariSalvati),
                )
                HorizontalDivider()
            }
            item {
                ListItem(
                    headlineContent = { Text(Testi.t(Chiave.CERCA_TRENO_NUMERO)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onCercaTreno),
                )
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
    onIndietro: () -> Unit,
) {
    val attive = remember(stato) { app.dati.numeroFunzioniAttive() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.SCHEDA_IMPOSTAZIONI)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
        )
        VoceImpostazioni(
            Testi.t(Chiave.FUNZIONI_TITOLO),
            Testi.t(Chiave.FUNZIONI_ATTIVE, attive.toString(), Funzione.entries.size.toString()),
            onFunzioni,
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text(Testi.t(Chiave.TEMA)) },
            supportingContent = { Text(Testi.t(Chiave.TEMA_BINARIO) + " · " + Testi.t(Chiave.TEMI_IN_ARRIVO)) },
        )
        HorizontalDivider()
        ListItem(
            headlineContent = { Text(Testi.t(Chiave.LINGUA)) },
            supportingContent = { Text(Testi.t(Chiave.LINGUA_SISTEMA)) },
        )
        HorizontalDivider()
        SezioneAllinea(app)
        HorizontalDivider()
        VoceImpostazioni(Testi.t(Chiave.INFORMAZIONI), Testi.t(Chiave.VERSIONE, BuildConfig.VERSION_NAME), onInformazioni)
    }
}

/** Allinea con un altro telefono (anche iPhone) passando un file: i dati si uniscono voce per voce. */
@Composable
private fun SezioneAllinea(app: MioTrenoApp) {
    val contesto = LocalContext.current
    var messaggio by remember { mutableStateOf<String?>(null) }
    val esporta = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            messaggio = runCatching {
                contesto.contentResolver.openOutputStream(uri, "wt")?.use { it.write(app.dati.registro.esportaFile().toByteArray()) }
                Testi.t(Chiave.FILE_SALVATO)
            }.getOrElse { Testi.t(Chiave.ERRORE_RETE) }
        }
    }
    val importa = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val testo = runCatching {
                contesto.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            }.getOrNull()
            messaggio = when (if (testo == null) EsitoUnione.NON_VALIDO else app.dati.registro.unisciDaFile(testo)) {
                EsitoUnione.UNITI -> Testi.t(Chiave.DATI_UNITI)
                EsitoUnione.UGUALI -> Testi.t(Chiave.DATI_GIA_UGUALI)
                EsitoUnione.NON_VALIDO -> Testi.t(Chiave.FILE_NON_VALIDO)
            }
        }
    }
    TitoloSezione(Testi.t(Chiave.ALLINEA_TITOLO))
    Text(
        Testi.t(Chiave.ALLINEA_NOTA),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { esporta.launch("mio-treno.json") }) { Text(Testi.t(Chiave.ESPORTA_FILE)) }
        OutlinedButton(onClick = { importa.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
            Text(Testi.t(Chiave.IMPORTA_FILE))
        }
    }
    messaggio?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    Text(
        Testi.t(Chiave.FILE_AVVISO),
        style = MaterialTheme.typography.bodySmall,
        color = LocalColoriStato.current.avviso,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    )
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
    val contesto = LocalContext.current
    // Le funzioni che mandano notifiche chiedono il permesso quando si accendono (Android 13 e successivi).
    val permessoNotifiche = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val permessoCalendario = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val permessoPosizione = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    val accendi: (Funzione, Boolean) -> Unit = { funzione, accesa ->
        if (accesa && funzione == Funzione.STAZIONE && !PosizioneTelefono.permesso(contesto)) {
            permessoPosizione.launch(
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
        if (accesa && funzione == Funzione.CALENDARIO && !LettoreCalendario.permesso(contesto)) {
            permessoCalendario.launch(android.Manifest.permission.READ_CALENDAR)
        }
        if (accesa && funzione in FUNZIONI_CON_NOTIFICHE && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(contesto, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            permessoNotifiche.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        app.dati.impostaFunzione(funzione, accesa)
    }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.FUNZIONI_TITOLO)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text(
                    Testi.t(Chiave.FUNZIONI_SPIEGAZIONE),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            for (gruppo in GruppoFunzioni.entries) {
                item(key = gruppo.name) { TitoloSezione(Testi.t(gruppo.titolo)) }
                items(Funzione.perGruppo(gruppo), key = { it.chiave }) { funzione ->
                    // "stato" rende la riga ricalcolata a ogni modifica dei dati
                    val disponibile = funzione.disponibile
                    val accesa = remember(stato, funzione) { disponibile && app.dati.attiva(funzione) }
                    ListItem(
                        headlineContent = { Text(Testi.t(funzione.nome)) },
                        supportingContent = {
                            Text(
                                if (disponibile) Testi.t(funzione.nota)
                                else Testi.t(Chiave.IN_ARRIVO) + " · " + Testi.t(funzione.nota),
                            )
                        },
                        trailingContent = { Switch(checked = accesa, onCheckedChange = null, enabled = disponibile) },
                        modifier = Modifier.toggleable(
                            value = accesa,
                            enabled = disponibile,
                            role = Role.Switch,
                            onValueChange = { accendi(funzione, it) },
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
            title = { Text(Testi.t(Chiave.INFORMAZIONI)) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(Testi.t(Chiave.APP_NOME), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(Testi.t(Chiave.VERSIONE, BuildConfig.VERSION_NAME), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Testi.t(Chiave.LICENZA), style = MaterialTheme.typography.bodyLarge)
            Text(Testi.t(Chiave.FONTE_DATI), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = { link.openUri(INDIRIZZO_CODICE) }) {
                Text(Testi.t(Chiave.CODICE_SORGENTE))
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
            Testi.t(Chiave.PRIMO_AVVIO_TITOLO),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(Testi.t(Chiave.PRIMO_AVVIO_TESTO), style = MaterialTheme.typography.bodyLarge)
        Text(Testi.t(Chiave.PRIMO_AVVIO_FUNZIONI), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onInizia, modifier = Modifier.fillMaxWidth()) { Text(Testi.t(Chiave.PRIMO_AVVIO_INIZIA)) }
        OutlinedButton(onClick = onScegli, modifier = Modifier.fillMaxWidth()) { Text(Testi.t(Chiave.PRIMO_AVVIO_SCEGLI)) }
    }
}

const val INDIRIZZO_CODICE = "https://github.com/fz1101hub/Mio-Treno-Binario"

/** Funzioni che mandano notifiche: chiedono il permesso quando si accendono. */
private val FUNZIONI_CON_NOTIFICHE = setOf(Funzione.RIEPILOGO, Funzione.SVEGLIA, Funzione.LAVORI)
