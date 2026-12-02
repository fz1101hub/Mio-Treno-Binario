@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.sveglia.SvegliaAndroid
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.sveglia.Sveglia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Funzione «Sveglia»: ora, giorni, treno della mattina e anticipo in caso di sciopero. */
@Composable
fun SchermataSveglia(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val imp = remember(stato) { app.dati.svegliaDa(stato) }
    val tratta = remember(stato) { app.dati.tratteDa(stato).firstOrNull() }
    var scegliOra by remember { mutableStateOf(false) }
    var esatta by remember { mutableStateOf(SvegliaAndroid.puoEsatta(contesto)) }
    val prevista = remember(stato) { SvegliaAndroid.prevista(contesto).takeIf { it > adessoMs() } ?: Sveglia.prossima(imp, adessoMs()) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.SVEGLIA_TITOLO)) },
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
            if (!esatta && Build.VERSION.SDK_INT >= 31) {
                Text(Testi.t(Chiave.SVEGLIA_PERMESSO), color = LocalColoriStato.current.avviso)
                OutlinedButton(onClick = {
                    runCatching {
                        contesto.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + contesto.packageName)),
                        )
                    }
                    esatta = SvegliaAndroid.puoEsatta(contesto)
                }) { Text(Testi.t(Chiave.SVEGLIA_CONSENTI)) }
            }
            if (prevista != null) {
                Text(Sveglia.descrizione(prevista), style = MaterialTheme.typography.titleMedium)
            }
            Titoletto(Testi.t(Chiave.SVEGLIA_ORA))
            OutlinedButton(onClick = { scegliOra = true }) {
                Text(imp.orario, style = MaterialTheme.typography.headlineMedium)
            }
            Titoletto(Testi.t(Chiave.SVEGLIA_GIORNI))
            val iniziali = Testi.t(Chiave.GIORNI_BREVI).split(',')
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (g in 1..7) {
                    val scelto = imp.giorno(g)
                    FilterChip(
                        selected = scelto,
                        onClick = {
                            val giorni = if (scelto) imp.giorni.replace(g.toString(), "") else (imp.giorni + g).toCharArray().sorted().joinToString("")
                            app.dati.sveglia = imp.copy(giorni = giorni)
                        },
                        label = { Text(iniziali.getOrElse(g - 1) { g.toString() }) },
                    )
                }
            }
            Titoletto(Testi.t(Chiave.SVEGLIA_SCEGLI_TRENO))
            if (tratta == null) {
                Text(Testi.t(Chiave.NESSUNA_TRATTA), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TreniDellaMattina(app, imp.ora * 60 + imp.minuto, tratta, imp.numero) { s ->
                    val primo = s.tratte.firstOrNull()
                    val d = OraRoma.daEpoch(s.partenzaMs)
                    app.dati.sveglia = if (primo?.numero == imp.numero) {
                        imp.copy(numero = null, sigla = "", partenzaMinuti = null)
                    } else {
                        imp.copy(numero = primo?.numero, sigla = primo?.nomeTreno ?: "", partenzaMinuti = d.ora * 60 + d.minuto)
                    }
                }
                if (imp.numero == null) {
                    Text(Testi.t(Chiave.SVEGLIA_NESSUN_TRENO), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Titoletto(Testi.t(Chiave.SVEGLIA_ANTICIPO_SCIOPERO))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (minuti in listOf(0, 15, 30, 45, 60)) {
                    FilterChip(
                        selected = imp.anticipoSciopero == minuti,
                        onClick = { app.dati.sveglia = imp.copy(anticipoSciopero = minuti) },
                        label = { Text(if (minuti == 0) Testi.t(Chiave.PROMEMORIA_NESSUNO) else Testi.t(Chiave.MINUTI_BREVI, minuti.toString())) },
                    )
                }
            }
            Text(
                Testi.t(Chiave.SVEGLIA_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (scegliOra) {
        val statoOra = rememberTimePickerState(initialHour = imp.ora, initialMinute = imp.minuto, is24Hour = true)
        AlertDialog(
            onDismissRequest = { scegliOra = false },
            confirmButton = {
                TextButton(onClick = {
                    app.dati.sveglia = imp.copy(ora = statoOra.hour, minuto = statoOra.minute)
                    scegliOra = false
                }) { Text(Testi.t(Chiave.OK)) }
            },
            dismissButton = { TextButton(onClick = { scegliOra = false }) { Text(Testi.t(Chiave.ANNULLA)) } },
            text = { TimePicker(state = statoOra) },
        )
    }
}

@Composable
private fun Titoletto(testo: String) {
    Text(testo, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** I treni della tratta dopo l'ora della sveglia (domani mattina), da scegliere. */
@Composable
private fun TreniDellaMattina(
    app: MioTrenoApp,
    svegliaMinuti: Int,
    tratta: it.miotreno.core.tratte.Tratta,
    scelto: Int?,
    onScelta: (Soluzione) -> Unit,
) {
    var treni by remember(tratta.id, svegliaMinuti) { mutableStateOf<List<Soluzione>?>(null) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(tratta.id, svegliaMinuti) {
        try {
            val domani = OraRoma.daEpoch(OraRoma.mezzanotte(adessoMs()) + 30 * 3_600_000L)
            val da = OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, svegliaMinuti / 60, svegliaMinuti % 60) + 20 * 60_000L
            val idDa = app.leFrecce.idDi(tratta.da)
            val idA = app.leFrecce.idDi(tratta.a)
            treni = if (idDa == null || idA == null) emptyList() else app.leFrecce.soluzioni(idDa, idA, da).take(6)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    val elenco = treni
    when {
        elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), color = MaterialTheme.colorScheme.onSurfaceVariant)
        elenco == null -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Column {
            Text(tratta.nome, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (s in elenco) {
                val numero = s.tratte.firstOrNull()?.numero
                val selezionato = numero != null && numero == scelto
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(selected = selezionato, role = Role.RadioButton, onClick = { onScelta(s) }),
                ) {
                    RadioButton(selected = selezionato, onClick = null)
                    Text("${s.partenza} → ${s.arrivo} · ${s.tratte.firstOrNull()?.nomeTreno ?: ""}")
                }
            }
        }
    }
}
