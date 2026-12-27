package it.miotreno.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.app
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.citta.FermataSalvata
import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.Punto
import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.PaginaFermata
import it.miotreno.core.schermate.PaginaFermate
import it.miotreno.core.schermate.RigaPassaggio
import it.miotreno.core.schermate.SchedaFermate
import it.miotreno.core.schermate.SezioneFermata
import it.miotreno.core.schermate.TonoPassaggio
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** «Treni | Bus e metro», in cima a Partenze quando «Indirizzi e mezzi pubblici» è accesa. */
@Composable
fun SceltaPartenze(bus: Boolean, onScegli: (Boolean) -> Unit) {
    Segmentato(listOf(Testi.t(Chiave.SCIOPERO_TRENI), Testi.t(Chiave.SEG_BUS_METRO)), if (bus) 1 else 0, Testi.t(Chiave.SEG_MOSTRA), { onScegli(it == 1) })
}

class AzioniFermate(
    val onTreni: () -> Unit = {},
    val onAvvisi: () -> Unit = {},
    val onCerca: () -> Unit = {},
    val onFermata: (FermataSalvata) -> Unit = {},
    /** Lasciare il luogo cercato e tornare alle fermate vicine. */
    val onVicinoATe: () -> Unit = {},
    val onPosizione: () -> Unit = {},
    val onRiprova: () -> Unit = {},
)

/** «Bus e metro» in Partenze: le fermate vicine con i prossimi mezzi. */
@Composable
fun ContenutoFermate(
    pagina: PaginaFermate?,
    /** Si guarda intorno a un luogo cercato, non a dove si è. */
    altrove: Boolean,
    senzaPosizione: Boolean,
    scioperi: Int,
    azioni: AzioniFermate,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataMarchio(scioperi > 0, azioni.onAvvisi, scioperi) { PulsanteIcona(Icone.Cerca, Testi.t(Chiave.CERCA_FERMATA), azioni.onCerca, tinta = p.testo2) }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TitoloGrande(Testi.t(Chiave.LE_TUE_PARTENZE))
            SceltaPartenze(true) { if (!it) azioni.onTreni() }
            if (senzaPosizione) RiquadroPermesso(Testi.t(Chiave.FERMATE_POSIZIONE), azioni.onPosizione)
            if (pagina == null) {
                if (!senzaPosizione) Attesa()
                return@Column
            }
            if (!senzaPosizione || altrove) Row(verticalAlignment = Alignment.CenterVertically) {
                PillolaTempoReale(pagina.titolo, Modifier.weight(1f))
                if (altrove) PulsanteIcona(Icone.Chiudi, Testi.t(Chiave.FERMATE_VICINE), azioni.onVicinoATe, tinta = p.testo2)
            }
            for (s in pagina.sezioni) SezioneFermataVista(s) { azioni.onFermata(s.fermata) }
            pagina.messaggio?.let { Messaggio(it, if (pagina.riprova) Testi.t(Chiave.RIPROVA) else null, azioni.onRiprova) }
            pagina.nota?.let { Text(it, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp)) }
        }
    }
}

@Composable
private fun SezioneFermataVista(s: SezioneFermata, onApri: () -> Unit) {
    val p = colori
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onApri).semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.nome, style = stile(17, FontWeight.Medium, p.testo), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (s.preferita) Icon(Icone.StellaPieno, contentDescription = Testi.t(Chiave.SCHEDA_PREFERITI), tint = p.primario, modifier = Modifier.size(15.dp))
                }
                Text(s.sotto, style = stile(13, colore = p.testo2))
            }
            Icon(Icone.Avanti, contentDescription = null, tint = p.primario, modifier = Modifier.size(20.dp))
        }
        // Anche toccando un mezzo si apre la fermata: per chi ascolta basta il titolo.
        for (r in s.righe) RigaMezzo(r, r.poi, sopra = true, onClick = onApri)
        if (s.righe.isEmpty()) Text(Testi.t(Chiave.FERMATE_NESSUN_PASSAGGIO), style = stile(13, colore = p.testo2), modifier = Modifier.padding(vertical = 6.dp))
    }
}

