package it.miotreno.app.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.agenda.LettoreBiglietto
import it.miotreno.core.agenda.ViaggioInProgramma
import it.miotreno.core.schermate.Avvisi
import it.miotreno.core.schermate.GruppoAgenda
import it.miotreno.core.schermate.RigaAgenda
import it.miotreno.core.schermate.SchedaAgenda
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

class AzioniAgenda(
    val onIndietro: () -> Unit = {},
    val onAggiungiViaggio: () -> Unit = {},
    val onImporta: () -> Unit = {},
    val onTesto: (String) -> Unit = {},
    val onAnnulla: () -> Unit = {},
    val onAggiungi: () -> Unit = {},
    val onGarantiti: () -> Unit = {},
    val onApri: (Int) -> Unit = {},
    val onPromemoria: (String, Int) -> Unit = { _, _ -> },
    val onElimina: (String) -> Unit = {},
)

/** «Viaggi in programma» come nella tavola M3-Agenda. [testo] non null: si sta incollando una conferma. */
@Composable
fun ContenutoAgenda(gruppi: List<GruppoAgenda>, testo: String?, trovato: String?, aperto: String?, onApriRiga: (String) -> Unit, azioni: AzioniAgenda) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.AGENDA_TITOLO), azioni.onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (testo != null) SchedaImporta(testo, trovato, azioni)
            if (gruppi.isEmpty() && testo == null) {
                Text(
                    Testi.t(Chiave.AGENDA_VUOTA), style = stile(14, colore = p.testo2).copy(lineHeight = 20.sp),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            if (gruppi.any { g -> g.viaggi.any { it.minuti > 0 } }) RiquadroNotificheSpente()
            for (g in gruppi) {
                val titoloSciopero = g.scioperoTitolo
                Text(g.giorno, style = stile(14, FontWeight.Medium, p.testo2), modifier = Modifier.padding(top = 4.dp))
                if (titoloSciopero != null) {
                    Row(
                        Modifier.fillMaxWidth().background(p.avvisoSfondo, RoundedCornerShape(16.dp)).border(1.dp, p.avvisoBordo, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icone.Allarme, contentDescription = null, tint = p.avviso, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(titoloSciopero, style = stile(14, FontWeight.Bold, p.avviso))
                            Text(g.scioperoTesto.orEmpty(), style = stile(13, colore = p.avviso).copy(lineHeight = 17.sp))
                            Text(
                                Testi.t(Chiave.AGENDA_GARANTITI), style = stile(13, FontWeight.Bold, p.avviso).copy(textDecoration = TextDecoration.Underline),
                                modifier = Modifier.clickable(role = Role.Button, onClick = azioni.onGarantiti).padding(vertical = 4.dp),
                            )
                        }
                    }
                }
                for (v in g.viaggi) SchedaViaggioAgenda(v, v.id == aperto, { onApriRiga(v.id) }, azioni)
            }
            if (testo == null) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.primario).clickable(role = Role.Button, onClick = azioni.onAggiungiViaggio),
                        contentAlignment = Alignment.Center,
                    ) { Text(Testi.t(Chiave.AGENDA_AGGIUNGI_VIAGGIO), style = stile(15, FontWeight.Medium, p.suPrimario)) }
                    PulsanteContorno(Testi.t(Chiave.AGENDA_IMPORTA), null, azioni.onImporta, Modifier.weight(1f))
                }
            }
            Text(
                Testi.t(Chiave.AGENDA_PIEDE) + " " + Testi.t(Chiave.AGENDA_CONDIVIDI), style = stile(12, colore = p.testo2).copy(lineHeight = 17.sp),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun SchedaImporta(testo: String, trovato: String?, azioni: AzioniAgenda) {
    val p = colori
    val nome = Testi.t(Chiave.AGENDA_INCOLLA)
    Column(Modifier.fillMaxWidth().scheda(p, 20.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(nome, style = stile(14, FontWeight.Medium, p.testo))
        BasicTextField(
            value = testo, onValueChange = azioni.onTesto, textStyle = stile(14, colore = p.testo).copy(lineHeight = 19.sp), cursorBrush = SolidColor(p.primario),
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp).border(1.dp, p.bordo, RoundedCornerShape(12.dp)).padding(12.dp)
                .semantics { contentDescription = nome },
        )
        if (testo.isNotBlank()) {
            Text(trovato ?: Testi.t(Chiave.AGENDA_NON_TROVATO), style = stile(13, FontWeight.Medium, if (trovato != null) p.suTonale else p.avviso))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PulsanteContorno(Testi.t(Chiave.ANNULLA), null, azioni.onAnnulla, Modifier.weight(1f))
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (trovato != null) p.primario else p.chip)
                    .clickable(enabled = trovato != null, role = Role.Button, onClick = azioni.onAggiungi),
                contentAlignment = Alignment.Center,
            ) { Text(Testi.t(Chiave.AGENDA_AGGIUNGI), style = stile(15, FontWeight.Medium, if (trovato != null) p.suPrimario else p.suChip)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchedaViaggioAgenda(v: RigaAgenda, aperta: Boolean, onApri: () -> Unit, azioni: AzioniAgenda) {
    val p = colori
    val oggi = v.numeroOggi
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).scheda(p, 20.dp).clickable(role = Role.Button, onClick = onApri).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(v.parte, style = stile(22, FontWeight.Bold, p.testo, cifreUguali = true))
            Text(if (v.arriva.isEmpty()) "" else "→ ${v.arriva}", style = stile(15, colore = p.testo2, cifreUguali = true), modifier = Modifier.weight(1f))
            Text(v.treno, style = stile(13, colore = p.testo2))
        }
        if (v.tratta.isNotEmpty()) TestoTratta(v.tratta, stile(15, colore = p.testo))
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icone.Campanella, contentDescription = null, tint = if (v.minuti > 0) p.suTonale else p.testo2, modifier = Modifier.size(16.dp))
            Text(v.promemoria, style = stile(13, colore = if (v.minuti > 0) p.suTonale else p.testo2))
        }
        if (aperta) {
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in ViaggioInProgramma.PROMEMORIA) {
                    val nome = if (m == 0) Testi.t(Chiave.AGENDA_SENZA_PROMEMORIA) else if (m < 60) "$m min" else "${m / 60} h"
                    ChipScelta(nome, m == v.minuti) { azioni.onPromemoria(v.id, m) }
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (oggi != null) PulsanteContorno(Testi.t(Chiave.AGENDA_APRI), null, { azioni.onApri(oggi) }, Modifier.weight(1f))
                PulsanteContorno(Testi.t(Chiave.AGENDA_ELIMINA), null, { azioni.onElimina(v.id) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun SchermataAgenda(app: MioTrenoApp, onAggiungiViaggio: () -> Unit, onApri: (Int) -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val arrivato by app.testoBiglietto.collectAsStateWithLifecycle()
    var testo by rememberSaveable { mutableStateOf<String?>(null) }
    var aperto by rememberSaveable { mutableStateOf<String?>(null) }
    val scioperi by app.scioperi.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.aggiornaScioperi() }
    // Il testo mandato da un'altra app («Condividi» dalla mail del biglietto).
    LaunchedEffect(arrivato) { arrivato?.let { testo = it } }
    DisposableEffect(Unit) { onDispose { app.testoBiglietto.value = null } }
    val conNotifiche = rememberConNotifiche()
    val adesso = adessoMs()
    val viaggi = remember(stato) { app.dati.viaggiInProgrammaDa(stato, adesso) }
    // Il testo incollato può essere lungo: si legge fuori dal thread dello schermo.
    val letto by produceState<ViaggioInProgramma?>(null, testo) {
        value = testo?.let { t -> withContext(Dispatchers.Default) { LettoreBiglietto.leggi(t, adessoMs()) } }
    }
    ContenutoAgenda(
        gruppi = SchedaAgenda.gruppi(viaggi, scioperi, app.dati.promemoriaScioperiDa(stato), adesso),
        testo = testo, trovato = letto?.let { SchedaAgenda.trovato(it) }, aperto = aperto, onApriRiga = { aperto = if (aperto == it) null else it },
        azioni = AzioniAgenda(
            onIndietro = onIndietro, onAggiungiViaggio = onAggiungiViaggio, onImporta = { testo = "" }, onTesto = { testo = it }, onAnnulla = { testo = null },
            onAggiungi = {
                letto?.let { v -> conNotifiche { app.dati.salvaViaggio(v, adessoMs()) } }
                testo = null
            },
            onGarantiti = { runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Avvisi.TRENI_GARANTITI))) } },
            onApri = onApri,
            onPromemoria = { id, minuti ->
                viaggi.firstOrNull { it.id == id }?.let { v -> conNotifiche { app.dati.salvaViaggio(v.conPromemoria(minuti), adessoMs()) } }
            },
            onElimina = { app.dati.togliViaggio(it) },
        ),
    )
}
