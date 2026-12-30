package it.miotreno.app.ui

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.segui.ServizioSegui
import it.miotreno.core.puntualita.BinarioSolito
import it.miotreno.core.agenda.Agenda
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.schermate.ConsiglioPosto
import it.miotreno.core.schermate.ConsiglioUscita
import it.miotreno.core.schermate.DettaglioCorsa
import it.miotreno.core.schermate.FinestrinoPronto
import it.miotreno.core.schermate.SchedaFinestrino
import it.miotreno.core.schermate.datiDettaglio
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import kotlinx.coroutines.delay

class AzioniDettaglio(
    val onIndietro: () -> Unit = {},
    val onCalendario: () -> Unit = {},
    val onComeArrivo: () -> Unit = {},
    val onSegui: () -> Unit = {},
    val onSalva: () -> Unit = {},
    val onCondividi: () -> Unit = {},
    val onFinestrino: () -> Unit = {},
)

/** Il dettaglio di una corsa come nella tavola M3-Dettaglio. */
/** Le icone dei servizi che nella tavola ce l'hanno. */
val Servizio.icona: ImageVector?
    get() = when (this) {
        Servizio.WIFI -> Icone.Wifi
        Servizio.BAR -> Icone.Tazza
        Servizio.SEDIA -> Icone.Sedia
        else -> null
    }

