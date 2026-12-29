package it.miotreno.app.ui

import it.miotreno.core.schermate.EtichettaEntro
import it.miotreno.core.schermate.Comodita
import it.miotreno.core.schermate.ArrivoEntro
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.citta.Luogo
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.risultati.FiltroSoluzioni
import it.miotreno.core.schermate.PassandoPer
import it.miotreno.core.schermate.RicercaSoluzioni
import it.miotreno.core.schermate.SchedaPianifica
import it.miotreno.core.schermate.SceltaSoluzioni
import it.miotreno.core.schermate.chiaveSoluzione
import it.miotreno.core.schermate.schedaDa
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

class AzioniRisultati(
    val onIndietro: () -> Unit = {},
    val onSalvaOrari: () -> Unit = {},
    val onInverti: () -> Unit = {},
    val onAggiorna: () -> Unit = {},
    val onFiltro: (FiltroSoluzioni) -> Unit = {},
    val onDettagli: (String) -> Unit = {},
    val onPreferita: (String) -> Unit = {},
    val onAltre: () -> Unit = {},
    val onRiprova: () -> Unit = {},
    /** Andata e ritorno: true = guarda il ritorno. */
    val onVerso: (Boolean) -> Unit = {},
    /** La stella: salva la tratta, o la toglie. */
    val onTratta: () -> Unit = {},
    val onMostraTutti: () -> Unit = {},
)

private const val TITOLO_LUNGO = 22

/** I risultati come nella tavola M3-Risultati. */
@Composable
fun ContenutoRisultati(
    titolo: String,
    sottotitolo: String,
    aggiornato: String?,
    filtro: FiltroSoluzioni,
    schede: List<SchedaRisultato>,
    caricamento: Boolean,
    errore: Boolean,
    avviso: String?,
    nota: String?,
    azioni: AzioniRisultati,
    /** Con «Andata e ritorno», quale dei due si guarda (true = ritorno); null = solo andata. */
    ritorno: Boolean? = null,
    /** La tratta è fra quelle salvate; null se non si può salvare (un indirizzo). */
    trattaSalvata: Boolean? = false,
    /** «5 treni nascosti: l'abbonamento non vale…», con «Mostra tutti». */
    nascosti: String? = null,
    /** Quante soluzioni sono arrivate, anche se il filtro non le mostra, e se ce ne sono altre da chiedere. */
    arrivate: Int = schede.size,
    ancora: Boolean = false,
    /** I ritardi sono arrivati insieme agli orari. */
    vivo: Boolean = true,
    /** Che cosa dire se non c'è niente: con «Arrivo entro», che nessun treno arriva in tempo. */
    nessuna: String = Testi.t(Chiave.NESSUNA_SOLUZIONE),
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), azioni.onIndietro)
            Column(Modifier.weight(1f)) {
                // Due indirizzi non stanno su una riga sola.
                if (titolo.length <= TITOLO_LUNGO) TestoTratta(titolo, stile(20, FontWeight.Medium, p.testo))
                else TestoTratta(titolo, stile(15, FontWeight.Medium, p.testo), righe = 2)
                Text(sottotitolo, style = stile(13, colore = p.testo2), maxLines = 2)
            }
            if (trattaSalvata != null) {
                PulsanteIcona(if (trattaSalvata) Icone.StellaPieno else Icone.Stella, Testi.t(if (trattaSalvata) Chiave.TOGLI_TRATTA else Chiave.SALVA_TRATTA), azioni.onTratta)
            }
            PulsanteIcona(Icone.Segnalibro, Testi.t(Chiave.SALVA_ORARI_SENZA_RETE), azioni.onSalvaOrari)
            PulsanteIcona(Icone.Inverti, Testi.t(Chiave.INVERTI_DIREZIONE), azioni.onInverti)
        }
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ritorno != null) {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    Segmentato(
                        voci = listOf(Testi.t(Chiave.ANDATA), Testi.t(Chiave.RITORNO)), scelta = if (ritorno) 1 else 0,
                        descrizione = Testi.t(Chiave.ANDATA_RITORNO), onScegli = { azioni.onVerso(it == 1) },
                    )
                }
            }
            Row(
                Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (aggiornato != null) PillolaTempoReale(aggiornato, Modifier.weight(1f), vivo) else Box(Modifier.weight(1f))
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = azioni.onAggiorna)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icone.Aggiorna, contentDescription = null, tint = p.primario, modifier = Modifier.size(18.dp))
                    Text(Testi.t(Chiave.AGGIORNA), style = stile(14, FontWeight.Medium, p.primario))
                }
            }
            Row(
                // Come nella tavola i filtri scorrono fino al bordo dello schermo.
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .semantics { contentDescription = Testi.t(Chiave.FILTRA_SOLUZIONI) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((f, chiave) in SceltaSoluzioni.FILTRI) ChipScelta(Testi.t(chiave), f == filtro) { azioni.onFiltro(f) }
            }
            when {
                schede.isNotEmpty() -> LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (avviso != null) {
                        item {
                            Text(
                                avviso,
                                style = stile(14, colore = p.avviso),
                                modifier = Modifier.fillMaxWidth().background(p.avvisoSfondo, RoundedCornerShape(12.dp)).padding(12.dp),
                            )
                        }
                    }
                    if (nascosti != null) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().background(p.tonale, RoundedCornerShape(12.dp)).padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(nascosti, style = stile(13, colore = p.suTonale), modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                                LinkFreccia(Testi.t(Chiave.MOSTRA_TUTTI), azioni.onMostraTutti)
                            }
                        }
                    }
                    items(schede, key = { it.chiave }) { s ->
                        // Un viaggio solo con metro e bus non ha treni da mettere fra i preferiti.
                        SchedaSoluzioneTavola(s, { azioni.onDettagli(s.chiave) }, if (s.tratti.isEmpty()) null else ({ azioni.onPreferita(s.chiave) }))
                    }
                    item {
                        LaunchedEffect(schede.size, arrivate) { azioni.onAltre() }
                        if (nota != null) Text(nota, style = stile(12, colore = p.testo2), modifier = Modifier.padding(top = 4.dp))
                    }
                }
                caricamento -> Attesa()
                // Il filtro non mostra niente, ma i treni dopo possono andare bene: si continua a cercare.
                ancora && !errore -> {
                    LaunchedEffect(arrivate) { azioni.onAltre() }
                    Attesa()
                }
                errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA), azioni.onRiprova)
                else -> Messaggio(nessuna)
            }
        }
    }
}

