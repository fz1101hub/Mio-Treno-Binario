package it.miotreno.app.ui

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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.preferenze.Ordine
import it.miotreno.core.preferenze.Passo
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.risultati.TempoCambio
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

private val NOMI_TIPI = listOf(
    TipoPreferenza.FRECCE to Chiave.FILTRO_FRECCE,
    TipoPreferenza.INTERCITY to Chiave.FILTRO_INTERCITY,
    TipoPreferenza.REGIONALI to Chiave.FILTRO_REGIONALI,
    TipoPreferenza.ITALO to Chiave.FILTRO_ITALO,
    TipoPreferenza.BUS to Chiave.TIPO_BUS,
    TipoPreferenza.NOTTE to Chiave.TIPO_NOTTE,
)

/** «Preferenze di viaggio» come nella tavola M3-Preferenze. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContenutoPreferenze(
    p: PreferenzeViaggio,
    onCambia: (PreferenzeViaggio) -> Unit,
    onSalaBlu: () -> Unit,
    onApplica: () -> Unit,
    onIndietro: () -> Unit,
) {
    val c = colori
    Column(Modifier.fillMaxSize().background(c.sfondo)) {
        TestataIndietro(Testi.t(Chiave.PREFERENZE_VIAGGIO), onIndietro) {
            Box(
                Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { onCambia(PreferenzeViaggio()) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(Testi.t(Chiave.RIPRISTINA), style = stile(14, FontWeight.Medium, c.primario))
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SezionePref(Testi.t(Chiave.METTI_PRIMA)) {
                Unito(
                    listOf(Testi.t(Chiave.FILTRO_VELOCI), Testi.t(Chiave.FILTRO_CAMBI), Testi.t(Chiave.ORDINE_PIEDI)),
                    listOf(Ordine.VELOCI, Ordine.CAMBI, Ordine.PIEDI).indexOf(p.ordine),
                ) { i ->
                    val nuovo = listOf(Ordine.VELOCI, Ordine.CAMBI, Ordine.PIEDI)[i]
                    onCambia(p.copy(ordine = if (nuovo == p.ordine) Ordine.PARTENZA else nuovo))
                }
                Text(Testi.t(Chiave.ORDINE_NOTA), style = stile(12, colore = c.testo2))
            }
            SezionePref(Testi.t(Chiave.PASSO_PIEDI)) {
                Unito(
                    listOf(Testi.t(Chiave.PASSO_LENTO), Testi.t(Chiave.PASSO_NORMALE), Testi.t(Chiave.PASSO_VELOCE)),
                    Passo.entries.indexOf(p.passo),
                ) { onCambia(p.copy(passo = Passo.entries[it])) }
            }
            SezionePref(Testi.t(Chiave.MASSIMO_PIEDI)) {
                Minuti(listOf(5, 10, 15, 20), p.piedi) { onCambia(p.copy(piedi = it)) }
                Text(Testi.t(Chiave.PIEDI_NOTA, p.piedi.toString(), p.metriAPiedi.toString()), style = stile(12, colore = c.testo2))
            }
            SezionePref(Testi.t(Chiave.CAMBIO_TEMPO)) {
                Minuti(TempoCambio.SCELTE, p.cambio) { onCambia(p.copy(cambio = it)) }
                Text(Testi.t(Chiave.CAMBIO_TEMPO_NOTA, p.cambio.toString()), style = stile(12, colore = c.testo2))
            }
            SezionePref(Testi.t(Chiave.TIPI_TRENO)) {
                Text(Testi.t(Chiave.TIPI_TRENO_NOTA), style = stile(12, colore = c.testo2))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((tipo, chiave) in NOMI_TIPI) {
                        val nome = Testi.t(chiave)
                        val stato = p.stato(tipo)
                        val (sfondo, bordo, testo) = when (stato) {
                            PreferenzeViaggio.PREFERITO -> Triple(c.tonale, c.linea, c.suTonale)
                            PreferenzeViaggio.EVITATO -> Triple(c.superficie, c.erroreBordo, c.erroreTesto)
                            else -> Triple(c.chip, c.chip, c.suChip)
                        }
                        val parola = Testi.t(
                            when (stato) {
                                PreferenzeViaggio.PREFERITO -> Chiave.TIPO_PREFERITO
                                PreferenzeViaggio.EVITATO -> Chiave.TIPO_EVITATO
                                else -> Chiave.TIPO_INDIFFERENTE
                            },
                            nome,
                        )
                        Row(
                            Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(sfondo).border(1.dp, bordo, RoundedCornerShape(18.dp))
                                .clickable(role = Role.Button) { onCambia(p.tocca(tipo)) }
                                .clearAndSetSemantics {
                                    contentDescription = parola
                                    role = Role.Button
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val segno = when (stato) {
                                PreferenzeViaggio.PREFERITO -> "✓"
                                PreferenzeViaggio.EVITATO -> "✕"
                                else -> ""
                            }
                            // Come nella tavola: lo spazio del segno c'è anche quando è vuoto.
                            Text(segno, style = stile(12, FontWeight.Bold, testo))
                            Text(
                                nome,
                                style = stile(14, FontWeight.Medium, testo).copy(
                                    textDecoration = if (stato == PreferenzeViaggio.EVITATO) TextDecoration.LineThrough else null,
                                ),
                            )
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().scheda(c, 20.dp)) {
                RigaInterruttore(Icone.Sedia, Testi.t(Chiave.SEDIA_TITOLO), Testi.t(Chiave.SEDIA_NOTA), p.sedia) { onCambia(p.copy(sedia = it)) }
                if (p.sedia) {
                    Column(Modifier.padding(start = 48.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(Testi.t(Chiave.SEDIA_INFO), style = stile(13, colore = c.testo2))
                        Text(
                            Testi.t(Chiave.SALA_BLU_LINK),
                            style = stile(14, FontWeight.Medium, c.primario),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onSalaBlu),
                        )
                    }
                }
                Box(Modifier.padding(start = 48.dp).fillMaxWidth().height(1.dp).background(c.divisore))
                RigaInterruttore(Icone.Bici, Testi.t(Chiave.BICI_TITOLO), Testi.t(Chiave.BICI_NOTA), p.bici) { onCambia(p.copy(bici = it)) }
            }
        }
        Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)) {
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(c.primario)
                    .clickable(role = Role.Button, onClick = onApplica),
                contentAlignment = Alignment.Center,
            ) {
                Text(Testi.t(Chiave.APPLICA_RICERCA), style = stile(16, FontWeight.Medium, c.suPrimario))
            }
        }
    }
}

@Composable
private fun SezionePref(titolo: String, contenuto: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(titolo, style = stile(14, FontWeight.Bold, colori.testo), modifier = Modifier.semantics { heading() })
        contenuto()
    }
}

/** Una pillola per ogni scelta: «5 min», «10 min»… */
@Composable
private fun Minuti(scelte: List<Int>, scelti: Int, onScegli: (Int) -> Unit) {
    val c = colori
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in scelte) {
            val scelto = m == scelti
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (scelto) c.selezione else c.chip)
                    .selectable(scelto, role = Role.RadioButton) { onScegli(m) },
                contentAlignment = Alignment.Center,
            ) {
                Text(Testi.t(Chiave.MINUTI_BREVI, m.toString()), style = stile(14, FontWeight.Medium, if (scelto) c.suSelezione else c.suChip))
            }
        }
    }
}

