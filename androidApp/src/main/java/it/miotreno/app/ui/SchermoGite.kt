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
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.ApriGita
import it.miotreno.core.schermate.GruppoMete
import it.miotreno.core.schermate.PaginaGite
import it.miotreno.core.schermate.PaginaInsieme
import it.miotreno.core.schermate.RigaInsieme
import it.miotreno.core.schermate.RigaMeta
import it.miotreno.core.schermate.SceltaPillola
import it.miotreno.core.schermate.SchedaGite
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.delay

/** Le scelte in cima a «Dove vado in giornata». */
class ScelteGita(
    val da: String?, val giorni: List<SceltaPillola>, val giorno: Int, val durata: Int, val entro: Int,
    /** «A metà strada»: da dove parte l'altra persona; null da soli. */
    val altra: String? = null,
    /** In due: [SchedaGite.META_STRADA] o [SchedaGite.STESSO_TRENO], e dove si va con lo stesso treno. */
    val modo: Int = SchedaGite.META_STRADA,
    val dove: String? = null,
)

class AzioniGita(
    val onIndietro: () -> Unit = {},
    val onDa: () -> Unit = {},
    val onGiorno: (Int) -> Unit = {},
    val onDurata: (Int) -> Unit = {},
    val onEntro: (Int) -> Unit = {},
    val onMeta: (RigaMeta) -> Unit = {},
    val onAltra: () -> Unit = {},
    val onTogliAltra: () -> Unit = {},
    val onModo: (Int) -> Unit = {},
    val onDove: () -> Unit = {},
    val onInsieme: (RigaInsieme) -> Unit = {},
)

/** «Dove vado in giornata»: le stazioni con un treno diretto da cui si riesce a tornare, come nella tavola M3-Giornata. */
@Composable
fun ContenutoGite(scelte: ScelteGita, pagina: PaginaGite?, azioni: AzioniGita, insieme: PaginaInsieme? = null) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.GITA_TITOLO), azioni.onIndietro)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CampoPartenza(Testi.t(Chiave.GITA_PARTO_DA), scelte.da, azioni.onDa)
            if (scelte.altra != null) CampoPartenza(Testi.t(Chiave.META_ALTRA_PERSONA), scelte.altra, azioni.onAltra, azioni.onTogliAltra)
            else if (scelte.da != null) AggiungiAltra(azioni.onAltra)
            val stesso = scelte.altra != null && scelte.modo == SchedaGite.STESSO_TRENO
            if (scelte.altra != null) FilaPillole(Testi.t(Chiave.INSIEME_MODO), SchedaGite.modi(), scelte.modo, azioni.onModo)
            if (stesso) CampoPartenza(Testi.t(Chiave.INSIEME_DOVE), scelte.dove, azioni.onDove)
            FilaPillole(Testi.t(Chiave.GITA_GIORNO), scelte.giorni, scelte.giorno, azioni.onGiorno)
            if (stesso) {
                TreniInsieme(insieme, azioni.onInsieme)
                return@Column
            }
            FilaPillole(Testi.t(Chiave.GITA_IN_TRENO), SchedaGite.durate(), scelte.durata, azioni.onDurata)
            FilaPillole(Testi.t(Chiave.GITA_TORNO_ENTRO), SchedaGite.rientri(), scelte.entro, azioni.onEntro)
            if (scelte.da == null) return@Column
            if (pagina == null) {
                Attesa()
                return@Column
            }
            if (pagina.gruppi.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(pagina.quante, style = stile(13, colore = p.testo2), modifier = Modifier.weight(1f))
                Text(pagina.colonna, style = stile(13, colore = p.testo2))
            }
            for (g in pagina.gruppi) GruppoGite(g, azioni.onMeta)
            pagina.messaggio?.let { Messaggio(it) }
            pagina.nota?.let { Text(it, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp)) }
        }
    }
}

/** «Stesso treno»: chi sale dove, e a che ora si arriva insieme. */
@Composable
private fun TreniInsieme(v: PaginaInsieme?, onTreno: (RigaInsieme) -> Unit) {
    val p = colori
    if (v == null) return Attesa()
    if (v.righe.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(v.quanti, style = stile(13, colore = p.testo2), modifier = Modifier.weight(1f))
        Text(v.colonna, style = stile(13, colore = p.testo2))
    }
    for (r in v.righe) RigaDivisa(r.nome, r.mia + "\n" + r.altra, r.arrivo, r.insieme, r.voce) { onTreno(r) }
    v.messaggio?.let { Messaggio(it) }
    v.nota?.let { Text(it, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp)) }
}

@Composable
private fun CampoPartenza(etichetta: String, da: String?, onClick: () -> Unit, onTogli: (() -> Unit)? = null) {
    val p = colori
    val forma = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(forma).background(p.superficie).border(BorderStroke(1.dp, p.bordo), forma)
            .clickable(role = Role.Button, onClick = onClick).padding(start = 14.dp, end = if (onTogli == null) 14.dp else 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icone.Treno, contentDescription = null, tint = p.testo, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(etichetta, style = stile(12, colore = p.testo2))
            Text(da ?: Testi.t(Chiave.GITA_SCEGLI_STAZIONE), style = stile(16, colore = p.testo), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onTogli != null) PulsanteIcona(Icone.Chiudi, Testi.t(Chiave.META_TOGLI), onTogli, tinta = p.testo2)
    }
}

