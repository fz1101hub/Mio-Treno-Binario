package it.miotreno.app.ui

import android.app.StatusBarManager
import android.graphics.drawable.Icon as IconaAndroid
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.app.scorciatoie.RiquadroTreno
import it.miotreno.app.scorciatoie.Scorciatoie
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/**
 * «Assistente e scorciatoie» (tavola M3-Assistente). La parte «Chiedilo a Gemini» resta una nota: Google non ha ancora
 * aperto il collegamento a tutte le app. In più c'è il riquadro delle Impostazioni rapide (M3-ControlliRapidi).
 */
@Composable
fun ContenutoAssistente(scorciatoie: List<String>, onRiquadro: (() -> Unit)?, onIndietro: () -> Unit) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.ASSISTENTE_TITOLO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TitoloGruppo(Testi.t(Chiave.TIENI_PREMUTA_ICONA))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1E5A44), Color(0xFF003A28)))).padding(16.dp)
                    .clearAndSetSemantics { contentDescription = scorciatoie.joinToString(", ") },
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(56.dp).background(Color(0xFFFCFCFC), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icone.TrenoLogo, contentDescription = null, tint = Color(0xFF003A28), modifier = Modifier.size(30.dp))
                    }
                    Text(Testi.t(Chiave.APP_NOME), style = stile(12, colore = Color.White))
                }
                Column(Modifier.weight(1f).background(Color(0xFFFCFCFC), RoundedCornerShape(18.dp)).padding(vertical = 6.dp)) {
                    scorciatoie.forEach { nome ->
                        Box(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                            Text(nome, style = stile(14, colore = Color(0xFF17241F)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text(Testi.t(Chiave.TIENI_PREMUTA_NOTA), style = stile(12, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
            TitoloGruppo(Testi.t(Chiave.RIQUADRO_TITOLO), sopra = 8)
            Row(
                Modifier.fillMaxWidth().scheda(p, 20.dp).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icone.TrenoLogo, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(22.dp))
                }
                Text(Testi.t(Chiave.RIQUADRO_NOTA), style = stile(13, colore = p.testo2).copy(lineHeight = 18.9.sp), modifier = Modifier.weight(1f))
            }
            if (onRiquadro != null) PulsantePienoLargo(Testi.t(Chiave.RIQUADRO_AGGIUNGI), onRiquadro)
            TitoloGruppo(Testi.t(Chiave.GEMINI_TITOLO), sopra = 8)
            Box(Modifier.fillMaxWidth().background(p.superficie, RoundedCornerShape(20.dp)).border(1.dp, p.divisore, RoundedCornerShape(20.dp)).padding(14.dp)) {
                Text(Testi.t(Chiave.GEMINI_NOTA), style = stile(13, colore = p.testo2).copy(lineHeight = 18.9.sp))
            }
        }
    }
}

@Composable
fun SchermataAssistente(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val scorciatoie = remember(stato) {
        Scorciatoie.elenco(app.dati.tratteDa(stato).firstOrNull(), app.dati.ultimaStazione, adessoMs(), app.dati.ritornoDalle13Da(stato)).map { it.nome }
    }
    ContenutoAssistente(
        scorciatoie = scorciatoie,
        // Da Android 13 il sistema chiede da solo se aggiungere il riquadro; prima si trascina a mano.
        onRiquadro = if (Build.VERSION.SDK_INT >= 33) {
            {
                runCatching {
                    contesto.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                        RiquadroTreno.componente(contesto), Testi.t(Chiave.APP_NOME),
                        IconaAndroid.createWithResource(contesto, R.drawable.ic_notifica), contesto.mainExecutor,
                    ) { }
                }
            }
        } else {
            null
        },
        onIndietro = onIndietro,
    )
}