/** Un mezzo: la targhetta, dove va e fra quanto passa, dopo la linea tratteggiata come i ritardi dei treni. */
@Composable
private fun RigaMezzo(r: RigaPassaggio, sotto: String?, sopra: Boolean, onClick: (() -> Unit)? = null) {
    val p = colori
    val linea = p.divisore
    val scala = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).height(IntrinsicSize.Min)
            .drawBehind { (if (sopra) 0.5f else size.height - 0.5f).let { y -> drawLine(linea, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx()) } }
            .then(if (onClick != null) Modifier.pointerInput(onClick) { detectTapGestures { onClick() } } else Modifier)
            .clearAndSetSemantics { contentDescription = r.voce },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Targhetta(r)
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(r.verso, style = stile(15, FontWeight.Medium, p.testo), maxLines = righe(1), overflow = TextOverflow.Ellipsis)
            if (sotto != null) Text(sotto, style = stile(13, colore = p.testo2, cifreUguali = true).copy(textDecoration = if (r.soppresso) TextDecoration.LineThrough else null), maxLines = 1)
        }
        DivisoreTratteggiato(9.dp)
        Column(
            Modifier.width(82.dp * scala).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) {
            if (r.soppresso) Text(r.stato.uppercase(), style = stile(11, FontWeight.Bold, p.errore), maxLines = 1)
            else {
                Text(r.fra, style = stile(20, FontWeight.Bold, p.testo, cifreUguali = true), maxLines = 1)
                StatoMezzo(r.stato, r.tono)
            }
        }
    }
}

/** «● In orario», «● +3′» quando il mezzo dice dov'è; «orario» quando no. */
@Composable
internal fun StatoMezzo(testo: String, tono: TonoPassaggio, dimensione: Int = 12) {
    val p = colori
    val colore = when (tono) {
        TonoPassaggio.VIVO -> p.primario
        TonoPassaggio.RITARDO -> p.avviso
        TonoPassaggio.ORARIO -> p.testo2
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (tono != TonoPassaggio.ORARIO) Box(Modifier.size(8.dp).background(colore, CircleShape))
        Text(testo, style = stile(dimensione, if (tono == TonoPassaggio.ORARIO) FontWeight.Normal else FontWeight.Medium, colore), maxLines = 1)
    }
}

@Composable
private fun Targhetta(r: RigaPassaggio) {
    val p = colori
    val colore = r.colore?.let { Color(0xFF000000 or it.toLong()) }
    val sfondo = colore ?: if (r.modo == ModoUrbano.BUS) p.tonale else p.primario
    val sopra = if (colore != null) (if (colore.luminance() > 0.45f) Color.Black else Color.White) else if (r.modo == ModoUrbano.BUS) p.suTonale else p.suPrimario
    Box(Modifier.widthIn(min = 48.dp).heightIn(min = 32.dp).background(sfondo, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        if (r.targa.isEmpty()) Icon(iconaMezzo(r.modo), contentDescription = null, tint = sopra, modifier = Modifier.size(18.dp))
        else Text(r.targa, style = stile(if (r.targa.length > 5) 13 else 16, FontWeight.Bold, sopra), maxLines = 1)
    }
}

internal fun iconaMezzo(modo: ModoUrbano): ImageVector = when (modo) {
    ModoUrbano.BUS -> Icone.Bus
    ModoUrbano.BATTELLO -> Icone.Battello
    else -> Icone.Treno
}

class AzioniFermata(
    val onIndietro: () -> Unit = {},
    val onPreferita: () -> Unit = {},
    val onLinea: (String?) -> Unit = {},
    val onParti: () -> Unit = {},
    val onMappe: () -> Unit = {},
    val onRiprova: () -> Unit = {},
)

/** Una fermata: tutti i mezzi delle prossime ore, con il filtro per linea. */
@Composable
fun ContenutoFermata(nome: String, pagina: PaginaFermata?, linea: String?, preferita: Boolean, azioni: AzioniFermata) {
    val p = colori
    var tutte by rememberSaveable(nome, linea) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(nome, azioni.onIndietro) {
            PulsanteIcona(
                if (preferita) Icone.StellaPieno else Icone.Stella, Testi.t(if (preferita) Chiave.TOGLI_PREFERITI else Chiave.AGGIUNGI_PREFERITI), azioni.onPreferita, tinta = p.primario,
            )
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (pagina == null) {
                Attesa()
                return@Column
            }
            if (pagina.sotto.isNotEmpty()) PillolaTempoReale(pagina.sotto, Modifier.fillMaxWidth())
            if (pagina.linee.isNotEmpty()) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = Testi.t(Chiave.LINEE) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChipScelta(Testi.t(Chiave.TUTTE_LINEE), linea == null) { azioni.onLinea(null) }
                for (l in pagina.linee) ChipScelta(l, linea == l) { azioni.onLinea(l) }
            }
            Column(Modifier.fillMaxWidth().semantics { contentDescription = Testi.t(Chiave.PROSSIMI_PASSAGGI) }) {
                for (r in SchedaFermate.visibili(pagina, linea, tutte)) RigaMezzo(r, r.ora, sopra = false)
                val altre = SchedaFermate.altre(pagina, linea, tutte)
                if (altre > 0) Row(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { tutte = true }.padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(Testi.t(Chiave.GITA_ALTRE, altre.toString()), style = stile(14, FontWeight.Medium, p.primario)) }
            }
            pagina.messaggio?.let { Messaggio(it, if (pagina.riprova) Testi.t(Chiave.RIPROVA) else null, azioni.onRiprova) }
            pagina.nota?.let { Text(it, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PulsantePieno(Testi.t(Chiave.PARTI_DA_QUI), azioni.onParti, Modifier.weight(1f))
                PulsanteContorno(Testi.t(Chiave.APRI_IN_MAPPE), null, azioni.onMappe, Modifier.weight(1f))
            }
        }
    }
}