@Composable
internal fun SchedaSoluzioneTavola(s: SchedaRisultato, onDettagli: () -> Unit, onPreferita: (() -> Unit)?) {
    val p = colori
    val urbano = s.urbano
    val descrizione = listOfNotNull(s.entro?.let { it.titolo + ", " + it.testo }, urbano?.brevePrima).plus(s.tratti.map { t ->
        listOfNotNull(
            t.cambio?.let { listOfNotNull(it.titolo, it.sotto, it.storico).joinToString(", ") },
            t.treno, Testi.t(Chiave.ALLE_ORE, t.parte), t.da, t.binarioDa?.let { Testi.t(Chiave.BINARIO, it) },
            t.a, Testi.t(Chiave.ALLE_ORE, t.arriva), ritardoAParole(t.ritardo, t.storico, t.soppresso),
        ).joinToString(", ")
    }).plus(listOfNotNull(urbano?.breveDopo)).joinToString(". ") + ". " + listOfNotNull(s.durata, s.cambi, s.prezzo).joinToString(", ")
    Column(Modifier.fillMaxWidth().scheda(p, 20.dp)) {
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onDettagli)
                .clearAndSetSemantics {
                    contentDescription = descrizione
                    role = Role.Button
                },
        ) {
            s.entro?.let { FasciaEntro(it) }
            if (s.tratti.isEmpty()) RigheStrada(urbano?.prima.orEmpty(), onMappe = null) else urbano?.brevePrima?.let { FasciaStrada(it) }
            for (t in s.tratti) {
                t.cambio?.let { FasciaCambioVista(it) }
                RigaTrattoScheda(t)
            }
            urbano?.breveDopo?.let { FasciaStrada(it) }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).background(p.divisore).padding(top = 1.dp).background(p.superficie)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val coloreCambi = when (s.statoCambi) {
                StatoCoincidenza.RISCHIO -> p.avviso
                StatoCoincidenza.PERSA -> p.errore
                StatoCoincidenza.REGGE -> p.suTonale
                else -> p.testo2
            }
            val forte = s.statoCambi == StatoCoincidenza.RISCHIO || s.statoCambi == StatoCoincidenza.PERSA
            Text(
                buildAnnotatedString {
                    append(s.durata + " · ")
                    withStyle(SpanStyle(color = coloreCambi, fontWeight = if (forte) FontWeight.Bold else FontWeight.Normal)) { append(s.cambi) }
                    if (s.prezzo != null) append(" · " + s.prezzo)
                },
                style = stile(13, colore = p.testo2),
                maxLines = righe(1),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val parte = s.tratti.firstOrNull()?.parte ?: urbano?.prima?.firstOrNull()?.parte ?: ""
            if (onPreferita != null) {
                PulsanteIcona(
                    if (s.preferita) Icone.CuorePieno else Icone.Cuore,
                    Testi.t(Chiave.AGGIUNGI_SOLUZIONE_PREFERITI, parte),
                    onPreferita,
                    tinta = p.primario,
                    dimensioneIcona = 20.dp,
                )
            }
            LinkFreccia(Testi.t(Chiave.DETTAGLI), onDettagli, descrizione = Testi.t(Chiave.DETTAGLI_SOLUZIONE, parte))
        }
    }
}