/** «Vi incontrate in due?»: aggiunge la stazione dell'altra persona. */
@Composable
private fun AggiungiAltra(onClick: () -> Unit) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icone.Piu, contentDescription = null, tint = p.primario, modifier = Modifier.size(20.dp))
        Text(Testi.t(Chiave.META_AGGIUNGI), style = stile(14, FontWeight.Medium, p.primario))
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
        val viste = if (tutte) g.mete else SchedaGite.visibili(g)
        for (m in viste) RigaGita(m) { onMeta(m) }
        val altre = g.mete.size - viste.size
        if (altre > 0) Row(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { tutte = true }.padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text(Testi.t(Chiave.GITA_ALTRE, altre.toString()), style = stile(14, FontWeight.Medium, p.primario)) }
    }
}

/** Una meta: quanto ci si mette e il primo treno, e dopo la linea tratteggiata l'ultimo per tornare. */
@Composable
private fun RigaGita(m: RigaMeta, onClick: () -> Unit) = RigaDivisa(m.nome, m.sotto, m.ritorno, m.arrivo, m.voce, onClick)

@Composable
private fun RigaDivisa(nome: String, sotto: String, numero: String, nota: String, voce: String, onClick: () -> Unit) {
    val p = colori
    val linea = p.divisore
    val scala = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).height(IntrinsicSize.Min)
            .drawBehind { drawLine(linea, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1.dp.toPx()) }
            .clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = voce },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nome, style = stile(16, FontWeight.Medium, p.testo), maxLines = righe(1), overflow = TextOverflow.Ellipsis)
            Text(sotto, style = stile(13, colore = p.testo2, cifreUguali = true))
        }
        DivisoreTratteggiato(9.dp)
        Column(
            Modifier.width(92.dp * scala).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) {
            Text(numero, style = stile(20, FontWeight.Bold, p.testo, cifreUguali = true), maxLines = 1)
            Text(nota, style = stile(12, colore = p.testo2, cifreUguali = true), maxLines = 1)
        }
    }
}

/** La pagina collegata all'orario sul telefono: [da] si sceglie con la ricerca delle stazioni, il resto con le pillole. */
@Composable
fun SchermataGite(
    app: MioTrenoApp, da: Stazione?, onDa: () -> Unit, onApri: (ApriGita) -> Unit, onIndietro: () -> Unit,
    /** «A metà strada»: la stazione dell'altra persona. */
    altra: Stazione? = null, onAltra: () -> Unit = {}, onTogliAltra: () -> Unit = {},
    /** «Stesso treno»: dove si va, e il viaggio da aprire. */
    dove: Stazione? = null, onDove: () -> Unit = {}, onViaggio: (Soluzione) -> Unit = {},
) {
    val giorni = SchedaGite.giorni(adessoMs())
    var giorno by rememberSaveable { mutableIntStateOf(SchedaGite.giornoProposto(adessoMs())) }
    var durata by rememberSaveable { mutableIntStateOf(SchedaGite.DURATA) }
    var entro by rememberSaveable { mutableIntStateOf(SchedaGite.ENTRO) }
    val scelto = giorno.coerceIn(giorni.first().valore, giorni.last().valore)
    // In due si guarda più lontano: 90 minuti da Roma e da Milano non si toccano.
    // Solo quando la si aggiunge: tornando da una meta resta la durata scelta.
    var eraInDue by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(altra != null) {
        if (altra != null && !eraInDue && durata < SchedaGite.DURATA_INSIEME) durata = SchedaGite.DURATA_INSIEME
        eraInDue = altra != null
    }
    var modo by rememberSaveable { mutableIntStateOf(SchedaGite.META_STRADA) }
    val stesso = altra != null && modo == SchedaGite.STESSO_TRENO
    var pagina by remember(da, altra) { mutableStateOf<PaginaGite?>(null) }
    var insieme by remember(da, altra, dove, scelto) { mutableStateOf<PaginaInsieme?>(null) }
    LaunchedEffect(da, altra, dove, scelto, stesso) {
        if (da == null || altra == null || !stesso) return@LaunchedEffect
        do {
            val nuova = SchedaGite.stessoTreno(da, altra, dove, scelto, app.dati.preferenzeViaggio, adessoMs())
            insieme = nuova
            if (nuova.riprova) delay(2_000)
        } while (nuova.riprova)
    }
    LaunchedEffect(da, altra, scelto, durata, entro, stesso) {
        if (da == null || stesso) return@LaunchedEffect
        do {
            val nuova = SchedaGite.pagina(da, altra, scelto, durata, entro, app.dati.preferenzeViaggio, adessoMs())
            pagina = nuova
            if (nuova.riprova) delay(2_000)
        } while (nuova.riprova)
    }
    ContenutoGite(
        ScelteGita(da?.nomeBello, giorni, scelto, durata, entro, altra?.nomeBello, modo, dove?.nomeBello), pagina,
        AzioniGita(
            onIndietro = onIndietro, onDa = onDa, onGiorno = { giorno = it }, onDurata = { durata = it }, onEntro = { entro = it },
            onMeta = { m -> if (da != null) onApri(SchedaGite.apri(da, scelto, m.meta)) }, onAltra = onAltra, onTogliAltra = onTogliAltra,
            onModo = { modo = it }, onDove = onDove, onInsieme = { onViaggio(it.treno.mio) },
        ),
        insieme,
    )
}
