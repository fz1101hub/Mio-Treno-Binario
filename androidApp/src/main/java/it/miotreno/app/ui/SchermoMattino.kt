package it.miotreno.app.ui

import android.widget.Toast
import androidx.compose.runtime.mutableLongStateOf
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.schermate.LeTuePartenze
import it.miotreno.core.schermate.Mattino
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.voce.Assistente
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AzioniMattino(
    val onIndietro: () -> Unit = {},
    val onAvvisami: () -> Unit = {},
    val onSeLoPerdi: () -> Unit = {},
    val onAvviso: () -> Unit = {},
    val onIndennizzo: () -> Unit = {},
)

/** «Il tuo mattino» come nella tavola M3-Riepilogo. */
@Composable
fun ContenutoMattino(
    ora: String,
    saluto: String,
    sottotitolo: String,
    meteo: MeteoVista?,
    uscita: UscitaVista?,
    seLoPerdi: SeLoPerdiVista?,
    avvisi: List<AvvisoMattino>,
    indennizzo: IndennizzoVista?,
    caricamento: Boolean,
    azioni: AzioniMattino,
    errore: Boolean = false,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), azioni.onIndietro, tinta = p.testo)
            Text(Testi.t(Chiave.IL_TUO_MATTINO), style = stile(20, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
            Text(ora, style = stile(15, FontWeight.Medium, p.testo2, cifreUguali = true))
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(saluto, style = stile(26, FontWeight.Bold, p.testo))
                TestoTratta(sottotitolo, stile(14, colore = p.testo2), righe = 2)
            }
            if (meteo != null) {
                Row(
                    Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(40.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (meteo.pioggia) Icone.Ombrello else Icone.Sole, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(22.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(meteo.titolo, style = stile(15, FontWeight.Medium, p.testo))
                        Text(meteo.sotto, style = stile(13, colore = p.testo2))
                    }
                }
            }
            if (uscita != null) SchedaUscita(uscita, azioni.onAvvisami) else if (caricamento) Attesa() else if (errore) Text(Testi.t(Chiave.ERRORE_RETE), style = stile(15, colore = p.testo2))
            if (seLoPerdi != null) SchedaSeLoPerdi(seLoPerdi, azioni.onSeLoPerdi)
            avvisi.forEach { a ->
                val forma = RoundedCornerShape(16.dp)
                Row(
                    Modifier.fillMaxWidth().clip(forma)
                        .background(if (a.sciopero) p.superficie else p.avvisoSfondo)
                        .border(1.dp, if (a.sciopero) p.divisore else p.avvisoBordo, forma)
                        .clickable(role = Role.Button, onClick = azioni.onAvviso)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icone.Allarme, contentDescription = null, tint = if (a.sciopero) p.errore else p.avviso, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.titolo, style = stile(14, FontWeight.Bold, if (a.sciopero) p.testo else p.avviso))
                        Text(a.testo, style = stile(13, colore = if (a.sciopero) p.testo2 else p.testo))
                    }
                }
            }
            if (indennizzo != null) {
                val forma = RoundedCornerShape(16.dp)
                Row(
                    Modifier.fillMaxWidth().clip(forma).background(p.reggeSfondo).border(1.dp, p.reggeBordo, forma)
                        .clickable(role = Role.Button, onClick = azioni.onIndennizzo)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.height(26.dp).border(2.dp, p.suTonale, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(indennizzo.percentuale, style = stile(13, FontWeight.Bold, p.suTonale))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.INDENNIZZO_DA_CHIEDERE), style = stile(14, FontWeight.Bold, p.suTonale))
                        Text(indennizzo.testo, style = stile(13, colore = p.testo))
                    }
                }
            }
        }
    }
}

