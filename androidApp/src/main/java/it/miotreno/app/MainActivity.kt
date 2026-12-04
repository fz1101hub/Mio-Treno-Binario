package it.miotreno.app

import android.content.Intent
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
        apri(intent)
        setContent {
            TemaMioTreno {
                AppMioTreno(app)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        apri(intent)
    }

    private fun apri(intent: Intent?) {
        intent?.getStringExtra(APRI)?.let { (application as MioTrenoApp).daAprire.value = it }
    }

    companion object {
        const val APRI = "it.miotreno.app.APRI"
        const val APRI_IN_VIAGGIO = "inViaggio"
    }
}
