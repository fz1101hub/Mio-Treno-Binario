package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.schermate.RigaUrbana

// La strada in città di «Porta a porta»: una fascia nelle schede dei risultati, le righe intere nel viaggio.

private fun icona(r: RigaUrbana): ImageVector = when (r.tipo) {
    TipoTratto.PIEDI -> Icone.Pedone
    TipoTratto.MAPPE -> Icone.Luogo
    TipoTratto.MEZZO -> when (r.modo) {
        ModoUrbano.BUS -> Icone.Bus
        ModoUrbano.BATTELLO -> Icone.Battello
        else -> Icone.Treno
    }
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
            }
            val parte = r.parte
            val arriva = r.arriva
            if (parte != null && arriva != null) {
                Column(Modifier.width(44.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(parte, style = stile(14, FontWeight.Bold, p.testo, cifreUguali = true), maxLines = 1)
                    Text(arriva, style = stile(13, colore = p.testo2, cifreUguali = true), maxLines = 1)
                }
            } else {
                Icon(Icone.Esterno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** La strada come scheda a sé, nel viaggio. */
@Composable
internal fun SchedaStrada(righe: List<RigaUrbana>, onMappe: (RigaUrbana) -> Unit) {
    if (righe.isNotEmpty()) Column(Modifier.fillMaxWidth().scheda(colori, 20.dp)) { RigheStrada(righe, onMappe) }
}
