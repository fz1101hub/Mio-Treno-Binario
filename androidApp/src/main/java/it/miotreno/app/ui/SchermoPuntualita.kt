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
import it.miotreno.core.puntualita.RegistroPreferiti
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.puntualita.PuntualitaDellaTratta
import it.miotreno.core.puntualita.PuntualitaTratta
import it.miotreno.core.puntualita.RigaPuntualita
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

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
            val delRegistro = giorni.map { it.second }
            when {
                delRegistro.isNotEmpty() -> {
                    val inOrario = delRegistro.count { it.inOrario }
                    val conRitardo = delRegistro.filter { !it.soppresso }
                    Riassunto(
                        tratta, kotlin.math.round(inOrario * 100.0 / delRegistro.size).toInt(),
                        if (conRitardo.isEmpty()) 0 else kotlin.math.round(conRitardo.map { it.ritardo }.average()).toInt(),
                        RegistroPreferiti.distribuzione(delRegistro), inGiorni = true, grafico = giorni,
                    )
                }
                !binario -> Text(
                    Testi.t(Chiave.REGISTRO_VUOTO), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 24.dp).padding(16.dp),
                )
                dati != null -> Riassunto(tratta, dati.percentuale, dati.media, dati.distribuzione, inGiorni = false, grafico = emptyList())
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
                            dati.migliore?.let { f ->
                                RiquadroFascia(Testi.t(Chiave.FASCIA_MIGLIORE), "${f.da}–${f.a}", dettaglio(f.riga), p.tonale, p.suTonale, Modifier.weight(1f))
                            }
                            dati.peggiore?.let { f ->
                                RiquadroFascia(Testi.t(Chiave.FASCIA_PEGGIORE), "${f.da}–${f.a}", dettaglio(f.riga), p.avvisoSfondo, p.avviso, Modifier.weight(1f))
                            }
                        }
                    }
                    GruppoRighe {
                        dati.righe.forEachIndexed { i, r ->
                            Separatore(i == 0)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp).semantics(mergeDescendants = true) { },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(r.treno.orario, style = stile(16, FontWeight.Bold, p.testo, cifreUguali = true), modifier = Modifier.width(52.dp))
                                Text(nomeEsteso(r.treno.nome), style = stile(15, colore = p.testo), maxLines = 1, modifier = Modifier.weight(1f))
                                Text("${r.inOrario}/${r.campioni}", style = stile(14, colore = p.testo2, cifreUguali = true), modifier = Modifier.padding(end = 18.dp))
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
private fun Grafico(giorni: List<Pair<Int, GiornoTreno>>) {
    val p = colori
    val massimo = maxOf(15, giorni.maxOfOrNull { if (it.second.soppresso) 30 else it.second.ritardo } ?: 0)
    val perPosto = giorni.toMap()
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

private fun nomeEsteso(nome: String): String {
    val numero = nome.substringAfterLast(' ', "")
    return "${NomiTreni.lungo(nome.substringBeforeLast(' ', nome))} $numero".trim()
}

private fun dettaglio(r: RigaPuntualita): String {
    val sigla = r.treno.nome.substringBeforeLast(' ', r.treno.nome).lowercase().replaceFirstChar { it.uppercase() }
    return Testi.t(Chiave.FASCIA_DETTAGLIO, r.media.toString(), "$sigla ${r.treno.numero}", r.inOrario.toString(), r.campioni.toString())
}

@Composable
private fun Riassunto(
    tratta: String?,
    percentuale: Int,
    media: Int,
    distribuzione: List<Int>,
    inGiorni: Boolean,
    grafico: List<Pair<Int, GiornoTreno>>,
) {
    val p = colori
    Column(
        Modifier.fillMaxWidth().scheda(p, 24.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (tratta != null) TestoTratta(Testi.t(Chiave.ULTIMI_TRENTA_GIORNI, tratta), stile(13, colore = p.testo2))
        Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$percentuale%", style = stile(40, FontWeight.Bold, p.marchio, cifreUguali = true))
            Text(Testi.t(Chiave.IN_ORARIO_MEDIA, media.toString()), style = stile(16, colore = p.testo), modifier = Modifier.padding(bottom = 6.dp))
        }
        if (grafico.isNotEmpty()) Grafico(grafico)
        val etichette = Testi.t(Chiave.FASCE_RITARDO).split(',')
        val colori5 = listOf(p.primario, p.ok, p.avviso, p.errore, p.errore)
        val totale = distribuzione.sum().coerceAtLeast(1)
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            distribuzione.forEachIndexed { i, n ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                    Text(etichette.getOrElse(i) { "" }, style = stile(14, colore = p.testo2), modifier = Modifier.width(64.dp))
                    Box(Modifier.weight(1f).height(9.dp).background(p.chip, RoundedCornerShape(5.dp))) {
                        if (n > 0) {
                            Box(
                                Modifier.fillMaxWidth((n.toFloat() / totale).coerceAtLeast(0.03f)).fillMaxHeight()
                                    .background(colori5[i], RoundedCornerShape(5.dp)),
                            )
                        }
                    }
                    Text(
                        when {
                            inGiorni && n == 1 -> Testi.t(Chiave.UN_GIORNO)
                            inGiorni -> Testi.t(Chiave.GIORNI_N, n.toString())
                            n == 1 -> Testi.t(Chiave.UNA_VOLTA)
                            else -> Testi.t(Chiave.VOLTE_N, n.toString())
                        },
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
    // Le tratte salvate e, per la prima, il ritorno: l'andata la mattina, il ritorno il pomeriggio.
    val scelte = remember(tratte) {
        buildList<Pair<Tratta, Boolean>> {
            tratte.forEachIndexed { i, t ->
                add(t to false)
                if (i == 0) add(t.ritorno() to true)
            }
        }
    }
    var scelta by remember { mutableIntStateOf(0) }
    var dati by remember { mutableStateOf<PuntualitaDellaTratta?>(null) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    val corrente = scelte.getOrNull(scelta)
    LaunchedEffect(corrente) {
        dati = null
        messaggio = null
        val (tratta, ritorno) = corrente ?: run { messaggio = Testi.t(Chiave.PUNTUALITA_SENZA_TRATTE); return@LaunchedEffect }
        try {
            val stat = app.puntualita()
            val treni = PuntualitaTratta.treni(
                app.leFrecce, tratta.da, tratta.a, if (ritorno) PuntualitaTratta.SERA else PuntualitaTratta.MATTINA, adessoMs(),
            )
            val r = stat?.let { PuntualitaTratta.calcola(it, treni, tratta.a.codice) }
            if (r == null) messaggio = Testi.t(Chiave.PUNTUALITA_NESSUNA) else dati = r
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            messaggio = Testi.t(Chiave.ERRORE_RETE)
        }
    }
    val contesto = LocalContext.current
    var registra by remember { mutableStateOf(app.locali.registraPreferiti) }
    var binario by remember { mutableStateOf(app.locali.statisticheBinario) }
    var registro by remember { mutableStateOf(ControlloRegistro.leggi(contesto)) }
    val adesso = remember { adessoMs() }
    val giorni = remember(registro, corrente) {
        val t = corrente?.first ?: return@remember emptyList<Pair<Int, GiornoTreno>>()
        val oggi = RegistroPreferiti.giorno(adesso)
        RegistroPreferiti.perTratta(registro, t.da.codice, t.a.codice, adesso).map { g ->
            val distanza = giorniTra(g.giorno, oggi)
            (29 - distanza) to g
        }.filter { it.first in 0..29 }
    }
    ContenutoPuntualita(
        voci = scelte.map { (t, ritorno) -> if (ritorno) Testi.t(Chiave.RITORNO) else t.nomeBreve },
        scelta = scelta,
        tratta = corrente?.first?.nome,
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

/** Giorni tra due date «AAAA-MM-GG». */
private fun giorniTra(da: String, a: String): Int {
    fun g(t: String): Long? = t.split('-').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }
        ?.let { OraRoma.giorniDaData(it[0], it[1], it[2]) }
    val x = g(da) ?: return Int.MAX_VALUE
    val y = g(a) ?: return Int.MAX_VALUE
    return (y - x).toInt()
}