@Composable
fun ContenutoDettaglio(
    d: DatiDettaglio, scheda: Int, onScheda: (Int) -> Unit, azioni: AzioniDettaglio, futuro: Boolean = false,
    /** «Siediti a destra», se si sa dove passa il treno, e dove salire per l'uscita. */
    posto: ConsiglioPosto? = null, uscita: ConsiglioUscita? = null,
) {
    val ritardoOra = d.ritardo
    val sottoRitardoOra = d.sottoRitardo
    val affidabilitaOra = d.affidabilita
    val co2Ora = d.co2
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), azioni.onIndietro)
            Text(
                Testi.t(Chiave.DETTAGLIO_CORSA),
                style = stile(18, FontWeight.Medium, p.testo),
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            PulsanteIcona(Icone.Calendario, Testi.t(Chiave.AGGIUNGI_CALENDARIO), azioni.onCalendario)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val (testo, sfondo, colore) = when {
                    d.soppresso -> Triple(Testi.t(Chiave.SOPPRESSO), p.erroreSfondo, p.errore)
                    ritardoOra == null -> Triple(Testi.t(Chiave.RITARDO_SCONOSCIUTO), p.chip, p.testo2)
                    ritardoOra <= 0 -> Triple(TestoRitardo.inMinuti(ritardoOra), p.tonale, p.suTonale)
                    ritardoOra >= 10 -> Triple(Testi.t(Chiave.RITARDO_MIN_PILL, ritardoOra.toString()), p.erroreSfondo, p.errore)
                    else -> Triple(Testi.t(Chiave.RITARDO_MIN_PILL, ritardoOra.toString()), p.avvisoSfondo, p.avviso)
                }
                Box(Modifier.heightIn(min = 28.dp).background(sfondo, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(testo, style = stile(14, FontWeight.Bold, colore), maxLines = 1)
                }
                if (sottoRitardoOra != null) Text(sottoRitardoOra, style = stile(13, colore = p.testo2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(d.treno, style = stile(24, FontWeight.Bold, p.testo))
                TestoTratta(d.tratta, stile(15, colore = p.testo2))
            }
            Segmentato(
                listOf(Testi.t(Chiave.TAB_PANORAMICA), Testi.t(Chiave.TAB_FERMATE), Testi.t(Chiave.TAB_SERVIZI)),
                scelta = scheda,
                descrizione = Testi.t(Chiave.INFO_CORSA),
                onScegli = onScheda,
            )
            if (scheda != 2) {
                Column(Modifier.padding(top = 6.dp)) {
                    val tappe = if (scheda == 1) d.fermate else d.panoramica
                    tappe.forEachIndexed { i, t -> RigaTappa(t, ultima = i == tappe.lastIndex) }
                }
            }
            if (scheda == 0) {
                Row(
                    Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Dato(Testi.t(Chiave.DURATA_PAROLA), Modifier.weight(1f)) { Text(d.durata, style = stile(16, FontWeight.Medium, p.testo)) }
                    Dato(Testi.t(Chiave.BINARIO_PAROLA), Modifier.weight(1f)) { Text(d.binario ?: "–", style = stile(16, FontWeight.Medium, p.testo)) }
                    Dato(Testi.t(Chiave.TAB_SERVIZI), Modifier.weight(1f)) {
                        val icone = d.servizi.mapNotNull { it.icona }
                        if (icone.isEmpty()) {
                            Text("–", style = stile(16, FontWeight.Medium, p.testo))
                        } else {
                            Row(
                                Modifier.clearAndSetSemantics { contentDescription = Testi.t(Chiave.SERVIZI_VOCE) },
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (icona in icone) Icon(icona, contentDescription = null, tint = p.linea, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (posto != null) SchedaPosto(posto, azioni.onFinestrino)
                if (uscita != null) SchedaUscita(uscita)
                val solitoOra = d.binarioSolito
                if (affidabilitaOra != null || co2Ora != null || solitoOra != null) {
                    Column(
                        Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (solitoOra != null) RigaInGrassetto(Testi.t(Chiave.BINARIO_PAROLA) + ":", solitoOra)
                        if (affidabilitaOra != null) RigaInGrassetto(Testi.t(Chiave.AFFIDABILITA_ETICHETTA), affidabilitaOra)
                        if (co2Ora != null) RigaInGrassetto(Testi.t(Chiave.CO2_ETICHETTA), co2Ora)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).scheda(p, 16.dp).clickable(role = Role.Button, onClick = azioni.onComeArrivo)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(32.dp).background(p.chip, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icone.Luogo, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.COME_ARRIVO, d.stazionePartenza), style = stile(15, FontWeight.Medium, p.testo))
                        Text(Testi.t(Chiave.COME_ARRIVO_SOTTO), style = stile(12, colore = p.testo2))
                    }
                    Icon(Icone.Esterno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                }
            }
            if (scheda == 2) {
                if (d.servizi.isEmpty()) {
                    Text(Testi.t(Chiave.SERVIZI_SCONOSCIUTI), style = stile(15, colore = p.testo2))
                } else {
                    ElencoUnito {
                        for (s in d.servizi) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).background(p.superficie).padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(Modifier.size(8.dp).background(p.linea, CircleShape))
                                Text(Testi.t(s.testo), style = stile(15, colore = p.testo))
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PulsantePieno(
                Testi.t(if (d.seguito) Chiave.SMETTI_DI_SEGUIRE else if (futuro) Chiave.AGENDA_METTI else Chiave.SEGUI_VIAGGIO),
                azioni.onSegui,
                icona = null,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PulsanteContorno(Testi.t(Chiave.SALVA_ORARIO), Icone.Segnalibro, azioni.onSalva, Modifier.weight(1f))
                PulsanteContorno(
                    Testi.t(Chiave.CONDIVIDI), Icone.Condividi, azioni.onCondividi, Modifier.weight(1f),
                    descrizione = Testi.t(Chiave.CONDIVIDI_DESCRIZIONE),
                )
            }
        }
    }
}

@Composable
private fun Dato(etichetta: String, modifier: Modifier, valore: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etichetta, style = stile(12, colore = colori.testo2))
        valore()
    }
}

@Composable
private fun RigaInGrassetto(etichetta: String, testo: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(etichetta) }
            append(" $testo")
        },
        style = stile(13, colore = colori.testo),
    )
}

/** Pulsante con contorno da 48 dp e testo verde (Salva orario, Condividi). */
@Composable
fun PulsanteContorno(testo: String, icona: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, descrizione: String? = null, altezza: Dp = 48.dp) {
    val p = colori
    Row(
        modifier.heightIn(min = altezza).clip(RoundedCornerShape(24.dp)).border(1.dp, p.bordo, RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (descrizione != null) Modifier.clearAndSetSemantics { contentDescription = descrizione; role = Role.Button } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icona != null) Icon(icona, contentDescription = null, tint = p.primario, modifier = Modifier.size(18.dp))
        Text(testo, style = stile(14, FontWeight.Medium, p.primario), maxLines = 1)
    }
}

@Composable
private fun RigaTappa(t: TappaDettaglio, ultima: Boolean) {
    val p = colori
    val linea = p.linea
    val pieno = if (t.estremo) p.linea else p.superficie
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(t.ora, style = stile(15, FontWeight.Bold, p.testo, cifreUguali = true), modifier = Modifier.widthIn(min = 44.dp), maxLines = 1, softWrap = false)
        Canvas(Modifier.width(16.dp).fillMaxHeight()) {
            val r = 8.dp.toPx()
            val bordo = 3.dp.toPx()
            if (!ultima) drawLine(linea, Offset(size.width / 2, r * 2), Offset(size.width / 2, size.height), strokeWidth = 3.dp.toPx())
            drawCircle(pieno, r - bordo / 2, Offset(size.width / 2, r))
            drawCircle(linea, r - bordo / 2, Offset(size.width / 2, r), style = androidx.compose.ui.graphics.drawscope.Stroke(bordo))
        }
        Column(Modifier.weight(1f).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.nome, style = stile(15, FontWeight.Medium, p.testo))
            if (t.nota.isNotEmpty()) Text(t.nota, style = stile(13, colore = if (t.avviso) p.avviso else p.testo2))
        }
    }
}

// --- Dai dati al dettaglio --------------------------------------------------------------------

