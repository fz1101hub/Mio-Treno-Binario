package it.miotreno.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

class AzioniTreno(
    val onIndietro: () -> Unit = {},
    val onPreferito: () -> Unit = {},
    val onAvvisami: () -> Unit = {},
)

/** Lo stato di un treno come nella tavola M3-Treno. [extra] è per le funzioni a scelta (stima, indennizzo). */
@Composable
fun ContenutoTreno(d: DatiTreno, azioni: AzioniTreno, extra: @Composable () -> Unit = {}) {
    val prossimaNomeOra = d.prossimaNome
    val ritardoOra = d.ritardo
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(d.titolo, azioni.onIndietro, sottotitolo = d.sotto) {
            PulsanteIcona(
                if (d.preferito) Icone.StellaPieno else Icone.Stella,
                Testi.t(if (d.preferito) Chiave.TOGLI_PREFERITI else Chiave.SALVA_TRA_PREFERITI),
                azioni.onPreferito,
                tinta = p.primario,
            )
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp)) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(Testi.t(Chiave.ULTIMO_RILEVAMENTO_TITOLO), style = stile(13, colore = p.testo2))
                    Text(d.ultimo ?: "–", style = stile(16, FontWeight.Medium, p.testo))
                    if (prossimaNomeOra != null) {
                        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
                        Text(Testi.t(Chiave.PROSSIMA_FERMATA_TITOLO), style = stile(13, colore = p.testo2))
                        Text(
                            buildAnnotatedString {
                                val prevista = d.prossimaPrevista
                                if (prevista != null && prevista != d.prossimaOrario) {
                                    append(Testi.t(Chiave.LUOGO_ALLE, prossimaNomeOra, "").trimEnd() + " ")
                                    withStyle(SpanStyle(color = p.avviso, fontWeight = FontWeight.Bold)) { append(prevista) }
                                    append(" ")
                                    withStyle(SpanStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = p.testo2, textDecoration = TextDecoration.LineThrough)) {
                                        append(d.prossimaOrario ?: "")
                                    }
                                } else {
                                    append(Testi.t(Chiave.LUOGO_ALLE, prossimaNomeOra, d.prossimaOrario ?: ""))
                                }
                            },
                            style = stile(16, FontWeight.Medium, p.testo),
                        )
                    }
                }
                DivisoreTratteggiato(14.dp)
                when {
                    d.soppresso -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, larghezza = 92.dp, dimensione = 13)
                    ritardoOra == null -> ColonnaRitardo(Testi.t(Chiave.VOCE_RITARDO), "–", p.testo2, larghezza = 92.dp, dimensione = 32, nota = d.dati)
                    else -> ColonnaRitardo(
                        Testi.t(Chiave.VOCE_RITARDO), numeroRitardo(ritardoOra), coloreRitardo(p, ritardoOra),
                        larghezza = 92.dp, dimensione = 32, nota = d.dati,
                    )
                }
            }
            val future = d.fermate.filter { !it.passata && !it.soppressa && it.prevista != null }
            if (future.isNotEmpty()) ACheOraArriva(d.titolo, future)
            Column(Modifier.padding(top = 4.dp)) {
                d.fermate.forEachIndexed { i, f -> RigaFermataTreno(f, ultima = i == d.fermate.lastIndex) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(p.tonale)
                        .clickable(role = Role.Button, onClick = azioni.onAvvisami),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icone.Campanella, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                    Text(Testi.t(if (d.seguito) Chiave.SMETTI_DI_SEGUIRE else Chiave.AVVISAMI), style = stile(14, FontWeight.Medium, p.suTonale))
                }
                PulsanteContorno(
                    Testi.t(if (d.preferito) Chiave.TOGLI_PREFERITI else Chiave.NEI_PREFERITI),
                    if (d.preferito) Icone.StellaPieno else Icone.Stella,
                    azioni.onPreferito,
                    Modifier.weight(1f),
                    altezza = 44.dp,
                )
            }
            extra()
        }
    }
}

@Composable
private fun ACheOraArriva(treno: String, future: List<FermataTreno>) {
    val p = colori
    // La stazione scelta resta mentre il treno va avanti.
    var scelta by rememberSaveable(treno) { mutableStateOf(future.last().nome) }
    var aperto by remember { mutableStateOf(false) }
    val f = future.firstOrNull { it.nome == scelta } ?: future.last()
    Row(
        Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(p.superficie)
                    .border(1.dp, p.bordo, RoundedCornerShape(12.dp))
                    .clickable(role = Role.DropdownList) { aperto = true }
                    .padding(start = 12.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(Testi.t(Chiave.A_CHE_ORA_ARRIVA), style = stile(12, colore = p.testo2))
                    Text(f.nome, style = stile(15, colore = p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icone.Giu, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
                for (x in future) DropdownMenuItem(text = { Text(x.nome) }, onClick = { scelta = x.nome; aperto = false })
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(f.prevista ?: f.ora, style = stile(22, FontWeight.Bold, if (f.prevista != null && f.prevista != f.ora) p.avviso else p.testo))
            Text(Testi.t(Chiave.PREVISTA_ALLE, f.ora), style = stile(12, colore = p.testo2))
        }
    }
}

@Composable
internal fun RigaFermataTreno(f: FermataTreno, ultima: Boolean) {
    val binarioOra = f.binario
    val p = colori
    val attenuata = f.passata || f.soppressa
    val coloreTesto = if (attenuata) p.testo2 else p.testo
    val bordoPunto = if (attenuata) p.bordo else p.linea
    val pieno = if (attenuata) p.bordo else p.superficie
    val linea = if (attenuata) p.bordo else p.linea
    val descrizione = listOfNotNull(f.ora, f.nome, f.nota, binarioOra?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 42.dp).height(IntrinsicSize.Min).clearAndSetSemantics { contentDescription = descrizione },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(f.ora, style = stile(14, FontWeight.Bold, coloreTesto, cifreUguali = true), modifier = Modifier.widthIn(min = 40.dp), maxLines = 1, softWrap = false)
        Canvas(Modifier.width(14.dp).fillMaxHeight()) {
            val r = 6.dp.toPx()
            val bordo = 3.dp.toPx()
            if (!ultima) drawLine(linea, Offset(size.width / 2, r * 2), Offset(size.width / 2, size.height), strokeWidth = 2.dp.toPx())
            drawCircle(pieno, r - bordo / 2, Offset(size.width / 2, r))
            drawCircle(bordoPunto, r - bordo / 2, Offset(size.width / 2, r), style = androidx.compose.ui.graphics.drawscope.Stroke(bordo))
        }
        Row(Modifier.weight(1f).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(f.nome, style = stile(14, FontWeight.Medium, coloreTesto))
                if (f.nota.isNotEmpty()) {
                    Text(f.nota, style = stile(12, colore = if (f.soppressa) p.errore else if (attenuata) p.testo2 else p.avviso))
                }
            }
            if (binarioOra != null) RiquadroBinarioPiccolo(binarioOra, if (f.binarioConfermato) StatoBinario.CONFERMATO else StatoBinario.PREVISTO)
        }
    }
}

