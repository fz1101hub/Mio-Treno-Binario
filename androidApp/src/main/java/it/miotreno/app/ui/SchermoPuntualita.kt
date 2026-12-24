package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.registro.ControlloRegistro
import it.miotreno.core.puntualita.GiornoTreno
import it.miotreno.core.puntualita.PuntualitaDellaTratta
import it.miotreno.core.schermate.GiornoGrafico
import it.miotreno.core.schermate.RiassuntoPuntualita
import it.miotreno.core.schermate.SchedaPuntualita
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** «Puntualità» come nella tavola M3-Puntualita. [dati] null mentre carica. */
@Composable
fun ContenutoPuntualita(
    voci: List<String>,
    scelta: Int,
    tratta: String?,
    dati: PuntualitaDellaTratta?,
    stato: String?,
    onScegli: (Int) -> Unit,
    onIndietro: () -> Unit,
    giorni: List<Pair<Int, GiornoTreno>> = emptyList(),
    registra: Boolean = false,
    binario: Boolean = true,
    conRegistro: Boolean = false,
    onRegistra: (Boolean) -> Unit = {},
    onBinario: (Boolean) -> Unit = {},
    onCancella: () -> Unit = {},
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.PUNTUALITA_TITOLO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (voci.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    voci.forEachIndexed { i, v -> ChipScelta(v, i == scelta) { onScegli(i) } }
                }
            }
            val delRegistro = SchedaPuntualita.riassunto(giorni, tratta)
            when {
                delRegistro != null -> Riassunto(delRegistro)
                !binario -> Text(
                    Testi.t(Chiave.REGISTRO_VUOTO), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 24.dp).padding(16.dp),
                )
                dati != null -> Riassunto(SchedaPuntualita.daStatistiche(dati, tratta))
            }
            when {
                !binario -> {}
                dati == null && stato == null -> Attesa()
                dati == null -> Text(
                    stato.orEmpty(), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 24.dp).padding(16.dp),
                )
                else -> {
                    if (dati.migliore != null || dati.peggiore != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SchedaPuntualita.migliore(dati)?.let { f ->
                                RiquadroFascia(f.titolo, f.ore, f.dettaglio, p.tonale, p.suTonale, Modifier.weight(1f))
                            }
                            SchedaPuntualita.peggiore(dati)?.let { f ->
                                RiquadroFascia(f.titolo, f.ore, f.dettaglio, p.avvisoSfondo, p.avviso, Modifier.weight(1f))
                            }
                        }
                    }
                    GruppoRighe {
                        SchedaPuntualita.treni(dati).forEachIndexed { i, r ->
                            Separatore(i == 0)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 14.dp).semantics(mergeDescendants = true) { },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(r.ora, style = stile(16, FontWeight.Bold, p.testo, cifreUguali = true), modifier = Modifier.width(52.dp))
                                Text(r.treno, style = stile(15, colore = p.testo), maxLines = 1, modifier = Modifier.weight(1f))
                                Text(r.inOrario, style = stile(14, colore = p.testo2, cifreUguali = true), modifier = Modifier.padding(end = 18.dp))
                                Text("+${r.media}′", style = stile(16, FontWeight.Bold, coloreRitardo(r.media), cifreUguali = true))
                            }
                        }
                    }
                }
            }
            GruppoRighe {
                RigaInterruttoreImpostazioni(Testi.t(Chiave.REGISTRA_PREFERITI), Testi.t(Chiave.REGISTRA_PREFERITI_SOTTO), registra, true, onRegistra)
                RigaInterruttoreImpostazioni(Testi.t(Chiave.STATISTICHE_BINARIO), Testi.t(Chiave.STATISTICHE_BINARIO_SOTTO), binario, false, onBinario)
            }
            if (conRegistro) LinkFreccia(Testi.t(Chiave.CANCELLA_REGISTRO), onCancella)
            Text(
                Testi.t(Chiave.PUNTUALITA_NOTA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/** Il grafico dei 30 giorni: una barra per giorno, alta come il ritardo; rossa oltre i 15 minuti o se soppresso. */
@Composable
private fun Grafico(giorni: List<GiornoGrafico>) {
    val p = colori
    val massimo = maxOf(15, giorni.maxOfOrNull { if (it.soppresso) 30 else it.ritardo } ?: 0)
    val perPosto = giorni.associateBy { it.posto }
    Column {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 0 until 30) {
                val g = perPosto[i]
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                    if (g != null) {
                        val r = if (g.soppresso) massimo else g.ritardo
                        val colore = when {
                            g.soppresso || r > 15 -> p.errore
                            r > 5 -> p.avviso
                            else -> p.ok
                        }
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight((r.toFloat() / massimo).coerceIn(0.12f, 1f))
                                .background(colore, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.bordo))
    }
}

@Composable
private fun coloreRitardo(media: Int): Color = when {
    media <= 0 -> colori.suTonale
    media < 10 -> colori.avviso
    else -> colori.errore
}

@Composable
private fun Riassunto(r: RiassuntoPuntualita) {
    val titoloOra = r.titolo
    val p = colori
    Column(
        Modifier.fillMaxWidth().scheda(p, 24.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (titoloOra != null) TestoTratta(titoloOra, stile(13, colore = p.testo2))
        Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${r.percentuale}%", style = stile(40, FontWeight.Bold, p.marchio, cifreUguali = true))
            Text(Testi.t(Chiave.IN_ORARIO_MEDIA, r.media.toString()), style = stile(16, colore = p.testo), modifier = Modifier.padding(bottom = 6.dp))
        }
        if (r.grafico.isNotEmpty()) Grafico(r.grafico)
        val colori5 = listOf(p.primario, p.ok, p.avviso, p.errore, p.errore)
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            r.fasce.forEachIndexed { i, f ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                    Text(f.etichetta, style = stile(14, colore = p.testo2), modifier = Modifier.width(64.dp))
                    Box(Modifier.weight(1f).height(9.dp).background(p.chip, RoundedCornerShape(5.dp))) {
                        if (f.quota > 0f) {
                            Box(
                                Modifier.fillMaxWidth(f.quota.coerceAtLeast(0.03f)).fillMaxHeight()
                                    .background(colori5.getOrElse(i) { p.errore }, RoundedCornerShape(5.dp)),
                            )
                        }
                    }
                    Text(
                        f.valore,
                        style = stile(14, FontWeight.Medium, p.testo, cifreUguali = true),
                        modifier = Modifier.padding(start = 12.dp).width(72.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun RiquadroFascia(titolo: String, ore: String, dettaglio: String, sfondo: Color, colore: Color, modifier: Modifier) {
    Column(
        modifier.background(sfondo, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 12.dp).semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(titolo, style = stile(13, colore = colore))
        Text(ore, style = stile(17, FontWeight.Bold, colori.testo, cifreUguali = true))
        Text(dettaglio, style = stile(13, colore = colore).copy(lineHeight = 17.sp))
    }
}

/** Per te › Puntualità delle tratte: i treni di punta di ogni tratta con le statistiche di Binario. */
@Composable
fun SchermataPuntualita(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val scelte = remember(tratte) { SchedaPuntualita.scelte(tratte) }
    var scelta by remember { mutableIntStateOf(0) }
    var dati by remember { mutableStateOf<PuntualitaDellaTratta?>(null) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    val corrente = scelte.getOrNull(scelta)
    LaunchedEffect(corrente) {
        dati = null
        messaggio = null
        val esito = SchedaPuntualita.carica(app.leFrecce, app.puntualita(), corrente)
        dati = esito.dati
        messaggio = esito.messaggio
    }
    val contesto = LocalContext.current
    var registra by remember { mutableStateOf(app.locali.registraPreferiti) }
    var binario by remember { mutableStateOf(app.locali.statisticheBinario) }
    var registro by remember { mutableStateOf(ControlloRegistro.leggi(contesto)) }
    val adesso = remember { adessoMs() }
    val giorni = remember(registro, corrente) {
        corrente?.let { SchedaPuntualita.giorni(registro, it.tratta, adesso) }.orEmpty()
    }
    ContenutoPuntualita(
        voci = scelte.map { it.nome },
        scelta = scelta,
        tratta = corrente?.tratta?.nome,
        dati = dati,
        stato = messaggio,
        onScegli = { scelta = it },
        onIndietro = onIndietro,
        giorni = giorni,
        registra = registra,
        binario = binario,
        conRegistro = registro.isNotEmpty(),
        onRegistra = {
            registra = it
            app.locali.registraPreferiti = it
            if (it) ControlloRegistro.programma(contesto) else ControlloRegistro.annulla(contesto)
        },
        onBinario = {
            binario = it
            app.locali.statisticheBinario = it
        },
        onCancella = {
            ControlloRegistro.cancellaTutto(contesto)
            registro = emptyList()
        },
    )
}