/** «Bus e metro» collegata ai dati: dove sei (o il [luogo] cercato), le fermate preferite e i ritardi veri, ogni mezzo minuto. */
@Composable
fun SchermataFermate(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    luogo: Stazione?,
    onTreni: () -> Unit,
    onAvvisi: () -> Unit,
    onCerca: () -> Unit,
    onFermata: (FermataSalvata) -> Unit,
    onVicinoATe: () -> Unit,
) {
    val contesto = LocalContext.current
    val preferite = remember(stato) { app.dati.fermatePreferiteDa(stato) }
    var pagina by remember { mutableStateOf<PaginaFermate?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    val permesso = alRitorno { PosizioneTelefono.permesso(contesto) }
    val chiedi = rememberPermesso(*PERMESSI_POSIZIONE) { giro++ }
    MentreSiVede(luogo, preferite, permesso, giro) {
        while (true) {
            val punto = if (luogo != null) SchedaFermate.punto(luogo) else PosizioneTelefono.attuale(contesto)?.let { Punto(it.lat, it.lon) }
            if (punto == null && luogo == null && permesso && pagina == null) Toast.makeText(contesto, Testi.t(Chiave.STIMA_NO_POSIZIONE), Toast.LENGTH_SHORT).show()
            pagina = provaFermate { SchedaFermate.vicine(punto, luogo?.let { nomeLuogo(it) }, preferite, adessoMs()) } ?: pagina
            delay(OGNI_MS)
        }
    }
    ContenutoFermate(
        pagina, altrove = luogo != null, senzaPosizione = luogo == null && !permesso, scioperi = scioperiInArrivo(app),
        azioni = AzioniFermate(
            onTreni = onTreni, onAvvisi = onAvvisi, onCerca = onCerca, onFermata = onFermata, onVicinoATe = onVicinoATe, onPosizione = chiedi,
            onRiprova = { SchedaFermate.riprova(); giro++ },
        ),
    )
}

/** Un indirizzo senza la città, che non serve: «Via Ostiense 100». */
private fun nomeLuogo(s: Stazione): String = if (Luogo.vale(s.codice)) s.nome.substringBefore(',') else s.nomeBello

/** La pagina di una fermata, aggiornata ogni mezzo minuto. */
@Composable
fun SchermataFermata(app: MioTrenoApp, stato: StatoSincronizzato, fermata: FermataSalvata, onIndietro: () -> Unit, onParti: (Stazione) -> Unit) {
    val contesto = LocalContext.current
    var pagina by remember(fermata) { mutableStateOf<PaginaFermata?>(null) }
    var linea by rememberSaveable(fermata.chiave) { mutableStateOf<String?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    val preferita = remember(stato, fermata) { app.dati.fermataPreferita(fermata) }
    MentreSiVede(fermata, giro) {
        while (true) {
            val punto = PosizioneTelefono.attuale(contesto)?.let { Punto(it.lat, it.lon) }
            pagina = provaFermate { SchedaFermate.fermata(fermata, punto, adessoMs()) } ?: pagina
            delay(OGNI_MS)
        }
    }
    ContenutoFermata(
        fermata.nome, pagina, linea?.takeIf { l -> pagina?.linee?.contains(l) != false }, preferita,
        AzioniFermata(
            onIndietro = onIndietro,
            onPreferita = { app.dati.commutaFermata(fermata) },
            onLinea = { linea = it },
            onParti = { onParti(Luogo.stazione(fermata.nome, fermata.latitudine, fermata.longitudine)) },
            onMappe = { apriPunto(contesto, fermata) },
            onRiprova = { SchedaFermate.riprova(); giro++ },
        ),
    )
}

/** La fermata nelle mappe. */
private fun apriPunto(contesto: Context, f: FermataSalvata) {
    val dove = "${f.latitudine},${f.longitudine}"
    val google = contesto.app.locali.googleMaps
    val uri = Uri.parse(if (google) "https://www.google.com/maps/search/?api=1&query=$dove" else "geo:0,0?q=$dove(${Uri.encode(f.nome)})")
    val intento = Intent(Intent.ACTION_VIEW, uri)
    runCatching { contesto.startActivity(if (google) intento else Intent.createChooser(intento, null)) }
}

private suspend fun <T> provaFermate(blocco: suspend () -> T): T? = try {
    blocco()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

private const val OGNI_MS = 30_000L
