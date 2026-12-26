package it.miotreno.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.sveglia.SvegliaAndroid
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Le cinque funzioni del passo 3 della tavola, con il permesso che chiedono. */
private val FUNZIONI_PRIMO_AVVIO = listOf(
    Triple(Funzione.SVEGLIA, Chiave.PRIMO_SVEGLIA_NOTA, Chiave.PERMESSO_SVEGLIE),
    Triple(Funzione.PIANO_B, Chiave.PRIMO_ALTERNATIVE_NOTA, Chiave.PERMESSO_NOTIFICHE_UNA_VOLTA),
    Triple(Funzione.CAMBIO_ORARIO, Chiave.PRIMO_CAMBIO_NOTA, Chiave.PERMESSO_NOTIFICHE_UNA_VOLTA),
    Triple(Funzione.RIEPILOGO, Chiave.PRIMO_RIEPILOGO_NOTA, Chiave.PERMESSO_NOTIFICHE_UNA_VOLTA),
    Triple(Funzione.STAZIONE, Chiave.PRIMO_STAZIONE_NOTA, Chiave.PERMESSO_POSIZIONE),
)

/** Il primo avvio in quattro passi, come nella tavola M3-PrimoAvvio. */
@Composable
fun ContenutoPrimoAvvio(
    passo: Int,
    casa: String?,
    lavoro: String?,
    accese: Set<Funzione>,
    onIndietro: () -> Unit,
    onAvanti: () -> Unit,
    onCasa: () -> Unit,
    onLavoro: () -> Unit,
    onFunzione: (Funzione, Boolean) -> Unit,
    onFatto: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo).padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
        Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(36.dp)) {
                if (passo > 0) PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), onIndietro, tinta = p.testo, modifier = Modifier.offset(x = (-12).dp))
            }
            Row(
                Modifier.weight(1f).semantics {
                    contentDescription = Testi.t(Chiave.PASSO_DI, (passo + 1).toString(), "4")
                    progressBarRangeInfo = ProgressBarRangeInfo((passo + 1).toFloat(), 1f..4f)
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                for (i in 0..3) {
                    Box(Modifier.size(width = if (i == passo) 24.dp else 8.dp, height = 8.dp).background(if (i <= passo) p.primario else p.trattino, RoundedCornerShape(4.dp)))
                }
            }
            Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
                if (passo == 1 || passo == 2) {
                    Box(
                        Modifier.offset(x = 8.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onAvanti)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Testi.t(Chiave.SALTA), style = stile(14, FontWeight.Medium, p.primario))
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (passo) {
                0 -> Benvenuto()
                1 -> {
                    Titolo(Testi.t(Chiave.PRIMO_DOVE_VAI), Testi.t(Chiave.PRIMO_DOVE_VAI_NOTA))
                    CampoCasaLavoro(Testi.t(Chiave.CASA), casa, onCasa)
                    CampoCasaLavoro(Testi.t(Chiave.LAVORO), lavoro, onLavoro)
                    Text(Testi.t(Chiave.PRIMA_TRATTA_NOTA), style = stile(14, colore = p.testo2).copy(lineHeight = 20.3.sp), modifier = Modifier.padding(top = 4.dp))
                }
                2 -> {
                    Titolo(Testi.t(Chiave.PRIMO_COSA_FACCIA), Testi.t(Chiave.PRIMO_TUTTO_SPENTO))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie).border(1.dp, p.divisore, RoundedCornerShape(16.dp))) {
                        FUNZIONI_PRIMO_AVVIO.forEachIndexed { i, (f, nota, permesso) ->
                            val accesa = f in accese
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val nome = Testi.t(f.nome)
                                    Text(nome, style = stile(15, FontWeight.Medium, p.testo))
                                    Text(
                                        Testi.t(if (accesa) permesso else nota),
                                        style = stile(12, colore = if (accesa) p.suTonale else p.testo2).copy(lineHeight = 16.2.sp),
                                    )
                                }
                                Interruttore(accesa, Testi.t(f.nome)) { onFunzione(f, it) }
                            }
                        }
                    }
                    TestoTratta(
                        Testi.t(Chiave.PRIMO_ALTRE, (Funzione.entries.size - FUNZIONI_PRIMO_AVVIO.size).toString()),
                        stile(14, colore = p.testo2).copy(lineHeight = 20.3.sp), righe = 3,
                    )
                }
                else -> {
                    Titolo(Testi.t(Chiave.PRIMO_DATI), Testi.t(Chiave.PRIMO_DATI_NOTA))
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Google Drive arriva più avanti: per ora resta il backup di Android.
                        SceltaSincro(Testi.t(Chiave.GOOGLE_DRIVE), Testi.t(Chiave.IN_ARRIVO) + " · " + Testi.t(Chiave.GOOGLE_DRIVE_NOTA), scelta = false, attiva = false)
                        SceltaSincro(Testi.t(Chiave.SOLO_BACKUP), Testi.t(Chiave.SOLO_BACKUP_NOTA), scelta = true, attiva = true)
                    }
                    TestoTratta(Testi.t(Chiave.PRIMO_CAMBIA_SINCRO), stile(14, colore = p.testo2).copy(lineHeight = 20.3.sp), righe = 3)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(p.primario)
                .clickable(role = Role.Button, onClick = if (passo < 3) onAvanti else onFatto),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                Testi.t(
                    when (passo) {
                        0 -> Chiave.INIZIAMO
                        3 -> Chiave.FATTO
                        else -> Chiave.AVANTI
                    },
                ),
                style = stile(16, FontWeight.Medium, p.suPrimario),
            )
        }
    }
}