/** Scelta in un'unica pillola con i separatori (la tavola: alta 44, bordo grigio). */
@Composable
private fun Unito(voci: List<String>, scelta: Int, onScegli: (Int) -> Unit) {
    val c = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).height(IntrinsicSize.Min).clip(RoundedCornerShape(22.dp)).border(1.dp, c.bordo, RoundedCornerShape(22.dp)).selectableGroup(),
    ) {
        voci.forEachIndexed { i, voce ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(c.bordo))
            val scelto = i == scelta
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (scelto) c.selezione else c.superficie)
                    .selectable(scelto, role = Role.RadioButton) { onScegli(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(voce, style = stile(14, FontWeight.Medium, if (scelto) c.suSelezione else c.testo), maxLines = 1)
            }
        }
    }
}

@Composable
private fun RigaInterruttore(
    icona: androidx.compose.ui.graphics.vector.ImageVector,
    titolo: String,
    nota: String,
    acceso: Boolean,
    onCambia: (Boolean) -> Unit,
) {
    val c = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icona, contentDescription = null, tint = c.suTonale, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titolo, style = stile(15, FontWeight.Medium, c.testo))
            Text(nota, style = stile(12, colore = c.testo2))
        }
        Interruttore(acceso, titolo, onCambia)
    }
}

/** Le preferenze collegate ai dati (si sincronizzano con gli altri dispositivi). */
@Composable
fun SchermataPreferenze(app: MioTrenoApp, onApplica: () -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val preferenze = remember(stato) { app.dati.preferenzeViaggioDa(stato) }
    ContenutoPreferenze(
        p = preferenze,
        onCambia = { app.dati.preferenzeViaggio = it },
        onSalaBlu = {
            runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.rfi.it/it/stazioni/pagine-stazioni/accessibilita.html"))) }
        },
        onApplica = onApplica,
        onIndietro = onIndietro,
    )
}
