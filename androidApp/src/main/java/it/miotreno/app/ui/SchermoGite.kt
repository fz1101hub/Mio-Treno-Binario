package it.miotreno.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.ApriGita
import it.miotreno.core.schermate.GruppoMete
import it.miotreno.core.schermate.PaginaGite
import it.miotreno.core.schermate.RigaMeta
import it.miotreno.core.schermate.SceltaPillola
import it.miotreno.core.schermate.SchedaGite
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.delay

/** Le scelte in cima a «Dove vado in giornata». */
class ScelteGita(val da: String?, val giorni: List<SceltaPillola>, val giorno: Int, val durata: Int, val entro: Int)

class AzioniGita(
    val onIndietro: () -> Unit = {},
    val onDa: () -> Unit = {},
    val onGiorno: (Int) -> Unit = {},
    val onDurata: (Int) -> Unit = {},
    val onEntro: (Int) -> Unit = {},
    val onMeta: (RigaMeta) -> Unit = {},
)

/** «Dove vado in giornata»: le stazioni con un treno diretto da cui si riesce a tornare, come nella tavola M3-Giornata. */
@Composable
fun ContenutoGite(scelte: ScelteGita, pagina: PaginaGite?, azioni: AzioniGita) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.GITA_TITOLO), azioni.onIndietro)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CampoPartenza(scelte.da, azioni.onDa)
            FilaPillole(Testi.t(Chiave.GITA_GIORNO), scelte.giorni, scelte.giorno, azioni.onGiorno)
            FilaPillole(Testi.t(Chiave.GITA_IN_TRENO), SchedaGite.durate(), scelte.durata, azioni.onDurata)
            FilaPillole(Testi.t(Chiave.GITA_TORNO_ENTRO), SchedaGite.rientri(), scelte.entro, azioni.onEntro)
            if (scelte.da == null) return@Column
            if (pagina == null) {
                Attesa()
                return@Column
            }
            if (pagina.gruppi.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(pagina.quante, style = stile(13, colore = p.testo2), modifier = Modifier.weight(1f))
                Text(Testi.t(Chiave.GITA_ULTIMO_RITORNO), style = stile(13, colore = p.testo2))
            }
            for (g in pagina.gruppi) GruppoGite(g, azioni.onMeta)
            pagina.messaggio?.let { Messaggio(it) }
            pagina.nota?.let { Text(it, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp)) }
        }
    }
}

@Composable
private fun CampoPartenza(da: String?, onClick: () -> Unit) {
    val p = colori
    val forma = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(forma).background(p.superficie).border(BorderStroke(1.dp, p.bordo), forma)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icone.Treno, contentDescription = null, tint = p.testo, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(Testi.t(Chiave.GITA_PARTO_DA), style = stile(12, colore = p.testo2))
            Text(da ?: Testi.t(Chiave.GITA_SCEGLI_STAZIONE), style = stile(16, colore = p.testo), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FilaPillole(titolo: String, voci: List<SceltaPillola>, scelta: Int, onScegli: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(titolo, style = stile(13, colore = colori.testo2))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = titolo },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (v in voci) ChipScelta(v.nome, v.valore == scelta) { onScegli(v.valore) }
        }
    }
}

@Composable
private fun GruppoGite(g: GruppoMete, onMeta: (RigaMeta) -> Unit) {
    val p = colori
    var tutte by rememberSaveable(g.titolo, g.mete.size) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(g.titolo, style = stile(15, FontWeight.Bold, p.testo), modifier = Modifier.semantics { heading() })
        for (m in if (tutte) g.mete else g.mete.take(SchedaGite.VISIBILI)) RigaGita(m) { onMeta(m) }
        val altre = g.mete.size - SchedaGite.VISIBILI
        if (altre > 0 && !tutte) Row(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { tutte = true }.padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text(Testi.t(Chiave.GITA_ALTRE, altre.toString()), style = stile(14, FontWeight.Medium, p.primario)) }
    }
}

/** Una meta: quanto ci si mette e il primo treno, e dopo la linea tratteggiata l'ultimo per tornare. */
@Composable
private fun RigaGita(m: RigaMeta, onClick: () -> Unit) {
    val p = colori
    val linea = p.divisore
    val scala = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).height(IntrinsicSize.Min)
            .drawBehind { drawLine(linea, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1.dp.toPx()) }
            .clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = m.voce },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.nome, style = stile(16, FontWeight.Medium, p.testo), maxLines = righe(1), overflow = TextOverflow.Ellipsis)
            Text(m.sotto, style = stile(13, colore = p.testo2, cifreUguali = true))
        }
        DivisoreTratteggiato(9.dp)
        Column(
            Modifier.width(92.dp * scala).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) {
            Text(m.ritorno, style = stile(20, FontWeight.Bold, p.testo, cifreUguali = true), maxLines = 1)
            Text(m.arrivo, style = stile(12, colore = p.testo2, cifreUguali = true), maxLines = 1)
        }
    }
}

/** La pagina collegata all'orario sul telefono: [da] si sceglie con la ricerca delle stazioni, il resto con le pillole. */
@Composable
fun SchermataGite(app: MioTrenoApp, da: Stazione?, onDa: () -> Unit, onApri: (ApriGita) -> Unit, onIndietro: () -> Unit) {
    val giorni = SchedaGite.giorni(adessoMs())
    var giorno by rememberSaveable { mutableIntStateOf(SchedaGite.giornoProposto(adessoMs())) }
    var durata by rememberSaveable { mutableIntStateOf(SchedaGite.DURATA) }
    var entro by rememberSaveable { mutableIntStateOf(SchedaGite.ENTRO) }
    val scelto = giorno.coerceIn(giorni.first().valore, giorni.last().valore)
    var pagina by remember(da) { mutableStateOf<PaginaGite?>(null) }
    LaunchedEffect(da, scelto, durata, entro) {
        if (da == null) return@LaunchedEffect
        do {
            val nuova = SchedaGite.pagina(da, scelto, durata, entro, app.dati.preferenzeViaggio, adessoMs())
            pagina = nuova
            if (nuova.riprova) delay(2_000)
        } while (nuova.riprova)
    }
    ContenutoGite(
        ScelteGita(da?.nomeBello, giorni, scelto, durata, entro), pagina,
        AzioniGita(
            onIndietro = onIndietro, onDa = onDa, onGiorno = { giorno = it }, onDurata = { durata = it }, onEntro = { entro = it },
            onMeta = { m -> if (da != null) onApri(SchedaGite.apri(da, scelto, m.meta)) },
        ),
    )
}
