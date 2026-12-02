package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Una tratta salvata con i prossimi tre treni; tocca per vedere tutte le soluzioni. */
@Composable
fun SchedaTratta(app: MioTrenoApp, tratta: Tratta, onApri: (Tratta) -> Unit) {
    var ritorno by remember { mutableStateOf(false) }
    val mostrata = if (ritorno) tratta.ritorno() else tratta
    var treni by remember(mostrata.id) { mutableStateOf<List<ProssimoTreno>?>(null) }
    var errore by remember(mostrata.id) { mutableStateOf(false) }

    LaunchedEffect(mostrata.id) {
        while (true) {
            try {
                treni = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, mostrata, 3)
                errore = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (treni == null) errore = true
            }
            delay(120_000)
        }
    }

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable { onApri(mostrata) },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    mostrata.nome,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { ritorno = !ritorno }) { Text(Testi.t(Chiave.RITORNO)) }
                IconButton(onClick = { app.dati.togliTratta(tratta.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = Testi.t(Chiave.TOGLI_TRATTA) + " " + tratta.nome)
                }
            }
            val elenco = treni
            when {
                elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco == null -> CircularProgressIndicator(Modifier.padding(4.dp))
                elenco.isEmpty() -> Text(Testi.t(Chiave.NESSUN_TRENO), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    elenco.forEach { RigaProssimo(it) }
                    // Funzione «Piano B»: se il primo treno salta o ha molto ritardo, quale prendere.
                    val piano = if (app.dati.attiva(Funzione.PIANO_B)) PianoB.cerca(elenco) else null
                    if (piano != null) {
                        Text(
                            piano.messaggio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalColoriStato.current.avviso,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LocalColoriStato.current.avvisoSfondo, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaProssimo(p: ProssimoTreno) {
    val s = p.soluzione
    val treni = s.tratte.joinToString(" · ") { it.nomeTreno }
    val ritardo = p.ritardo
    val descrizione = listOfNotNull(
        "${s.partenza} → ${s.arrivo}",
        treni,
        when {
            p.soppresso -> Testi.t(Chiave.SOPPRESSO)
            ritardo == null -> null
            ritardo > 0 -> Testi.t(Chiave.RITARDO_LUNGO, ritardo.toString())
            else -> Testi.t(Chiave.IN_ORARIO)
        },
        p.binario?.let { Testi.t(Chiave.BINARIO, it) },
    ).joinToString(", ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = descrizione },
    ) {
        Text("${s.partenza} → ${s.arrivo}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        if (p.soppresso || ritardo != null) EtichettaRitardo(ritardo ?: 0, p.soppresso)
        Spacer(Modifier.width(8.dp))
        Text(
            treni,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        p.binario?.let { Text(Testi.t(Chiave.BINARIO, it), style = MaterialTheme.typography.bodySmall) }
    }
}
