package it.miotreno.app.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.miotreno.core.linee.Uscita
import it.miotreno.core.schermate.AdessoFinestrino
import it.miotreno.core.schermate.ConsiglioPosto
import it.miotreno.core.schermate.ConsiglioUscita
import it.miotreno.core.schermate.PaginaFinestrino
import it.miotreno.core.schermate.RigaFinestrino
import it.miotreno.core.schermate.TipoRigaFinestrino
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Una carrozza vista dall'alto, con i posti giusti accesi: [destra] null se un lato vale l'altro. Il treno va verso l'alto. */
@Composable
fun DisegnoPosto(destra: Boolean?, lato: Dp = 44.dp) {
    val p = colori
    Canvas(Modifier.size(lato)) {
        val u = size.width / 44f
        drawRoundRect(p.marchio, cornerRadius = CornerRadius(12 * u))
        for (riga in 0..1) for (x in listOf(7f, 15f, 30f)) {
            val acceso = destra != null && (x > 20f) == destra
            drawRoundRect(
                if (acceso) Color(0xFF7FDBB5) else Color.White.copy(alpha = 0.28f),
                topLeft = Offset(x * u, (9 + riga * 14) * u), size = Size(7 * u, 11 * u), cornerRadius = CornerRadius(2.5f * u),
            )
        }
    }
}

/** «Siediti a destra · Il mare per 48 min»: nel dettaglio di una corsa e in ogni treno di un viaggio con cambio. */
@Composable
fun SchedaPosto(posto: ConsiglioPosto, onClick: () -> Unit) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp)).scheda(p, 16.dp).clickable(role = Role.Button, onClickLabel = Testi.t(Chiave.FINESTRINO_TITOLO), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DisegnoPosto(posto.destra)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(posto.titolo, style = stile(15, FontWeight.Medium, p.testo))
            Text(posto.sotto, style = stile(12, colore = p.testo2))
        }
        Icon(Icone.Avanti, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
    }
}

/** «Sali in testa · A Firenze ti trovi davanti all'uscita». */
@Composable
fun SchedaUscita(c: ConsiglioUscita) = RigaInfo(Icone.Pedone, c.titolo, c.sotto)

@Composable
private fun RigaInfo(icona: ImageVector, titolo: String, sotto: String?, onClick: (() -> Unit)? = null) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).scheda(p, 16.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) { })
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(32.dp).background(p.chip, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icona, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titolo, style = stile(15, FontWeight.Medium, p.testo))
            if (sotto != null) Text(sotto, style = stile(12, colore = p.testo2))
        }
        if (onClick != null) Icon(Icone.Avanti, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
    }
}

/** In «In viaggio»: quello che si vede fra poco e la prossima galleria. */
@Composable
fun SchedaAdesso(a: AdessoFinestrino, onClick: () -> Unit) {
    val galleria = a.galleria
    val vista = a.vista
    when {
        vista != null -> RigaInfo(Icone.Finestrino, vista, galleria, onClick)
        galleria != null -> RigaInfo(Icone.Galleria, galleria, Testi.t(Chiave.GALLERIA_NOTA), onClick)
        else -> RigaInfo(Icone.Finestrino, Testi.t(Chiave.FINESTRINO_TITOLO), Testi.t(Chiave.FINESTRINO_APRI), onClick)
    }
}

