package it.miotreno.app.sveglia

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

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
        val titolo = intent.getStringExtra(TITOLO) ?: Testi.t(Chiave.SVEGLIA_TITOLO)
        val motivo = intent.getStringExtra(MOTIVO).orEmpty()
        setContent {
            Column(
                Modifier.fillMaxSize().background(Color(0xFF003A28)).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(OraRoma.oraMinuti(adessoMs()), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold)
                Text(titolo, color = Color(0xFFC9F2E1), fontSize = 22.sp, textAlign = TextAlign.Center)
                if (motivo.isNotEmpty()) {
                    Text(motivo, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                }
                Button(
                    onClick = {
                        SvegliaAndroid.spegni(this@AttivitaSveglia)
                        finish()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7EE2B0), contentColor = Color(0xFF003A28)),
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp).height(64.dp),
                ) { Text(Testi.t(Chiave.SVEGLIA_SPEGNI), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    companion object {
        const val TITOLO = "titolo"
        const val MOTIVO = "motivo"
    }
}
