package it.miotreno.app.sveglia

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** La schermata della sveglia che suona, anche a telefono bloccato. */
class AttivitaSveglia : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        if (savedInstanceState == null) SvegliaAndroid.staSuonando()
        // Spenta dalla notifica: si chiude anche la schermata.
        lifecycleScope.launch {
            SvegliaAndroid.suonando.first { !it }
            finish()
        }
        mostra(intent)
        setContent {
            val (titolo, motivo) = testi
            var ora by remember { mutableStateOf(OraRoma.oraMinuti(adessoMs())) }
            LaunchedEffect(Unit) {
                while (true) {
                    ora = OraRoma.oraMinuti(adessoMs())
                    delay(1_000)
                }
            }
            Column(
                // In orizzontale, o con il testo grande, si scorre: «Spegni» deve restare intero.
                Modifier.fillMaxSize().background(Color(0xFF003A28)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(ora, color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold)
                Text(titolo, color = Color(0xFFC9F2E1), fontSize = 22.sp, textAlign = TextAlign.Center)
                if (motivo.isNotEmpty()) {
                    Text(motivo, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                }
                Button(
                    onClick = {
                        SvegliaAndroid.spegni(this@AttivitaSveglia)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7EE2B0), contentColor = Color(0xFF003A28)),
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp).heightIn(min = 64.dp),
                ) { Text(Testi.t(Chiave.SVEGLIA_SPEGNI), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    /** Un'altra sveglia mentre questa è aperta: il testo è il suo. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        mostra(intent)
    }

    private var testi by mutableStateOf("" to "")

    private fun mostra(intent: Intent) {
        testi = (intent.getStringExtra(TITOLO) ?: Testi.t(Chiave.SVEGLIA_TITOLO)) to intent.getStringExtra(MOTIVO).orEmpty()
    }

    companion object {
        const val TITOLO = "titolo"
        const val MOTIVO = "motivo"
    }
}
