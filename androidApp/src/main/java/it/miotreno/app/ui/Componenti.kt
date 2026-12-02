package it.miotreno.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Stato di un caricamento dalla rete. */
sealed interface Caricamento<out T> {
    data object InCorso : Caricamento<Nothing>
    data class Pronto<T>(val dati: T, val quandoMs: Long) : Caricamento<T>
    data class Errore(val messaggio: String) : Caricamento<Nothing>
}

/** Il ritardo come etichetta colorata: verde in orario, arancione fino a 9 minuti, rosso oltre o soppresso. */
@Composable
fun EtichettaRitardo(ritardo: Int, soppresso: Boolean, modifier: Modifier = Modifier) {
    val c = LocalColoriStato.current
    val (testo, colore, sfondo) = when {
        soppresso -> Triple(Testi.t(Chiave.SOPPRESSO), c.errore, c.erroreSfondo)
        ritardo <= 0 -> Triple(Testi.t(Chiave.IN_ORARIO), c.ok, c.okSfondo)
        ritardo < 10 -> Triple(Testi.t(Chiave.RITARDO_MINUTI, ritardo.toString()), c.avviso, c.avvisoSfondo)
        else -> Triple(Testi.t(Chiave.RITARDO_MINUTI, ritardo.toString()), c.errore, c.erroreSfondo)
    }
    Text(
        text = testo,
        color = colore,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .background(sfondo, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Il numero del binario in un riquadro; arancione se è cambiato. */
@Composable
fun RiquadroBinario(binario: String?, cambiato: Boolean, modifier: Modifier = Modifier) {
    val c = LocalColoriStato.current
    val sfondo = if (cambiato) c.avvisoSfondo else MaterialTheme.colorScheme.surfaceVariant
    val colore = if (cambiato) c.avviso else MaterialTheme.colorScheme.onSurface
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .background(sfondo, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(Testi.t(Chiave.BINARIO_BREVE), style = MaterialTheme.typography.labelSmall, color = colore)
        Text(binario ?: "–", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colore)
    }
}

@Composable
fun Attesa() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun Messaggio(testo: String, azione: String? = null, onAzione: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            testo,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (azione != null) Button(onClick = onAzione) { Text(azione) }
    }
}

@Composable
fun TitoloSezione(testo: String) {
    Text(
        testo,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

val Trasparente = Color.Transparent

/** Menu ⋮ con «Salva orario»: salva la fotografia dell'orario e lo conferma con un messaggio breve. */
@Composable
fun MenuSalvaOrario(onSalva: () -> Unit) {
    var aperto by remember { mutableStateOf(false) }
    val contesto = LocalContext.current
    Box {
        IconButton(onClick = { aperto = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = Testi.t(Chiave.ALTRE_AZIONI))
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            DropdownMenuItem(
                text = { Text(Testi.t(Chiave.SALVA_ORARIO)) },
                onClick = {
                    aperto = false
                    onSalva()
                    Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}

/** Fascia in cima a un orario salvato: «Non si aggiorna · Salvato oggi alle 17:28». */
@Composable
fun FasciaNonSiAggiorna(quando: String) {
    val c = LocalColoriStato.current
    Text(
        Testi.t(Chiave.NON_SI_AGGIORNA).uppercase() + " · " + quando,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = c.avviso,
        modifier = Modifier
            .fillMaxWidth()
            .background(c.avvisoSfondo)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