/** Il dettaglio di una corsa collegato ai dati: andamento, statistiche, CO₂, Segui, calendario e condivisione. */
@Composable
fun SchermataDettaglio(app: MioTrenoApp, soluzione: Soluzione, onAnteprima: (TrenoSeguito) -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val tappa = soluzione.tratte.firstOrNull() ?: return
    var andamento by remember { mutableStateOf<Andamento?>(null) }
    // Si segue solo la corsa di quel giorno: quella di oggi non è il treno di domani mattina.
    var daSeguire by remember { mutableStateOf<Andamento?>(null) }
    var quando by remember { mutableStateOf(adessoMs()) }
    var affidabilita by remember { mutableStateOf<String?>(null) }
    var co2 by remember { mutableStateOf<String?>(null) }
    var solito by remember { mutableStateOf<BinarioSolito?>(null) }
    var scheda by rememberSaveable { mutableIntStateOf(0) }
    val stato by app.stato.collectAsStateWithLifecycle()
    val seguito = remember(stato) { app.dati.trenoSeguito(adessoMs()) }

    MentreSiVede(tappa.numero, tappa.partenzaMs) {
        while (true) {
            val d = DettaglioCorsa.scarica(app.viaggiaTreno, app.puntualita(), tappa)
            // Senza rete resta l'ultimo dato, con la sua ora.
            if (d.andamento != null || andamento == null) {
                andamento = d.andamento
                daSeguire = d.daSeguire
                quando = d.quandoMs
            }
            affidabilita = d.affidabilita ?: affidabilita
            co2 = d.co2 ?: co2
            solito = d.binarioSolito ?: solito
            if (Agenda.futuro(tappa.partenzaMs, adessoMs())) break
            delay(60_000)
        }
    }

    val a = andamento
    var finestrino by remember { mutableStateOf<FinestrinoPronto?>(null) }
    var alFinestrino by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tappa, a?.ritardo, a?.fermate?.size) { finestrino = SchedaFinestrino.perTappa(tappa, a) ?: finestrino }
    val vista = finestrino?.let { f -> remember(f) { SchedaFinestrino.pagina(f, tappa, app.dati) } }
    val custode = rememberSaveableStateHolder()
    if (alFinestrino && vista != null) {
        SopraFinestrino(vista) { alFinestrino = false }
        return
    }
    val futuro = Agenda.futuro(tappa.partenzaMs, adessoMs())
    val giusta = daSeguire
    val questo = seguito != null && giusta != null && seguito.numero == giusta.numero && seguito.dataPartenzaMs == giusta.dataPartenzaMs
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }
    richiesta?.let { r ->
        FoglioAvvisami(app, r, onChiudi = { richiesta = null }) { t ->
            richiesta = null
            onAnteprima(t)
        }
    }

    // Tornando da «Dal finestrino» la pagina è dove la si era lasciata.
    custode.SaveableStateProvider("pagina") {
        ContenutoDettaglio(
            d = datiDettaglio(tappa, a, quando, affidabilita, co2, questo && !futuro, solito),
            futuro = futuro,
            posto = vista?.posto,
            uscita = vista?.uscita,
            scheda = scheda,
            onScheda = { scheda = it },
            azioni = AzioniDettaglio(
                onIndietro = onIndietro,
                onFinestrino = { alFinestrino = true },
                onCalendario = {
                    val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, tappa.partenzaMs)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, tappa.arrivoMs)
                        .putExtra(CalendarContract.Events.TITLE, DettaglioCorsa.titoloEvento(tappa))
                        .putExtra(CalendarContract.Events.EVENT_LOCATION, NomiStazioni.bello(tappa.origine))
                    runCatching { contesto.startActivity(intent) }
                },
                onComeArrivo = {
                    apriMappe(contesto, NomiStazioni.bello(tappa.origine) + " stazione", Percorso.ARRIVA_A)
                },
                onSegui = {
                    when {
                        // Un treno di un altro giorno non si segue ancora: va nei viaggi in programma.
                        futuro -> {
                            val fatto = Agenda.aggiungi(app.dati, soluzione, adessoMs())
                            Toast.makeText(contesto, Testi.t(if (fatto) Chiave.AGENDA_AGGIUNTO else Chiave.TRENO_NON_TROVATO), Toast.LENGTH_SHORT).show()
                        }
                        questo -> {
                            app.dati.smettiDiSeguire()
                            ServizioSegui.ferma(contesto)
                        }
                        giusta == null -> {
                            // La notte ViaggiaTreno non ha ancora i treni della mattina: intanto va nei viaggi in programma.
                            val fatto = tappa.partenzaMs > adessoMs() && Agenda.aggiungi(app.dati, soluzione, adessoMs())
                            Toast.makeText(contesto, Testi.t(if (fatto) Chiave.SEGUI_NON_ANCORA else Chiave.TRENO_NON_TROVATO), Toast.LENGTH_LONG).show()
                        }
                        else -> {
                            richiesta = RichiestaSegui.perTappa(tappa, giusta)
                        }
                    }
                },
                onSalva = {
                    if (a != null) {
                        app.orari.salvaCorsa(a, adessoMs())
                        Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(contesto, Testi.t(Chiave.TRENO_NON_TROVATO), Toast.LENGTH_SHORT).show()
                    }
                },
                onCondividi = {
                    val testo = DettaglioCorsa.testoCondivisione(tappa, a)
                    val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, testo)
                    runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
                },
            ),
        )
    }
}