/** Arrivati: «Dov'era l'uscita a Firenze?», una volta per stazione. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DomandaUscita(stazione: String, segnata: Uscita?, onScegli: (Uscita) -> Unit) {
    val p = colori
    Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(Testi.t(Chiave.USCITA_DOMANDA, stazione), style = stile(15, FontWeight.Medium, p.testo))
        Text(Testi.t(if (segnata == null) Chiave.USCITA_DOMANDA_SOTTO else Chiave.USCITA_GRAZIE), style = stile(12, colore = p.testo2))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((u, testo) in listOf(Uscita.TESTA to Chiave.USCITA_TESTA, Uscita.CENTRO to Chiave.USCITA_CENTRO, Uscita.CODA to Chiave.USCITA_CODA)) {
                ChipScelta(Testi.t(testo), u == segnata) { onScegli(u) }
            }
        }
    }
}

/** «Dal finestrino»: dove sedersi, che cosa si vede e a che ora, le gallerie. */
@Composable
fun ContenutoFinestrino(v: PaginaFinestrino, onIndietro: () -> Unit) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FINESTRINO_TITOLO), onIndietro, sottotitolo = v.treno)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TestoTratta(v.tratta, stile(15, colore = p.testo2), righe = 2)
            Column(Modifier.fillMaxWidth().scheda(p, 20.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    DisegnoPosto(v.posto.destra, 64.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(v.posto.titolo, style = stile(24, FontWeight.Bold, p.testo))
                        Text(v.posto.sotto, style = stile(14, colore = p.testo2))
                    }
                }
                if (v.posto.ombra.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
                    Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icone.Sole, contentDescription = null, tint = p.avviso, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(Testi.t(Chiave.PER_OMBRA), style = stile(12, colore = p.testo2))
                            Text(v.posto.ombra, style = stile(15, FontWeight.Medium, p.testo))
                        }
                    }
                }
            }
            v.uscita?.let { SchedaUscita(it) }
            if (v.righe.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                v.righe.forEachIndexed { i, r -> RigaVista(r, prima = i == 0, ultima = i == v.righe.lastIndex) }
            }
            for (n in v.note) Text(n, style = stile(12, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

private val TipoRigaFinestrino.icona: ImageVector
    get() = when (this) {
        TipoRigaFinestrino.ACQUA -> Icone.Acqua
        TipoRigaFinestrino.MONTE -> Icone.Monte
        TipoRigaFinestrino.LUOGO -> Icone.Castello
        TipoRigaFinestrino.GALLERIA -> Icone.Galleria
        TipoRigaFinestrino.INVERSIONE -> Icone.Inverti
    }

/** L'ora, il pallino sulla linea, e quello che si vede: i posti più belli in un riquadro. */
@Composable
private fun RigaVista(r: RigaFinestrino, prima: Boolean, ultima: Boolean) {
    val p = colori
    val spenta = r.tipo == TipoRigaFinestrino.GALLERIA || r.tipo == TipoRigaFinestrino.INVERSIONE
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            r.ora, style = stile(14, FontWeight.Bold, if (spenta) p.testo2 else p.testo, cifreUguali = true), maxLines = 1, softWrap = false,
            modifier = Modifier.widthIn(min = 42.dp).padding(top = if (r.spicca) 14.dp else 4.dp),
        )
        Canvas(Modifier.width(14.dp).fillMaxHeight()) {
            val y = (if (r.spicca) 23.dp else 13.dp).toPx()
            val x = size.width / 2
            drawLine(p.linea, Offset(x, if (prima) y else 0f), Offset(x, if (ultima) y else size.height), strokeWidth = 3.dp.toPx())
            drawCircle(if (r.spicca) p.linea else p.sfondo, 6.dp.toPx(), Offset(x, y))
            drawCircle(p.linea, 5.dp.toPx(), Offset(x, y), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
        }
        val dentro = Modifier.weight(1f).padding(bottom = if (ultima) 0.dp else if (r.spicca) 10.dp else 14.dp)
        Row(
            if (r.spicca) dentro.background(p.tonale, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp) else dentro.padding(top = 2.dp),
            verticalAlignment = if (r.spicca) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.titolo, style = stile(if (r.spicca) 17 else 15, if (spenta) FontWeight.Normal else if (r.spicca) FontWeight.Bold else FontWeight.Medium, if (r.spicca) p.suTonale else if (spenta) p.testo2 else p.testo))
                Text(r.sotto, style = stile(13, colore = if (r.spicca) p.suTonale else p.testo2))
            }
            Icon(r.tipo.icona, contentDescription = null, tint = if (r.spicca) p.suTonale else p.testo2, modifier = Modifier.size(if (r.spicca) 26.dp else 20.dp))
        }
    }
}

/** La pagina sopra quella da cui si apre: «Indietro» ci torna. */
@Composable
fun SopraFinestrino(v: PaginaFinestrino, onIndietro: () -> Unit) {
    BackHandler(onBack = onIndietro)
    ContenutoFinestrino(v, onIndietro)
}
