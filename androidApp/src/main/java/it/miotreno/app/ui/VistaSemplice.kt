package it.miotreno.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.schermate.Semplice
import it.miotreno.core.schermate.TonoSemplice
import it.miotreno.core.schermate.VistaSempliceDati
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.voce.Assistente
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** «Vista semplice» come nella tavola M3-VistaSemplice, senza rete. [stato]: 0 carica, 1 pronto, 2 errore. */
@Composable
fun ContenutoSemplice(v: VistaSempliceDati, stato: Int, onAvvisa: () -> Unit, onAltro: () -> Unit, onEsci: () -> Unit) {
    val p = colori
    BoxWithConstraints(Modifier.fillMaxSize().background(p.sfondo).safeDrawingPadding()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(v.titolo, style = stile(28, FontWeight.Bold, p.testo).copy(lineHeight = 34.sp), modifier = Modifier.semantics { heading() })
                Text(v.tratta, style = stile(20, colore = p.testo2).copy(lineHeight = 26.sp))
                val oraTreno = v.ora
                when {
                    oraTreno != null -> Riquadro(v, oraTreno)
                    stato == 0 -> Attesa()
                    else -> Text(Testi.t(if (stato == 2) Chiave.ERRORE_RETE else Chiave.NESSUN_TRENO), style = stile(22, colore = p.testo).copy(lineHeight = 30.sp))
                }
                val consiglio = v.consiglio
                if (consiglio != null) Text(consiglio, style = stile(22, colore = p.testo).copy(lineHeight = 30.sp))
            }
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (v.messaggio != null) {
                    PulsanteGrande(Testi.t(Chiave.VS_AVVISA), p.suPrimario, Modifier.background(p.primario, RoundedCornerShape(32.dp)), onAvvisa)
                }
                PulsanteGrande(v.altroViaggio, p.primario, Modifier.border(2.dp, p.primario, RoundedCornerShape(32.dp)), onAltro)
                Text(
                    Testi.t(Chiave.VS_ESCI), style = stile(14, colore = p.testo2).copy(lineHeight = 20.sp), textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        .pointerInput(Unit) {
                            // Tre secondi senza alzare il dito: così non ci si esce per sbaglio.
                            awaitEachGesture {
                                awaitFirstDown()
                                val lasciato = withTimeoutOrNull(3_000) {
                                    waitForUpOrCancellation()
                                    true
                                }
                                if (lasciato == null) onEsci()
                            }
                        }
                        .semantics { onClick(Testi.t(Chiave.VS_APRI_APP)) { onEsci(); true } },
                )
            }
        }
    }
}

@Composable
private fun PulsanteGrande(testo: String, colore: Color, forma: Modifier, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).then(forma).heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(testo, style = stile(20, FontWeight.Medium, colore).copy(lineHeight = 26.sp), textAlign = TextAlign.Center) }
}

@Composable
private fun Riquadro(v: VistaSempliceDati, ora: String) {
    val p = colori
    val (sfondo, colore) = when (v.tono) {
        TonoSemplice.OK -> p.tonale to p.suTonale
        TonoSemplice.AVVISO -> p.avvisoSfondo to p.avviso
        TonoSemplice.ERRORE -> p.erroreSfondo to p.errore
    }
    val binario = v.binario
    val stato = v.stato
    Column(
        Modifier.fillMaxWidth().background(sfondo, RoundedCornerShape(28.dp)).padding(20.dp).clearAndSetSemantics {
            contentDescription = listOfNotNull(Testi.t(Chiave.VS_PARTE_ALLE) + " " + ora, binario, stato).joinToString(". ")
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(Testi.t(Chiave.VS_PARTE_ALLE), style = stile(20, FontWeight.Medium, colore))
        Text(ora, style = stile(72, FontWeight.Bold, colore, cifreUguali = true).copy(lineHeight = 74.sp))
        if (binario != null) Text(binario, style = stile(24, FontWeight.Bold, colore))
        if (stato != null) Text(stato, style = stile(22, FontWeight.Medium, colore).copy(lineHeight = 28.sp), modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * Funzione «Vista semplice» collegata ai dati: il prossimo treno della prima tratta salvata, dopo le 13 quello per
 * tornare a casa. Si torna all'app completa tenendo premuto 3 secondi in fondo.
 */
@Composable
fun VistaSemplice(app: MioTrenoApp, tratta: Tratta, onEsci: () -> Unit) {
    val contesto = LocalContext.current
    var adesso by remember { mutableStateOf(adessoMs()) }
    // Il verso del momento, a meno che non se ne sia appena scelto un altro: riaprendo l'app la sera si vede il ritorno.
    var scelto by remember { mutableStateOf<Boolean?>(null) }
    var lasciata by remember { mutableStateOf(0L) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lasciata = adessoMs() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        adesso = adessoMs()
        if (lasciata > 0L && adesso - lasciata > 5 * 60_000L) scelto = null
    }
    val ritorno = scelto ?: (app.dati.ritornoDalle13 && OraRoma.daEpoch(adesso).ora >= Tratta.ORA_RITORNO)
    val mostrata = if (ritorno) tratta.ritorno() else tratta
    var treni by remember(mostrata.id) { mutableStateOf<List<ProssimoTreno>>(emptyList()) }
    var stato by remember(mostrata.id) { mutableStateOf(0) }
    var piedi by remember(mostrata.id) { mutableStateOf<Int?>(null) }

    MentreSiVede(mostrata.id) {
        while (true) {
            try {
                // Più di uno: se il primo è soppresso si dice quando parte quello dopo.
                treni = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, mostrata, 3)
                stato = 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (treni.isEmpty()) stato = 2
            }
            adesso = adessoMs()
            delay(60_000)
        }
    }
    LaunchedEffect(mostrata.id) {
        if (!PosizioneTelefono.permesso(contesto)) return@LaunchedEffect
        try {
            val stazione = app.viaggiaTreno.posizioneStazione(mostrata.da.codice) ?: return@LaunchedEffect
            val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
            piedi = Assistente.minutiUtili(tu, stazione, app.dati.preferenzeViaggio.passo.metriAlMinuto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Senza posizione non si dice quando uscire.
        }
    }
    val v = Semplice.vista(tratta, ritorno, treni, piedi, adesso)
    ContenutoSemplice(
        v, stato,
        onAvvisa = {
            val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v.messaggio.orEmpty())
            runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
        },
        onAltro = { scelto = !ritorno },
        onEsci = onEsci,
    )
}