@Composable
private fun Benvenuto() {
    val p = colori
    Box(Modifier.padding(top = 24.dp).size(72.dp).background(p.primario, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
        Icon(Icone.TrenoLogo, contentDescription = null, tint = p.suPrimario, modifier = Modifier.size(40.dp))
    }
    Text(
        Testi.t(Chiave.PRIMO_MIO_TRENO), style = stile(34, FontWeight.Bold, p.testo),
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
    Text(Testi.t(Chiave.PRIMO_SOTTOTITOLO), style = stile(18, colore = p.testo2).copy(lineHeight = 25.2.sp))
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (k in listOf(Chiave.PRIMO_PROMESSA1, Chiave.PRIMO_PROMESSA2, Chiave.PRIMO_PROMESSA3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(32.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icone.Spunta, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                }
                Text(Testi.t(k), style = stile(16, colore = p.testo).copy(lineHeight = 21.6.sp))
            }
        }
    }
    Text(Testi.t(Chiave.PRIMO_LINGUA), style = stile(14, colore = p.testo2), modifier = Modifier.padding(top = 8.dp))
    Text(Testi.t(Chiave.PRIMO_NON_UFFICIALE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp))
}

@Composable
private fun Titolo(titolo: String, nota: String) {
    val p = colori
    Text(
        titolo, style = stile(28, FontWeight.Bold, p.testo).copy(lineHeight = 33.6.sp),
        modifier = Modifier.padding(top = 16.dp).semantics { heading() },
    )
    Text(nota, style = stile(16, colore = p.testo2).copy(lineHeight = 22.4.sp))
}

@Composable
private fun CampoCasaLavoro(etichetta: String, stazione: String?, onClick: () -> Unit) {
    val p = colori
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(etichetta, style = stile(13, FontWeight.Bold, p.testo2))
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(p.superficie)
                .border(1.dp, p.bordo, RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "$etichetta: ${stazione ?: Testi.t(Chiave.SCEGLI_STAZIONE)}" }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icone.Cerca, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
            Text(stazione ?: Testi.t(Chiave.SCEGLI_STAZIONE), style = stile(16, colore = if (stazione != null) p.testo else p.testo2))
        }
    }
}

@Composable
private fun SceltaSincro(nome: String, nota: String, scelta: Boolean, attiva: Boolean) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie)
            .border(if (scelta) 2.dp else 1.dp, if (scelta) p.primario else p.divisore, RoundedCornerShape(16.dp))
            .selectable(selected = scelta, enabled = attiva, role = Role.RadioButton) {}
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(nome, style = stile(16, FontWeight.Medium, if (attiva) p.testo else p.testo2))
            Text(nota, style = stile(13, colore = p.testo2).copy(lineHeight = 18.2.sp))
        }
        Box(
            Modifier.size(20.dp).border(2.dp, if (scelta) p.primario else p.bordo, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (scelta) Box(Modifier.size(10.dp).background(p.primario, CircleShape))
        }
    }
}

/**
 * Il primo avvio collegato ai dati: Casa e Lavoro diventano la prima tratta, le funzioni accese chiedono i loro
 * permessi uscendo dal passo 3 (una volta sola).
 */
@Composable
fun SchermataPrimoAvvio(
    app: MioTrenoApp,
    casa: Stazione?,
    lavoro: Stazione?,
    onCasa: () -> Unit,
    onLavoro: () -> Unit,
    onFatto: () -> Unit,
) {
    val contesto = LocalContext.current
    var passo by rememberSaveable { mutableIntStateOf(0) }
    var accese by remember { mutableStateOf(FUNZIONI_PRIMO_AVVIO.map { it.first }.filter { app.dati.attiva(it) }.toSet()) }
    val posizione = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    val notifiche = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (Funzione.STAZIONE in accese) {
            posizione.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    val chiediPermessi: () -> Unit = {
        if (Funzione.SVEGLIA in accese && !SvegliaAndroid.puoEsatta(contesto) && Build.VERSION.SDK_INT >= 31) {
            runCatching {
                contesto.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + contesto.packageName)))
            }
        }
        val servonoNotifiche = accese.any { it != Funzione.STAZIONE }
        if (servonoNotifiche && Build.VERSION.SDK_INT >= 33) {
            notifiche.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Funzione.STAZIONE in accese) {
            posizione.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    // Il gesto indietro torna al passo prima, non esce dall'app.
    BackHandler(enabled = passo > 0) { passo-- }
    ContenutoPrimoAvvio(
        passo = passo,
        casa = casa?.nomeBello,
        lavoro = lavoro?.nomeBello,
        accese = accese,
        onIndietro = { passo = (passo - 1).coerceAtLeast(0) },
        onAvanti = {
            if (passo == 2 && accese.isNotEmpty()) chiediPermessi()
            passo = (passo + 1).coerceAtMost(3)
        },
        onCasa = onCasa,
        onLavoro = onLavoro,
        onFunzione = { f, accesa ->
            accese = if (accesa) accese + f else accese - f
            app.dati.impostaFunzione(f, accesa)
        },
        onFatto = {
            if (casa != null && lavoro != null && casa.codice != lavoro.codice) app.dati.salvaCasaLavoro(casa, lavoro)
            // Una sola: non è una tratta, ma la stazione serve lo stesso.
            else (casa ?: lavoro)?.let(app.dati::aggiungiPreferita)
            onFatto()
        },
    )
}