@Composable
private fun SchedaUscita(u: UscitaVista, onAvvisami: () -> Unit) {
    val minutiOra = u.minuti
    val binarioOra = u.binario
    val p = colori
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp)) {
        Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Testi.t(Chiave.QUANDO_USCIRE), style = stile(14, FontWeight.Medium, p.testo2))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(u.etichetta, style = stile(15, colore = p.testo), modifier = Modifier.padding(bottom = 7.dp))
                if (minutiOra != null) Text(minutiOra, style = stile(40, FontWeight.Bold, p.testo, cifreUguali = true).copy(lineHeight = 44.sp))
            }
            Text(u.sotto, style = stile(14, colore = p.testo2))
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
            Text(u.treno, style = stile(15, FontWeight.Medium, p.testo))
            if (binarioOra != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Testi.t(Chiave.BINARIO_PAROLA), style = stile(14, colore = p.testo2))
                    RiquadroBinarioPiccolo(binarioOra, u.statoBinario, u.binarioPrima)
                }
            }
            Row(
                Modifier.padding(top = 6.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.tonale)
                    .clickable(role = Role.Button, onClick = onAvvisami).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icone.Campanella, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                Text(Testi.t(Chiave.AVVISAMI_USCIRE), style = stile(14, FontWeight.Medium, p.suTonale))
            }
        }
        DivisoreTratteggiato(14.dp)
        val r = u.ritardo
        ColonnaRitardo(
            Testi.t(if (u.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
            if (r != null) numeroRitardo(r) else "–",
            if (r != null) coloreRitardo(p, r, u.storico) else p.testo2,
            larghezza = 92.dp, dimensione = 32, nota = u.nota,
        )
    }
}

@Composable
private fun SchedaSeLoPerdi(s: SeLoPerdiVista, onClick: () -> Unit) {
    val binarioOra = s.binario
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).height(IntrinsicSize.Min).scheda(p, 16.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(Testi.t(Chiave.SE_LO_PERDI), style = stile(12, colore = p.testo2))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.ora, style = stile(17, FontWeight.Bold, p.testo, cifreUguali = true))
                Text(s.testo, style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                if (binarioOra != null) RiquadroBinarioPiccolo(binarioOra, s.statoBinario)
            }
        }
        DivisoreTratteggiato(10.dp)
        val r = s.ritardo
        ColonnaRitardo(
            Testi.t(if (s.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
            if (r != null) numeroRitardo(r) else "–",
            if (r != null) coloreRitardo(p, r, s.storico) else p.testo2,
            dimensione = 22,
        )
    }
}

/**
 * Il tuo mattino collegato ai dati: il prossimo treno della tratta del momento, il tempo a piedi dalla posizione,
 * il meteo della stazione (Open-Meteo), gli avvisi della linea, lo sciopero in arrivo e un indennizzo da chiedere.
 */
