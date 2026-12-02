package it.miotreno.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import it.miotreno.app.ui.AppMioTreno
import it.miotreno.app.ui.TemaMioTreno
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        enableEdgeToEdge()
        setContent {
            TemaMioTreno {
                AppMioTreno(app)
            }
        }
    }
}
