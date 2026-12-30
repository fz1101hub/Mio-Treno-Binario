package it.miotreno.app.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.schermate.RigaUrbana
import it.miotreno.core.schermate.RischioVista
import it.miotreno.core.schermate.TonoPassaggio

// La strada in città di «Porta a porta»: una fascia nelle schede dei risultati, le righe intere nel viaggio.

private fun icona(r: RigaUrbana): ImageVector = when (r.tipo) {
    TipoTratto.PIEDI -> Icone.Pedone
    TipoTratto.MAPPE -> Icone.Luogo
    TipoTratto.MEZZO -> iconaMezzo(r.modo)
}

/** «Esci alle 7:52 · Metro B», sopra il primo treno o sotto l'ultimo, come le fasce dei cambi. */
@Composable
internal fun FasciaStrada(testo: String) {
    val p = colori
    Column(Modifier.fillMaxWidth().background(p.divisore)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 1.dp).background(p.neutroSfondo).padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icone.Pedone, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
            Text(testo, style = stile(13, FontWeight.Medium, p.testo), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** I pezzi di strada, uno sotto l'altro; toccandone uno si apre quel pezzo nelle mappe. */
@Composable
internal fun RigheStrada(righe: List<RigaUrbana>, onMappe: ((RigaUrbana) -> Unit)?) {
    val p = colori
    righe.forEachIndexed { i, r ->
        if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 60.dp).heightIn(min = 1.dp, max = 1.dp).background(p.divisore))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .then(if (onMappe == null) Modifier else Modifier.clickable(role = Role.Button) { onMappe(r) })
                .semantics(mergeDescendants = true) { }
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val colore = r.colore?.let { Color(0xFF000000 or it.toLong()) }
            Box(Modifier.size(32.dp).background(colore ?: p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                val sopra = if (colore == null) p.suTonale else if (colore.luminance() > 0.45f) Color.Black else Color.White
                Icon(icona(r), contentDescription = null, tint = sopra, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.titolo, style = stile(14, FontWeight.Medium, p.testo))
                Text(r.sotto, style = stile(13, colore = p.testo2))
                // «● In diretta · passa fra 10 min»; di un mezzo che non dice dov'è, «Orario previsto».
                r.stato?.let { StatoMezzo(it, if (r.tono == TonoPassaggio.ORARIO) r.tono else TonoPassaggio.VIVO, 13) }
            }
            val parte = r.parte
            val arriva = r.arriva
            if (parte != null && arriva != null) {
                Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(parte, style = stile(14, FontWeight.Bold, p.testo, cifreUguali = true), maxLines = 1, softWrap = false)
                    val barrata = r.barrata
                    if (barrata == null) Text(arriva, style = stile(13, colore = p.testo2, cifreUguali = true), maxLines = 1, softWrap = false)
                    else {
                        Text(barrata, style = stile(13, colore = p.testo2, cifreUguali = true).copy(textDecoration = TextDecoration.LineThrough), maxLines = 1, softWrap = false)
                        Text(r.ritardo.orEmpty(), style = stile(14, FontWeight.Bold, if (r.tono == TonoPassaggio.RITARDO) p.avviso else p.primario), maxLines = 1)
                    }
                }
            } else {
                Icon(Icone.Esterno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Un mezzo in ritardo fa rischiare il treno: l'avviso e le strade che si possono fare, la migliore già scelta. */
@Composable
internal fun RischioTreno(r: RischioVista, onCambia: () -> Unit, onAspetta: () -> Unit, treno: @Composable () -> Unit) {
    val p = colori
    var scelta by remember(r.titolo) { mutableIntStateOf(0) }
    Row(
        Modifier.fillMaxWidth().background(p.avvisoSfondo, RoundedCornerShape(16.dp)).border(1.dp, p.avvisoBordo, RoundedCornerShape(16.dp)).semantics(mergeDescendants = true) { }
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).background(p.avviso, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icone.Avviso, contentDescription = null, tint = p.suAvviso, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(r.titolo, style = stile(16, FontWeight.Bold, p.avviso))
            Text(r.testo, style = stile(14, colore = p.testo))
        }
    }
    if (r.scelte.isNotEmpty()) {
        Text(r.sezione, style = stile(17, FontWeight.Medium, p.testo), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            r.scelte.forEachIndexed { i, s ->
                val scelto = r.pulsante != null && i == scelta
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie)
                        .border(if (scelto) 2.dp else 1.dp, if (scelto) p.primario else p.divisore, RoundedCornerShape(16.dp))
                        .then(if (r.pulsante == null) Modifier else Modifier.selectable(selected = scelto, role = Role.RadioButton) { scelta = i })
                        .semantics(mergeDescendants = true) { }.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(s.titolo, style = stile(16, FontWeight.Medium, p.testo))
                    Text(s.sotto, style = stile(14, colore = p.testo2))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.arrivo, style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                        Text(
                            s.margine, style = stile(12, FontWeight.Bold, if (s.buona) p.suTonale else p.avviso), maxLines = 1,
                            modifier = Modifier.background(if (s.buona) p.tonale else p.avvisoSfondo, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
    treno()
    if (r.pulsante != null) PulsantePieno(if (scelta == 0) r.pulsante.orEmpty() else r.scelte[scelta].titolo, { if (scelta == 0) onCambia() else onAspetta() }, Modifier.fillMaxWidth())
    if (r.scelte.isNotEmpty()) Text(r.nota, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
}

/** La strada come scheda a sé, nel viaggio. */
@Composable
internal fun SchedaStrada(righe: List<RigaUrbana>, onMappe: (RigaUrbana) -> Unit) {
    if (righe.isNotEmpty()) Column(Modifier.fillMaxWidth().scheda(colori, 20.dp)) { RigheStrada(righe, onMappe) }
}