/** «L'ultimo comodo · arrivi 12 min prima», sopra la scheda. */
@Composable
private fun FasciaEntro(e: EtichettaEntro) {
    val p = colori
    val (sfondo, testo) = when (e.comodita) {
        Comodita.ULTIMO -> p.tonale to p.suTonale
        Comodita.PRIMA -> p.neutroSfondo to p.testo2
        Comodita.AL_LIMITE -> p.avvisoSfondo to p.avviso
    }
    Row(
        Modifier.fillMaxWidth().background(sfondo).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(if (e.comodita == Comodita.AL_LIMITE) Icone.Allarme else Icone.Orologio, contentDescription = null, tint = testo, modifier = Modifier.size(18.dp))
        Column {
            Text(e.titolo, style = stile(13, FontWeight.Bold, testo))
            Text(e.testo.replaceFirstChar { it.uppercase() }, style = stile(12, colore = testo))
        }
    }
}

/** Un treno di una soluzione: nome, partenza e arrivo con i binari, colonna del ritardo. */
@Composable
internal fun RigaTrattoScheda(t: TrattoScheda, conLinea: Boolean = true) {
    val binarioDaOra = t.binarioDa
    val binarioAOra = t.binarioA
    val ritardoOra = t.ritardo
    val p = colori
    // Nella colonna stretta ci sta «parte alle 17:45»; quello che è più lungo va sotto, per intero.
    val notaLunga = t.nota?.takeIf { t.inCitta || it.length > NOTA_BREVE }
    val notaBreve = t.nota.takeIf { notaLunga == null }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(
            Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = if (conLinea) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t.treno, style = stile(14, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.bici) Icon(Icone.Bici, contentDescription = null, tint = p.linea, modifier = Modifier.size(18.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (conLinea) LineaFermate(Modifier.width(10.dp).height(44.dp).padding(vertical = 6.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (conLinea) 2.dp else 4.dp)) {
                    RigaOrario(t.parte, t.da) {
                        if (binarioDaOra != null) RiquadroBinarioPiccolo(binarioDaOra, t.statoBinarioDa, t.binarioDaPrima)
                    }
                    RigaOrario(t.arriva, t.a) {
                        if (binarioAOra != null) RiquadroBinarioPiccolo(binarioAOra, StatoBinario.PREVISTO)
                    }
                }
            }
        }
        if (!t.inCitta) DivisoreTratteggiato()
        when {
            t.inCitta -> Unit
            t.soppresso -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, dimensione = 12)
            ritardoOra == null -> ColonnaRitardo(Testi.t(Chiave.VOCE_RITARDO), "–", p.testo2, nota = notaBreve)
            else -> ColonnaRitardo(
                Testi.t(if (t.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
                numeroRitardo(ritardoOra),
                coloreRitardo(p, ritardoOra, t.storico),
                nota = notaBreve,
            )
        }
    }
    if (notaLunga != null) Text(notaLunga, style = stile(12, colore = p.testo2), modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
}

private const val NOTA_BREVE = 16

@Composable
private fun RigaOrario(ora: String, stazione: String, binario: @Composable () -> Unit) {
    val p = colori
    Row(Modifier.heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ora, style = stile(15, FontWeight.Bold, p.testo, cifreUguali = true))
        Text(stazione, style = stile(14, colore = p.testo), maxLines = righe(1), overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        binario()
    }
}

/** Pallino pieno, puntini, pallino vuoto: la partenza e l'arrivo di un treno. */
@Composable
private fun LineaFermate(modifier: Modifier) {
    val p = colori
    val linea = p.linea
    val puntini = p.bordo
    Canvas(modifier) {
        val r = 5.dp.toPx()
        val x = size.width / 2
        drawCircle(linea, r, Offset(x, r))
        drawLine(
            puntini, Offset(x, 2 * r + 2.dp.toPx()), Offset(x, size.height - 2 * r - 2.dp.toPx()),
            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 3.dp.toPx())),
        )
        drawCircle(linea, r - 1.dp.toPx(), Offset(x, size.height - r), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

@Composable
private fun FasciaCambioVista(c: FasciaCambio) {
    val storicoOra = c.storico
    val p = colori
    val (sfondo, bordo, testo) = when (c.stato) {
        StatoCoincidenza.REGGE -> Triple(p.reggeSfondo, p.reggeBordo, p.suTonale)
        StatoCoincidenza.RISCHIO -> Triple(p.avvisoSfondo, p.avvisoBordo, p.avviso)
        StatoCoincidenza.PERSA -> Triple(p.erroreSfondo, p.erroreBordo, p.erroreTesto)
        StatoCoincidenza.ORARIO -> Triple(p.neutroSfondo, p.divisore, p.testo2)
    }
    val icona = if (c.stato == StatoCoincidenza.RISCHIO || c.stato == StatoCoincidenza.PERSA) Icone.Allarme else Icone.Inverti
    val coloreIcona = if (c.stato == StatoCoincidenza.PERSA) p.errore else testo
    Column(Modifier.fillMaxWidth().background(bordo)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 1.dp).background(sfondo).padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icona, contentDescription = null, tint = coloreIcona, modifier = Modifier.size(18.dp))
            Column {
                Text(c.titolo, style = stile(13, FontWeight.Bold, testo))
                Text(c.sotto, style = stile(12, colore = testo))
                if (storicoOra != null) Text(storicoOra, style = stile(12, FontWeight.Medium, testo))
            }
        }
    }
}