@Composable
fun SchermataMattino(
    app: MioTrenoApp,
    trattaId: String?,
    onIndietro: () -> Unit,
    onSeLoPerdi: (Soluzione) -> Unit,
    onAvvisi: () -> Unit,
    onAnteprima: (it.miotreno.core.seguito.TrenoSeguito) -> Unit,
    onIndennizzo: () -> Unit = {},
) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    val scioperi by app.scioperi.collectAsStateWithLifecycle()
    val stato by app.stato.collectAsStateWithLifecycle()
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    // «Esci tra 12 min» deve scendere, e la mattina dopo la schermata lasciata aperta deve parlare di oggi.
    var adesso by remember { mutableLongStateOf(adessoMs()) }
    val base = tratte.firstOrNull { it.id == trattaId } ?: tratte.firstOrNull()
    val tratta = base?.versoDelMomento(adesso, app.dati.ritornoDalle13)
    var treni by remember(tratta?.id) { mutableStateOf<List<ProssimoTreno>>(emptyList()) }
    var treniMs by remember(tratta?.id) { mutableLongStateOf(0L) }
    var errore by remember(tratta?.id) { mutableStateOf(false) }
    var diSolito by remember { mutableStateOf<Map<Int, PuntualitaFermata>>(emptyMap()) }
    var piedi by remember(tratta?.id) { mutableStateOf<Int?>(null) }
    var meteo by remember(tratta?.id) { mutableStateOf<MeteoVista?>(null) }
    var lineaAvviso by remember(tratta?.id) { mutableStateOf<AvvisoMattino?>(null) }
    var caricamento by remember(tratta?.id) { mutableStateOf(true) }
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }

    MentreSiVede(base?.id) {
        while (true) {
            adesso = adessoMs()
            delay(15_000)
        }
    }
    MentreSiVede(tratta?.id) {
        if (tratta == null) {
            caricamento = false
            return@MentreSiVede
        }
        // Tornando dopo un po' i treni di prima sono già partiti.
        if (treni.isNotEmpty() && adessoMs() - treniMs > 10 * 60_000L) {
            treni = emptyList()
            caricamento = true
        }
        launch { app.aggiornaScioperi() }
        coroutineScope {
            val posizione = async { if (PosizioneTelefono.permesso(contesto)) PosizioneTelefono.attuale(contesto) else null }
            val stazione = async { runCatching { app.viaggiaTreno.posizioneStazione(tratta.da.codice) }.getOrNull() }
            launch {
                while (true) {
                    try {
                        treni = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, tratta, 4)
                        treniMs = adessoMs()
                        errore = false
                        diSolito = LeTuePartenze.diSolito(treni, tratta, app.puntualita())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Senza rete restano meteo e avvisi.
                        errore = treni.isEmpty()
                    }
                    caricamento = false
                    delay(60_000)
                }
            }
            launch {
                val avvisi = try {
                    app.avvisiRfi.aggiornamenti() + app.avvisiRfi.avvisi()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                lineaAvviso = Mattino.avvisoLinea(avvisi, tratta, adessoMs())
            }
            val st = stazione.await()
            val tu = posizione.await()
            if (st != null && tu != null) piedi = Assistente.minutiUtili(tu, st, app.dati.preferenzeViaggio.passo.metriAlMinuto)
            if (st != null && app.dati.meteoRiepilogo) {
                try {
                    meteo = Mattino.meteo(tratta, app.meteo.previsione(st, adessoMs()))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Niente meteo: la scheda non compare.
                }
            }
        }
    }

    richiesta?.let { r ->
        FoglioAvvisami(app, r, onChiudi = { richiesta = null }) { t ->
            richiesta = null
            onAnteprima(t)
        }
    }

    val vista = Mattino.vista(tratta, treni, diSolito, piedi, adesso)
    val primo = vista.primo
    val sciopero = Mattino.sciopero(scioperi, adesso)
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val indennizzo = Mattino.indennizzo(viaggi, adesso)
    val testata = Mattino.testata(base, tratta, adesso)

    ContenutoMattino(
        ora = testata.ora,
        saluto = testata.saluto,
        sottotitolo = testata.sottotitolo,
        meteo = meteo,
        uscita = vista.uscita,
        seLoPerdi = vista.seLoPerdi,
        avvisi = listOfNotNull(lineaAvviso, sciopero),
        indennizzo = indennizzo,
        caricamento = caricamento,
        errore = errore,
        azioni = AzioniMattino(
            onIndietro = onIndietro,
            onAvvisami = avvisami@{
                val t = primo ?: return@avvisami
                val tappa = t.soluzione.tratte.firstOrNull() ?: return@avvisami
                ambito.launch {
                    val a = try {
                        app.viaggiaTreno.andamentoDellaTappa(tappa)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(contesto, Testi.t(Chiave.ERRORE_RETE), Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    if (a == null) Toast.makeText(contesto, Testi.t(Chiave.TRENO_OGGI_NO), Toast.LENGTH_SHORT).show() else richiesta = Mattino.richiesta(t, tratta, a)
                }
            },
            onSeLoPerdi = { vista.dopo?.let { onSeLoPerdi(it.soluzione) } },
            onAvviso = onAvvisi,
            onIndennizzo = onIndennizzo,
        ),
    )
}
