package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Funzione «Vista semplice»: testo grande e una cosa sola, il prossimo treno della prima tratta salvata
 * (dopo le 13 quello del ritorno). Si torna all'app completa tenendo premuto 3 secondi in fondo.
 */
@Composable
fun VistaSemplice(app: MioTrenoApp, tratta: Tratta, onEsci: () -> Unit) {
    val pomeriggio = remember { OraRoma.daEpoch(adessoMs()).ora >= 13 }
    var alContrario by remember { mutableStateOf(pomeriggio) }
    val mostrata = if (alContrario) tratta.ritorno() else tratta
    var prossimo by remember(mostrata.id) { mutableStateOf<ProssimoTreno?>(null) }
    var stato by remember(mostrata.id) { mutableStateOf(0) } // 0 carica, 1 pronto, 2 errore

    LaunchedEffect(mostrata.id) {
        while (true) {
            try {
                prossimo = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, mostrata, 1).firstOrNull()
                stato = 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (prossimo == null) stato = 2
            }
            delay(60_000)
        }
    }

    val c = LocalColoriStato.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            Testi.t(Chiave.VS_TITOLO),
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            Testi.t(Chiave.VS_TRATTA, mostrata.da.nomeBello, mostrata.a.nomeBello),
            fontSize = 22.sp,
        )
        val p = prossimo
        when {
            stato == 0 -> CircularProgressIndicator()
            stato == 2 && p == null -> Text(Testi.t(Chiave.ERRORE_RETE), fontSize = 22.sp)
            p == null -> Text(Testi.t(Chiave.NESSUN_TRENO), fontSize = 22.sp)
            else -> {
                val ritardo = p.ritardo
                val (testoStato, colore, sfondo) = when {
                    p.soppresso -> Triple(Testi.t(Chiave.VS_SOPPRESSO), c.errore, c.erroreSfondo)
                    ritardo != null && ritardo > 0 -> Triple(Testi.t(Chiave.VS_RITARDO, ritardo.toString()), c.avviso, c.avvisoSfondo)
                    else -> Triple(Testi.t(Chiave.VS_IN_ORARIO), c.ok, c.okSfondo)
                }
                val binario = p.binario
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(sfondo, RoundedCornerShape(28.dp))
                        .padding(24.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = listOfNotNull(
                                Testi.t(Chiave.VS_PARTE_ALLE) + " " + p.soluzione.partenza,
                                binario?.let { Testi.t(Chiave.VS_BINARIO, it) },
                                testoStato,
                            ).joinToString(". ")
                        },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(Testi.t(Chiave.VS_PARTE_ALLE), fontSize = 22.sp, color = colore)
                    Text(p.soluzione.partenza, fontSize = 72.sp, fontWeight = FontWeight.Bold, color = colore)
                    if (binario != null) {
                        Text(Testi.t(Chiave.VS_BINARIO, binario), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = colore)
                    }
                    Text(testoStato, fontSize = 22.sp, color = colore)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { alContrario = !alContrario }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text(Testi.t(Chiave.VS_AL_CONTRARIO), fontSize = 20.sp)
        }
        Text(
            Testi.t(Chiave.VS_ESCI),
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .semantics { onLongClick(label = Testi.t(Chiave.VS_APRI_APP)) { onEsci(); true } }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        // true se il dito si alza (o scivola via) prima di 3 secondi; null se resta giù.
                        val lasciato = withTimeoutOrNull(3_000) {
                            waitForUpOrCancellation()
                            true
                        }
                        if (lasciato == null) onEsci()
                    }
                },
        )
    }
}
