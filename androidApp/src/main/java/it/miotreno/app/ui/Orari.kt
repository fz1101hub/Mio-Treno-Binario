@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import android.content.Intent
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

/** Una voce di «Orari salvati». */
data class VoceOrarioSalvato(val id: String, val nome: String, val cosa: String, val quando: String)

class AzioniOrariSalvati(
    val onIndietro: () -> Unit = {},
    val onApri: (String) -> Unit = {},
    val onRinomina: (String) -> Unit = {},
    val onCondividi: (String) -> Unit = {},
    val onElimina: (String) -> Unit = {},
)

/** «Orari salvati» come nella tavola M3-OrariSalvati. */
@Composable
fun ContenutoOrariSalvati(voci: List<VoceOrarioSalvato>, azioni: AzioniOrariSalvati) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.ORARI_SALVATI), azioni.onIndietro)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 2.dp).background(p.barra, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icone.Info, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(20.dp))
                    Text(Testi.t(Chiave.ORARI_SALVATI_NOTA), style = stile(13, colore = p.testo).copy(lineHeight = 18.2.sp))
                }
            }
            items(voci, key = { it.id }) { v ->
                Column(
                    Modifier.fillMaxWidth().scheda(p, 20.dp).clickable(role = Role.Button) { azioni.onApri(v.id) }
                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            v.nome, style = stile(16, FontWeight.Bold, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier.padding(end = 10.dp).height(24.dp).background(p.chip, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(Testi.t(Chiave.NON_SI_AGGIORNA).uppercase(), style = stile(11, FontWeight.Bold, p.testo2))
                        }
                    }
                    TestoTratta(v.cosa, stile(14, colore = p.testo), righe = 3)
                    Text(v.quando, style = stile(12, colore = p.testo2))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        PulsanteIcona(Icone.Matita, Testi.t(Chiave.RINOMINA) + " " + v.nome, { azioni.onRinomina(v.id) }, tinta = p.testo2, dimensioneIcona = 20.dp)
                        PulsanteIcona(Icone.Condividi, Testi.t(Chiave.CONDIVIDI) + " " + v.nome, { azioni.onCondividi(v.id) }, tinta = p.testo2, dimensioneIcona = 20.dp)
                        PulsanteIcona(Icone.Cestino, Testi.t(Chiave.ELIMINA) + " " + v.nome, { azioni.onElimina(v.id) }, tinta = p.errore, dimensioneIcona = 20.dp)
                    }
                }
            }
            item {
                Text(Testi.t(Chiave.ORARI_SALVATI_VUOTO), style = stile(12, colore = p.testo2), modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** Per te › Orari salvati: le fotografie dell'orario, dal più recente. */
@Composable
fun SchermataOrariSalvati(app: MioTrenoApp, onApri: (OrarioSalvato) -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val orari by app.orariSalvati.collectAsStateWithLifecycle()
    val adesso = remember(orari) { adessoMs() }
    var daRinominare by remember { mutableStateOf<OrarioSalvato?>(null) }

    ContenutoOrariSalvati(
        voci = orari.map { VoceOrarioSalvato(it.id, it.nome, it.cosa, it.quandoCompleto(adesso)) },
        azioni = AzioniOrariSalvati(
            onIndietro = onIndietro,
            onApri = { id -> orari.firstOrNull { it.id == id }?.let(onApri) },
            onRinomina = { id -> daRinominare = orari.firstOrNull { it.id == id } },
            onCondividi = { id ->
                orari.firstOrNull { it.id == id }?.let { o ->
                    val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, o.testo())
                    runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
                }
            },
            onElimina = { id -> app.orari.togli(id) },
        ),
    )

    daRinominare?.let { o ->
        var nome by remember(o.id) { mutableStateOf(o.nome) }
        AlertDialog(
            onDismissRequest = { daRinominare = null },
            containerColor = colori.superficie,
            title = { Text(Testi.t(Chiave.RINOMINA), style = stile(22, colore = colori.testo)) },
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
                }) { Text(Testi.t(Chiave.SALVA), style = stile(14, FontWeight.Medium, colori.primario)) }
            },
            dismissButton = {
                TextButton(onClick = { daRinominare = null }) { Text(Testi.t(Chiave.ANNULLA), style = stile(14, FontWeight.Medium, colori.primario)) }
            },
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
