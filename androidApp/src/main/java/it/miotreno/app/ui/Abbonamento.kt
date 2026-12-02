@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package it.miotreno.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.BonusAbbonamento
import it.miotreno.core.abbonamento.Spese730
import it.miotreno.core.abbonamento.TipoAbbonamento
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta

/** Abbonamento: quello attuale, il promemoria per il rinnovo, le spese per il 730 e l'aggiunta di uno nuovo. */
@Composable
fun SchermataAbbonamento(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val dati = app.dati
    val abbonamenti = remember(stato) { dati.abbonamentiDa(stato) }
    val adesso = remember(stato) { adessoMs() }
    val attuale = abbonamenti.firstOrNull { it.valido(adesso) } ?: abbonamenti.firstOrNull()
    var aggiungi by remember { mutableStateOf(false) }
    val contesto = LocalContext.current
    // Il promemoria è una notifica: su Android 13 e successivi chiede il permesso quando si sceglie.
    val permessoNotifiche = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val scegliAnticipo: (Int) -> Unit = { giorni ->
        if (giorni > 0 && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(contesto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permessoNotifiche.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        dati.anticipoRinnovo = giorni
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(Testi.t(Chiave.ABBONAMENTO_TITOLO)) },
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
            if (attuale == null) {
                Text(Testi.t(Chiave.ABBONAMENTO_NESSUNO), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                SchedaAbbonamento(attuale, adesso, onRimuovi = { dati.togliAbbonamento(attuale.id) })
                TitoloPiccolo(Testi.t(Chiave.PROMEMORIA_RINNOVO))
                val anticipo = remember(stato) { dati.anticipoRinnovo }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (giorni in listOf(0, 1, 3, 7)) {
                        FilterChip(
                            selected = anticipo == giorni,
                            onClick = { scegliAnticipo(giorni) },
                            label = { Text(testoAnticipo(giorni)) },
                        )
                    }
                }
            }
            if (dati.attiva(Funzione.BONUS)) {
                TitoloPiccolo(Testi.t(Chiave.FUNZIONE_BONUS))
                val viaggi by app.viaggi.collectAsStateWithLifecycle()
                val oggi = OraRoma.daEpoch(adesso)
                val mesi = listOf(oggi.anno to oggi.mese, if (oggi.mese == 1) (oggi.anno - 1) to 12 else oggi.anno to (oggi.mese - 1))
                for ((anno, mese) in mesi) {
                    val esito = BonusAbbonamento.mese(viaggi, attuale, anno, mese)
                    Text(BonusAbbonamento.descrizione(esito), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        BonusAbbonamento.verdetto(esito),
                        fontWeight = FontWeight.Bold,
                        color = if (esito.spetta) LocalColoriStato.current.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Testi.t(Chiave.BONUS_NOTA),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (dati.attiva(Funzione.SPESE) && abbonamenti.isNotEmpty()) {
                TitoloPiccolo(Testi.t(Chiave.FUNZIONE_SPESE))
                val anni = abbonamenti.map { it.annoAcquisto }.distinct().sortedDescending().take(2)
                for (anno in anni) {
                    Text(Spese730.riassunto(abbonamenti, anno), style = MaterialTheme.typography.bodyLarge)
                    val senza = Spese730.senzaPrezzo(abbonamenti, anno)
                    if (senza > 0) {
                        Text(
                            Testi.t(Chiave.SPESE730_SENZA_PREZZO, senza.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalColoriStato.current.avviso,
                        )
                    }
                }
                Text(
                    Testi.t(Chiave.SPESE730_NOTA),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (aggiungi) {
                NuovoAbbonamento(app, stato, onFatto = { aggiungi = false })
            } else {
                OutlinedButton(onClick = { aggiungi = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(Testi.t(Chiave.ABBONAMENTO_AGGIUNGI))
                }
            }
        }
    }
}

@Composable
private fun TitoloPiccolo(testo: String) {
    Text(testo, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SchedaAbbonamento(a: Abbonamento, adesso: Long, onRimuovi: () -> Unit) {
    val giorni = a.giorniAllaScadenza(adesso)
    val c = LocalColoriStato.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(Binario.verdeScuro, RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Testi.t(a.tipoAbbonamento.nome),
                color = Color(0xFFC9F2E1),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                a.stato(adesso),
                color = if (giorni in 0..7) c.avviso else if (giorni < 0) c.errore else c.ok,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(if (giorni in 0..7) c.avvisoSfondo else if (giorni < 0) c.erroreSfondo else c.okSfondo, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
        Text(a.nome, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(a.validoFino, color = Color(0xFFC9F2E1))
        TextButton(onClick = onRimuovi) { Text(Testi.t(Chiave.ABBONAMENTO_TOGLI), color = Color.White) }
    }
}

@Composable
private fun NuovoAbbonamento(app: MioTrenoApp, stato: StatoSincronizzato, onFatto: () -> Unit) {
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    var tipo by remember { mutableStateOf(TipoAbbonamento.MENSILE) }
    var tratta by remember { mutableStateOf<Tratta?>(tratte.firstOrNull()) }
    var inizio by remember { mutableStateOf(OraRoma.mezzanotte(adessoMs())) }
    var prezzo by remember { mutableStateOf("") }
    var scegliData by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TitoloPiccolo(Testi.t(Chiave.ABBONAMENTO_TIPO))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in TipoAbbonamento.entries) {
                FilterChip(selected = tipo == t, onClick = { tipo = t }, label = { Text(Testi.t(t.nome)) })
            }
        }
        TitoloPiccolo(Testi.t(Chiave.ABBONAMENTO_SCEGLI_TRATTA))
        if (tratte.isEmpty()) {
            Text(Testi.t(Chiave.ABBONAMENTO_SENZA_TRATTE), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (t in tratte) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().selectable(selected = tratta == t, role = Role.RadioButton, onClick = { tratta = t }),
            ) {
                RadioButton(selected = tratta == t, onClick = null)
                Text(t.nome)
            }
        }
        TitoloPiccolo(Testi.t(Chiave.ABBONAMENTO_INIZIO))
        OutlinedButton(onClick = { scegliData = true }) { Text(OraRoma.data(inizio)) }
        OutlinedTextField(
            value = prezzo,
            onValueChange = { nuovo -> prezzo = nuovo.filter { it.isDigit() || it == ',' || it == '.' }.take(8) },
            label = { Text(Testi.t(Chiave.ABBONAMENTO_PREZZO)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        val scelta = tratta
        Button(
            onClick = {
                if (scelta != null) {
                    app.dati.salvaAbbonamento(Abbonamento.nuovo(tipo, scelta.da, scelta.a, inizio, centesimi(prezzo)))
                    onFatto()
                }
            },
            enabled = scelta != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(Testi.t(Chiave.SALVA)) }
    }

    if (scegliData) {
        val statoData = rememberDatePickerState(initialSelectedDateMillis = OraRoma.giorniDaData(
            OraRoma.daEpoch(inizio).anno, OraRoma.daEpoch(inizio).mese, OraRoma.daEpoch(inizio).giorno,
        ) * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { scegliData = false },
            confirmButton = {
                TextButton(onClick = {
                    // Il selettore restituisce la mezzanotte UTC del giorno scelto.
                    statoData.selectedDateMillis?.let { utc ->
                        val (anno, mese, giorno) = OraRoma.daGiorni(utc / 86_400_000L)
                        inizio = OraRoma.aEpoch(anno, mese, giorno, 0, 0)
                    }
                    scegliData = false
                }) { Text(Testi.t(Chiave.OK)) }
            },
            dismissButton = { TextButton(onClick = { scegliData = false }) { Text(Testi.t(Chiave.ANNULLA)) } },
        ) {
            DatePicker(state = statoData)
        }
    }
}

private fun testoAnticipo(giorni: Int): String = when (giorni) {
    0 -> Testi.t(Chiave.PROMEMORIA_NESSUNO)
    1 -> Testi.t(Chiave.UN_GIORNO_PRIMA)
    else -> Testi.t(Chiave.GIORNI_PRIMA, giorni.toString())
}

/** "35", "35,50", "35.5" → centesimi; vuoto o non valido → null. */
private fun centesimi(testo: String): Int? {
    val pulito = testo.trim().replace(',', '.')
    if (pulito.isEmpty()) return null
    val valore = pulito.toDoubleOrNull() ?: return null
    return (valore * 100 + 0.5).toInt().takeIf { it > 0 }
}