// --- Dai dati alla scheda --------------------------------------------------------------------

/** I risultati collegati ai dati: lefrecce.it per le soluzioni, ViaggiaTreno e Binario per ritardi e statistiche. */
@Composable
fun SchermataRisultati(
    app: MioTrenoApp,
    piano: PianoViaggio,
    onDettagli: (Soluzione) -> Unit,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    val verso = piano.verso
    val da = verso.da
    val a = verso.a
    val ricerca = remember(da?.codice, a?.codice, verso.giorno, verso.ora, verso.entro, verso.via) { piano.ricerca(verso) { RicercaSoluzioni(app.leFrecce, app.viaggiaTreno) } }
    var soluzioni by remember(ricerca) { mutableStateOf(ricerca.soluzioni) }
    var caricamento by remember(ricerca) { mutableStateOf(ricerca.soluzioni.isEmpty()) }
    var errore by remember { mutableStateOf(false) }
    var quando by remember(ricerca) { mutableStateOf(ricerca.quandoMs) }
    var giro by remember { mutableIntStateOf(0) }
    var giroFatto by remember { mutableIntStateOf(0) }
    var ancora by remember { mutableIntStateOf(0) }
    var filtro by rememberSaveable { mutableStateOf(FiltroSoluzioni.TUTTI) }
    var tutti by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(ricerca, giro) {
        if (da == null || a == null) {
            caricamento = false
            return@LaunchedEffect
        }
        errore = false
        // Di ritorno dal dettaglio o dall'altro verso: quelli di poco fa vanno ancora bene.
        val alle = ricerca.quandoMs
        val chiesto = giro != giroFatto
        giroFatto = giro
        if (!chiesto && alle != null && ricerca.soluzioni.isNotEmpty() && adessoMs() - alle < 2 * 60_000L) return@LaunchedEffect
        caricamento = true
        val partenza = verso.quandoMs()
        val via = verso.via
        val riuscita = if (via != null) ricerca.cercaVia(da, via, a, partenza, app.puntualita())
        else if (verso.entro) ricerca.cercaEntro(da, a, partenza, app.puntualita())
        else ricerca.cerca(da, a, partenza, app.soluzioniDalTelefono(da.codice, a.codice, partenza), app.puntualita())
        errore = !riuscita
        if (riuscita) {
            soluzioni = ricerca.soluzioni
            quando = ricerca.quandoMs
        }
        caricamento = false
    }
    LaunchedEffect(ancora) {
        val dopo = ricerca.prossimaPartenzaMs
        if (ancora == 0 || dopo == null || da == null || a == null) return@LaunchedEffect
        ricerca.altre(if (verso.via != null) emptyList() else app.soluzioniDalTelefono(da.codice, a.codice, dopo), app.puntualita())
        soluzioni = ricerca.soluzioni
    }

    val stato by app.stato.collectAsStateWithLifecycle()
    val preferenze = remember(stato) { app.dati.preferenzeViaggioDa(stato) }
    val salaBlu = remember(stato) { app.dati.attiva(Funzione.SALA_BLU) } || preferenze.sedia
    val mostrate = remember(stato, soluzioni, filtro, tutti) { SceltaSoluzioni.mostrate(soluzioni, app.dati, da, a, filtro, tutti, verso.entro) }
    val entroMs = ricerca.entroMs.takeIf { verso.entro }
    val etichette = remember(mostrate, entroMs) { entroMs?.let { ArrivoEntro.etichette(mostrate, it) }.orEmpty() }

    ContenutoRisultati(
        titolo = if (da != null && a != null) Luogo.titolo(da, a) else "",
        sottotitolo = verso.via?.let { PassandoPer.sotto(verso.giorno, verso.ora?.first, verso.ora?.second, it.dove, adessoMs()) } ?: SchedaPianifica.sottoRisultati(verso.giorno, verso.ora?.first, verso.ora?.second, verso.entro, piano.andataRitorno, adessoMs()),
        aggiornato = quando?.let { ricerca.aggiornati },
        vivo = ricerca.vivi,
        filtro = filtro,
        schede = mostrate.map { v -> schedaDa(v, SceltaSoluzioni.preferita(v.soluzione, app.dati), preferenze.bici).copy(entro = etichette[chiaveSoluzione(v.soluzione)]) },
        nessuna = if (entroMs != null) ArrivoEntro.nessuna(entroMs) else Testi.t(Chiave.NESSUNA_SOLUZIONE),
        caricamento = caricamento,
        errore = errore,
        avviso = if (salaBlu) Testi.t(Chiave.SALA_BLU_PROMEMORIA) else null,
        nota = SceltaSoluzioni.nota(soluzioni, ricerca),
        trattaSalvata = if (da == null || a == null || Luogo.vale(da.codice) || Luogo.vale(a.codice)) null else app.dati.haTratta(da, a),
        nascosti = if (tutti) null else SceltaSoluzioni.nascoste(soluzioni, app.dati, da, a),
        arrivate = soluzioni.size,
        ancora = soluzioni.isNotEmpty() && !ricerca.fine,
        ritorno = if (piano.andataRitorno) piano.alRitorno else null,
        azioni = AzioniRisultati(
            onIndietro = onIndietro,
            onSalvaOrari = {
                if (da != null && a != null && soluzioni.isNotEmpty()) {
                    app.orari.salvaSoluzioni(da, a, soluzioni.map { it.soluzione }, adessoMs())
                    Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                }
            },
            onInverti = {
                piano.scambia()
                giro++
            },
            onAggiorna = { giro++ },
            onFiltro = { filtro = it },
            onDettagli = { chiave -> soluzioni.firstOrNull { chiaveSoluzione(it.soluzione) == chiave }?.let { onDettagli(it.soluzione) } },
            onPreferita = { chiave ->
                val scelta = soluzioni.firstOrNull { chiaveSoluzione(it.soluzione) == chiave }?.soluzione
                if (scelta != null && !SceltaSoluzioni.commutaPreferita(scelta, app.dati, da, a)) {
                    Toast.makeText(contesto, Testi.t(Chiave.PREFERITI_PIENI), Toast.LENGTH_SHORT).show()
                }
            },
            onAltre = { if (!ricerca.fine && !caricamento) ancora++ },
            onRiprova = { giro++ },
            onVerso = { piano.alRitorno = it },
            onTratta = {
                if (da != null && a != null) {
                    val salvata = app.dati.tratte().firstOrNull { it.da.codice == da.codice && it.a.codice == a.codice }
                    if (salvata == null) app.dati.aggiungiTratta(da, a) else app.dati.togliTratta(salvata.id)
                    Toast.makeText(contesto, Testi.t(if (salvata == null) Chiave.TRATTA_NEI_TUOI else Chiave.TRATTA_TOLTA), Toast.LENGTH_SHORT).show()
                }
            },
            onMostraTutti = { tutti = true },
        ),
    )
}
